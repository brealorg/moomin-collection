package no.mummi.samling.ai

import kotlin.jvm.optionals.getOrNull
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.WebSearchTool20250305
import com.anthropic.models.messages.WebSearchTool20260209
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.mummi.samling.data.AiModel
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.Category
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.Condition
import no.mummi.samling.data.makerName
import no.mummi.samling.data.Settings
import no.mummi.samling.data.yearsText

/**
 * Asks Claude (with its server-side web search) what an item typically sells for second-hand.
 * The app itself never scrapes any marketplace. Sources shown to the user are the pages the search
 * really returned, not URLs the model wrote.
 */
class PriceEstimator(private val settings: Settings, private val catalog: Catalog) {

    /** Full lookup for this one item (items without a catalog entry, sets, and the user's own catalog entries). */
    suspend fun estimate(item: CollectionItem): PriceEstimate = search(describe(item))

    /**
     * Market price of a catalog entry as a typical used piece, shared by every copy of it (see [BasePrice]).
     * [category] can differ from the entry's own kind: a bowl with a mug's illustration.
     */
    suspend fun estimateBase(entry: CatalogEntry, category: Category): PriceEstimate = search(describeBase(entry, category))

    /**
     * Adjusts a [base] price to this item (condition, box, sticker, tag, stamps, unopened) without searching.
     * Fast and cheap, so it is not counted against the monthly limit. With nothing to adjust for, the base is used as it is.
     * The result keeps the base's sources and date: the market data is that old.
     */
    suspend fun adjust(item: CollectionItem, base: PriceEstimate): PriceEstimate {
        val details = itemDetails(item)
        if (details.isEmpty() || base.midNok == null) return base
        return call { client ->
            val params = MessageCreateParams.builder()
                .model(settings.model.value.id)
                .maxTokens(4000L)
                .system(ADJUST_SYSTEM)
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                .addUserMessage(buildString {
                    appendLine(itemLine(item))
                    appendLine("Reference (typical used piece in good condition, no box, sticker or tag): ")
                    appendLine("lowNok ${base.lowNok}, highNok ${base.highNok}, basis ${base.basis.name.lowercase()}, confidence ${base.confidence.name.lowercase()}.")
                    base.note?.let { appendLine("Reference note: $it") }
                    appendLine("This piece:")
                    details.forEach { appendLine("- $it") }
                })
                .build()
            val reply = client.createLogged("price-adjust", params)
            val text = reply.content().mapNotNull { it.text().getOrNull()?.text() }.joinToString("")
            PriceEstimate.fromModelReply(text, base.sources, base.checkedAt)
                ?.let { if (it.midNok == null) base else it.copy(basis = base.basis) }
                ?: base
        }
    }

    private suspend fun search(prompt: String): PriceEstimate = call { client ->
        useBudget()
        run {
            val model = settings.model.value
            var params = MessageCreateParams.builder()
                .model(model.id)
                .maxTokens(16000L)
                .system(SYSTEM)
                // Automatic caching: the breakpoint follows the end of the conversation, so the long web search
                // results are read from cache (not paid in full again) when a paused turn or the JSON follow-up
                // resends them, and between the search tool's own rounds inside one request.
                .cacheControl(CacheControlEphemeral.builder().build())
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build())
                .addUserMessage(prompt)
                .apply {
                    // Haiku only takes the basic web search tool; the others get dynamic filtering.
                    if (model == AiModel.Haiku) addTool(WebSearchTool20250305.builder().maxUses(MAX_SEARCHES).build())
                    else addTool(WebSearchTool20260209.builder().maxUses(MAX_SEARCHES).build())
                }
                .build()

            val sources = LinkedHashMap<String, PriceSource>()
            var response: Message = client.createLogged("price", params)
            collectSources(response, sources)
            var continuations = 0
            // A long search can pause the turn; hand the partial answer back to let it continue.
            // Every extra call counts against the monthly limit, like the first one.
            while (response.stopReason().orElse(null) == StopReason.PAUSE_TURN && continuations < 3) {
                useBudget()
                params = params.toBuilder().addMessage(response).build()
                response = client.createLogged("price-continue", params)
                collectSources(response, sources)
                continuations++
            }
            if (response.stopReason().orElse(null) == StopReason.PAUSE_TURN) {
                // Still searching after every continuation: a JSON follow-up on a paused turn is rejected, so stop here.
                throw RecognitionException(RecognitionException.Kind.Incomplete, "The web search did not finish")
            }
            if (response.stopReason().orElse(null) == StopReason.REFUSAL) {
                throw RecognitionException(RecognitionException.Kind.Refused, "The model declined to answer")
            }
            fun textOf(r: Message) = r.content().mapNotNull { it.text().getOrNull()?.text() }.joinToString("")
            if (response.stopReason().orElse(null) == StopReason.MAX_TOKENS && textOf(response).isBlank()) {
                throw RecognitionException(RecognitionException.Kind.Incomplete, "Ran out of output space before an answer (stop reason: max_tokens)")
            }
            val now = System.currentTimeMillis()
            var text = textOf(response)
            PriceEstimate.fromModelReply(text, sources.values.take(6), now)?.let { return@run it }

            // The model wrote prose instead of the JSON: ask once, without searching again, for just the JSON.
            // tool_choice none: it may not start searching again (and pause); the tool stays defined for the history
            val followUp = params.toBuilder().addMessage(response)
                .toolChoice(com.anthropic.models.messages.ToolChoiceNone.builder().build())
                .addUserMessage("Do not search again. Reply with ONLY the JSON object described in the instructions, based on what you found.")
                .build()
            useBudget()
            val second = client.createLogged("price-json-retry", followUp)
            collectSources(second, sources)
            text = textOf(second)
            PriceEstimate.fromModelReply(text, sources.values.take(6), now)
                ?: throw RecognitionException(
                    RecognitionException.Kind.Incomplete,
                    "The answer was not in the expected format (stop reason: ${second.stopReason().orElse(null)}): " + text.take(160).replace('\n', ' '),
                )
        }
    }

    /** Opens a client, runs [block] on the IO dispatcher and turns SDK errors into [RecognitionException]s. */
    private suspend fun <T> call(block: suspend (com.anthropic.client.AnthropicClient) -> T): T = withContext(Dispatchers.IO) {
        val key = settings.apiKey() ?: throw RecognitionException(RecognitionException.Kind.NoKey, "No API key")
        val client = AnthropicOkHttpClient.builder().apiKey(key).build()
        try {
            block(client)
        } catch (e: RecognitionException) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: com.anthropic.errors.UnauthorizedException) {
            throw RecognitionException(RecognitionException.Kind.Auth, e.message ?: "auth")
        } catch (e: com.anthropic.errors.BadRequestException) {
            // e.g. web search is not enabled for the organization (Console -> Privacy settings)
            android.util.Log.w("PriceEstimator", "Bad request", e)
            throw RecognitionException(RecognitionException.Kind.Other, "Rejected by the service: " + (e.message ?: "bad request").take(300))
        } catch (e: com.anthropic.errors.AnthropicServiceException) {
            if (!RecognitionException.isBusy(e)) {
                android.util.Log.w("PriceEstimator", "Estimate failed", e)
                throw RecognitionException(RecognitionException.Kind.Other, e.message ?: "error")
            }
            settings.budget.refund() // the overloaded request was not answered
            throw RecognitionException(RecognitionException.Kind.Busy, e.message ?: "busy")
        } catch (e: com.anthropic.errors.AnthropicIoException) {
            settings.budget.refund()
            throw RecognitionException(RecognitionException.Kind.Network, e.message ?: "network")
        } catch (e: Exception) {
            android.util.Log.w("PriceEstimator", "Estimate failed", e)
            throw RecognitionException(RecognitionException.Kind.Other, e.message ?: "error")
        } finally {
            client.close()
        }
    }

    private fun useBudget() {
        if (!settings.budget.tryUse()) throw RecognitionException(RecognitionException.Kind.Limit, "Monthly limit reached")
    }

    private fun collectSources(response: Message, into: MutableMap<String, PriceSource>) {
        response.content().forEach { block ->
            block.webSearchToolResult().ifPresent { result ->
                if (result.content().isResultBlocks()) {
                    result.content().asResultBlocks().forEach { r ->
                        if (r.url().startsWith("http")) into.putIfAbsent(r.url(), PriceSource(r.title(), r.url()))
                    }
                }
            }
        }
    }

    private fun describe(item: CollectionItem): String {
        val entry = catalog.find(item.catalogId)
        return buildString {
            appendLine(itemLine(item))
            no.mummi.samling.data.SetParts.decode(item.setContents).takeIf { item.category == Category.Sett && it.isNotEmpty() }?.let { parts ->
                appendLine("The set holds ${parts.size} items: ${parts.joinToString(", ") { it.name }}. Estimate the value of the whole set.")
            }
            (entry?.yearsText() ?: item.year?.toString())?.let { appendLine("Produced: $it") }
            (item.series ?: entry?.series)?.let { appendLine("Series: $it") }
            entry?.otherNames?.takeIf { it.isNotEmpty() }?.let { appendLine("Also known as: ${it.joinToString(", ")}") }
            itemDetails(item).forEach { appendLine(it) }
            append("What does this typically sell for second-hand right now?")
        }
    }

    /** The catalog entry alone, priced as a typical used piece; the item's own details are added by [adjust]. */
    private fun describeBase(entry: CatalogEntry, category: Category): String = buildString {
        appendLine("Item: ${entry.makerName} Moomin ${category.english()} \"${entry.name}\"")
        if (category != entry.category) appendLine("It carries the illustration of the ${entry.category.english()} \"${entry.name}\".")
        entry.yearsText()?.let { appendLine("Produced: $it") }
        entry.series?.let { appendLine("Series: $it") }
        entry.otherNames.takeIf { it.isNotEmpty() }?.let { appendLine("Also known as: ${it.joinToString(", ")}") }
        appendLine("Estimate for a typical used piece in good condition, without the original box, sticker or hang tag.")
        appendLine("If it is still sold new and there are too few second-hand prices, use the shop price as the instructions say (basis \"retail\").")
        append("What does this typically sell for second-hand right now?")
    }

    /**
     * Who made the item: its catalog entry's maker (Arabia for a bundled entry without one), else a maker named as a
     * whole word in what the user typed or the scan read ("Porsgrund Moomin Christmas Ball …"), else Arabia, which makes
     * nearly all the porcelain. Null for an "other" thing with no known maker: the search should not assume Arabia.
     */
    private fun makerOf(item: CollectionItem): String? {
        val entry = catalog.find(item.catalogId)
        entry?.maker?.let { return it }
        // a bundled entry without a maker is Arabia; the user's own entries never have one, so their name decides
        if (entry != null && !entry.custom) return "Arabia"
        OTHER_MAKERS.firstOrNull { maker -> Regex("\\b${Regex.escape(maker)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(item.name) }?.let { return it }
        // porcelain kinds are nearly always Arabia; an "other" thing (a thermos, a glass figure) may be from anyone
        return if (item.category == Category.Annet) null else "Arabia"
    }

    /** "Item: Arabia Moomin mug "Love"", or without a maker when it is unknown, so the search does not assume Arabia. */
    private fun itemLine(item: CollectionItem): String {
        val maker = makerOf(item)
        return "Item: " + listOfNotNull(maker, "Moomin", item.category.english()).joinToString(" ") + " \"${item.name}\"" +
            if (maker == null) " (maker not known: it may be named in the item's name; do not assume Arabia)" else ""
    }

    /** What sets this piece apart from a typical used one. Empty = nothing to adjust for. */
    private fun itemDetails(item: CollectionItem): List<String> = buildList {
        val stamp = StampReading.fromJson(item.stampInfo)
        if (item.sealed) add("Still unopened in its original packaging.")
        item.condition?.let { add("Condition: ${it.english()}") }
        if (item.originalBox) add("Comes with the original box.")
        if (item.originalSticker) add("The original Arabia shop sticker (barcode label) is still on it.")
        if (item.hangTag) add("The original \"by Arabia\" hang tag is still on the handle.")
        if (stamp != null && stamp.legible) {
            if (stamp.crownStamp) add("Bottom has the Arabia crown stamp.")
            stamp.yearStamp?.let { add("Bottom has a year stamp: $it.") }
            stamp.ghostStamp?.let { add("Ghost stamp: $it.") }
            add("Origin label: ${stamp.label.name}.")
        }
    }

    private fun Category.english() = when (this) {
        Category.Kopp -> "mug"
        Category.MiniKopp -> "mini mug"
        Category.Bolle -> "bowl"
        Category.Tallerken -> "plate"
        Category.Kanne -> "jug"
        Category.Sett -> "set"
        Category.Annet -> "item"
    }

    private fun Condition.english() = when (this) {
        Condition.SomNy -> "like new"
        Condition.MegetGod -> "very good"
        Condition.God -> "good"
        Condition.Slitt -> "worn"
    }

    private companion object {
        /**
         * The dynamic-filtering search tool runs searches in a loop; 4 was hit before any analysis
         * (the model then answered "limit ran out"). 10 leaves room, and the prompt asks it to stop early.
         */
        const val MAX_SEARCHES = 10L

        /** Other makers of Moomin porcelain and decorations, recognized in an item's own name. */
        val OTHER_MAKERS = listOf("Porsgrund", "Muurla", "Iittala", "Rörstrand", "Royal Copenhagen", "Martinex", "Hadeland", "Reduce")

        const val SYSTEM = "You estimate the current second-hand market value of a collectible Moomin (Mummi, Muumi) item. Most are Arabia porcelain; the item line says who made it, so search for that maker. When it names no maker, search by the item's own name and do not assume Arabia. " +
            "Use web search on marketplaces and sold listings (eBay sold listings, Finn.no, Tori.fi, Huuto.net and similar). " +
            "Be economical: use at most 6 searches, start with eBay sold listings, and stop searching as soon as you have three or more real prices. " +
            "Prefer SOLD prices. If you only find asking prices, say so, because asking prices are usually higher than sale prices. " +
            "Give a realistic low-to-high range in Norwegian kroner (NOK), converting from EUR or USD at a rough current rate; mention the rate in the note. " +
            "If there are too few second-hand prices because the item is still sold new in shops, use today's shop prices instead: " +
            "give a range a little below the new price (what a used piece fetches) up to the new price, set basis to \"retail\" and say so in the note. " +
            "If you cannot find enough data, say so with low confidence and null prices rather than guessing. Never invent sources or prices. " +
            "Answer with ONLY one JSON object and nothing else, with these keys: " +
            "lowNok (number or null), highNok (number or null), basis (\"sold\", \"asking\", \"mixed\", \"retail\" or \"unknown\"), " +
            "confidence (\"low\", \"medium\" or \"high\"), note (one or two short sentences in English about what the numbers are based on)."

        const val ADJUST_SYSTEM = "You adjust a reference second-hand price for a collectible Moomin (Mummi, Muumi) item, usually Arabia porcelain, to one specific piece. " +
            "The reference comes from a recent web search and is for a typical used piece in good condition without the original box, sticker or hang tag. " +
            "Do not search. Adjust only for what is listed about this piece (condition, unopened packaging, original box, sticker, hang tag, " +
            "and for older items the bottom stamps), using what collectors usually pay extra or less for. Keep the reference range when nothing matters. " +
            "If the reference basis is \"retail\", its high end is today's new price in shops: never go above it, not even for an unopened piece with its box. " +
            "Never invent market data. Answer with ONLY one JSON object and nothing else, with these keys: " +
            "lowNok (number), highNok (number), basis (copy the reference basis), confidence (\"low\", \"medium\" or \"high\", never higher than the reference), " +
            "note (one or two short sentences in English: what the reference was based on and how you adjusted it for this piece)."
    }
}
