package no.mummi.samling.ai

import kotlin.jvm.optionals.getOrNull
import android.util.Base64
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.ImageBlockParam
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.CacheControlEphemeral
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.PhotoStore
import no.mummi.samling.data.Settings
import org.json.JSONObject

data class Candidate(
    val catalogId: String?,
    val name: String,
    val confidence: Double,
    val reason: String?,
)

/** [itemType] is what the physical thing is (the catalog only lists mugs, so this is judged from the photo). */
data class MotifResult(
    val candidates: List<Candidate>,
    val isMoomin: Boolean,
    val notes: String?,
    val itemType: no.mummi.samling.data.Category = no.mummi.samling.data.Category.Kopp,
    /** The original shop sticker is visible in a photo (not seen does not mean it is missing). */
    val sticker: Boolean = false,
    /** The original hang tag is visible in a photo. */
    val hangTag: Boolean = false,
    /** Still in the original, unopened packaging. */
    val sealed: Boolean = false,
    /** For a set: the things in it. */
    val parts: List<no.mummi.samling.data.SetPart> = emptyList(),
) {
    val tags get() = SeenTags(sticker, hangTag, sealed, if (itemType == no.mummi.samling.data.Category.Sett) parts else emptyList())
}

/** Original sticker / hang tag seen on the photos of a scan. */
data class SeenTags(
    val sticker: Boolean = false,
    val hangTag: Boolean = false,
    val sealed: Boolean = false,
    /** For a set: what is in it. */
    val parts: List<no.mummi.samling.data.SetPart> = emptyList(),
)

class RecognitionException(val kind: Kind, message: String) : Exception(message) {
    /**
     * [Busy]: the service is overloaded or rate limited (429, 5xx); worth trying again in a little while.
     * [Incomplete]: the answer was cut off or never finished (out of space, search still running, not in the format asked for).
     */
    enum class Kind { NoKey, Refused, Network, Auth, Limit, Busy, Incomplete, Other }

    companion object {
        /** Overloaded or rate limited: the request was not handled, so it is not a real lookup. */
        fun isBusy(e: com.anthropic.errors.AnthropicServiceException) = e.statusCode() == 429 || e.statusCode() >= 500
    }
}

/**
 * Sends the user's photo to a Claude vision model and asks for strict JSON back.
 * The catalog list goes in a cacheable system block so repeated calls are cheap.
 */
class Recognizer(
    private val photos: PhotoStore,
    private val settings: Settings,
    private val catalog: Catalog,
) {
    /** The model writes its short remarks in the app's language. */
    private val replyLanguage: String
        get() = if (settings.language.value == no.mummi.samling.data.AppLanguage.Norwegian) "Norwegian (bokmål)" else "English"

    suspend fun recognizeMotif(photoNames: List<String>): MotifResult {
        val system = buildString {
            append("You identify Moomin (Mummi) collectibles from photo(s) of the item's motif. If there are several photos they show different sides of the same item; the sides often have different motifs, so use all of them. ")
            append("Also set itemType to what the physical item is: mug (a normal-size cup or mug with a handle), mini_mug (a small cup, about half the size), bowl (a bowl or deep dish, no handle), plate (a flat plate), jug (a jug, pitcher or creamer with a spout), set (several items sold together in one package, for example a gift box of mini mugs) or other. Look at the shape, not the motif: the catalog lists mugs and also bowls (including serving bowls), plates, mini mugs and pitchers/jugs (marked [Bolle], [Tallerken], [MiniKopp], [Kanne]; unmarked entries are mugs). A few entries are by other makers, marked \"(by Porsgrund)\": Porsgrund (Norway) Moomin porcelain Christmas balls and tea-light lanterns, typed [Annet]; read the maker from the box or the bottom mark. Prefer a catalog entry of the same kind as the physical item. If that kind is not listed but the same illustration is on a catalog mug, give the mug's id; either way itemType must say what the physical item really is. ")
            append("A photo of the underside may be included. If it shows a printed product label (for example \"Moomin plate 19cm Beach Day 2025\"), read it: the item kind, size, name and year on that label are the strongest evidence, stronger than the look of the motif. Choose the catalog entry of that kind and name; if only a mug of that name is listed, give the mug and keep itemType from the label. Do not invent label text you cannot read. ")
            append("Set sticker to true only if a photo clearly shows the original Arabia shop sticker still stuck on the item: a white paper label with a barcode, the product name (often in Finnish and English, for example \"Moomin mug 0,3L ...\"), \"Designed in Finland\" / \"Made in ...\" and www.arabia.fi. It can be on the side or on the underside. A printed or fired-on backstamp is not a sticker. If such a sticker is readable, its product name is as strong evidence as a label on the underside. ")
            append("Set hangTag to true only if a photo clearly shows the original card tag hanging from the handle on a string (a small card with an illustration and \"by Arabia\"). If you cannot see one, set the field to false. ")
            append("For a set, list every item in it in setItems (catalogId from the catalog when it is that exact entry, else null, a name, and kind: what the piece is, using the same words as itemType). Identical pieces are listed one by one: a box of four identical mini mugs is four setItems. When the packaging shows or states how many pieces it holds, list that many. For the set itself, give the matching catalog set (marked [Sett]) as the candidate when there is one, else catalogId null named after the set or its contents. For anything that is not a set, setItems is empty. ")
            append("Set unopened to true only if the item is clearly still sealed or fixed in its original retail packaging (shrink wrap, a closed gift box with a window, items held in a cardboard insert). A box standing next to the item does not count. ")
            append("Answer only with the requested JSON. Return up to 3 candidates, best first. Write reason and notes in $replyLanguage, one short sentence each. ")
            append("confidence is between 0 and 1 and must reflect real uncertainty; use a low value when the item is hard to tell apart from similar ones. ")
            if (catalog.entries.isEmpty()) {
                append("No catalog is available: set catalogId to null and give your best name for the item.")
            } else {
                append("Prefer items from this catalog (format: id | name | other names | year | season | series | [type if not a mug]). ")
                append("Use the catalog id only when the item is really that catalog entry: same illustration and colours, same kind of item. The catalog is incomplete (discontinued and older items are often missing). A different colour (for example a pink Snorkmaiden versus a lilac one), a different character or a different kind of item is a different item, so do not pick the nearest entry just to have a match. When the exact item is not listed, put a candidate with catalogId null first, with your best name for it (character or motif, colour, and the year or name printed on the label if readable) and an honest confidence, and list the nearest catalog entries after it as lower-confidence alternatives.\n\nCATALOG:\n")
                append(catalog.asPromptList())
            }
        }
        val json = call("motif", system, photoNames, "Which item is this?", MOTIF_SCHEMA)
        val arr = json.optJSONArray("candidates")
        val candidates = (0 until (arr?.length() ?: 0)).map { i ->
            val c = arr!!.getJSONObject(i)
            Candidate(
                catalogId = c.optString("catalogId").takeIf { it.isNotBlank() && it != "null" && catalog.find(it) != null },
                name = c.optString("name"),
                confidence = c.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
                reason = c.optString("reason").takeIf { it.isNotBlank() },
            )
        }.sortedByDescending { it.confidence }
        val type = kindOf(json.optString("itemType"))
        return MotifResult(
            candidates, json.optBoolean("isMoomin", true), json.optString("notes").takeIf { it.isNotBlank() }, type,
            sticker = json.optBoolean("sticker"), hangTag = json.optBoolean("hangTag"), sealed = json.optBoolean("unopened"),
            parts = json.optJSONArray("setItems")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val o = a.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("catalogId").takeIf { it.isNotBlank() && it != "null" && catalog.find(it) != null }
                    val name = o.optString("name").trim().ifEmpty { id?.let { catalog.find(it)?.name }.orEmpty() }
                    if (name.isEmpty()) null else no.mummi.samling.data.SetPart(id, catalog.find(id)?.name ?: name, kindOf(o.optString("kind")))
                }
            }.orEmpty(),
        )
    }

    /** The model's item words ("mini_mug" …) as a type; anything unknown is a mug. */
    private fun kindOf(word: String): no.mummi.samling.data.Category = when (word) {
        "mini_mug" -> no.mummi.samling.data.Category.MiniKopp
        "bowl" -> no.mummi.samling.data.Category.Bolle
        "plate" -> no.mummi.samling.data.Category.Tallerken
        "jug" -> no.mummi.samling.data.Category.Kanne
        "set" -> no.mummi.samling.data.Category.Sett
        "other" -> no.mummi.samling.data.Category.Annet
        else -> no.mummi.samling.data.Category.Kopp
    }

    suspend fun readStamp(photoName: String): StampReading {
        val system = "You read backstamps and labels on the bottom of Arabia Moomin mugs from a photo. " +
            "Report only what is actually visible; never guess. If the bottom is blurry or cut off, set legible to false. " +
            "crownStamp is true for the crown logo with 'Arabia Finland'. yearStamp is a 4-digit year printed under the crown, or null. " +
            "ghostStamp is a code of two letters followed by four digits (for example CR1013), or null. " +
            "label is the printed origin label. In notes, only quote the printed text you can read and say what is missing; do not name or identify characters or illustrations. Write notes in $replyLanguage, at most two short sentences. Answer only with the requested JSON."
        val json = call("stamp", system, listOf(photoName), "Read the stamp and label on the bottom of this item.", STAMP_SCHEMA)
        return StampReading(
            legible = json.optBoolean("legible", true),
            crownStamp = json.optBoolean("crownStamp"),
            yearStamp = if (json.isNull("yearStamp")) null else json.optInt("yearStamp").takeIf { it in 1900..2100 },
            label = when (json.optString("label")) {
                "made_in_finland" -> StampLabel.MadeInFinland
                "made_in_thailand" -> StampLabel.MadeInThailand
                "designed_in_finland" -> StampLabel.DesignedInFinland
                "other" -> StampLabel.Other
                else -> StampLabel.None
            },
            ghostStamp = json.optString("ghostStamp").takeIf { it.isNotBlank() && it != "null" },
            notes = json.optString("notes").takeIf { it.isNotBlank() },
        )
    }

    private suspend fun call(logName: String, system: String, photoNames: List<String>, question: String, schema: Map<String, Any>): JSONObject =
        withContext(Dispatchers.IO) {
            val key = settings.apiKey() ?: throw RecognitionException(RecognitionException.Kind.NoKey, "No API key")
            if (!settings.budget.tryUse()) throw RecognitionException(RecognitionException.Kind.Limit, "Monthly limit reached")
            val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(key).build()
            try {
                val params = MessageCreateParams.builder()
                    .model(settings.model.value.id)
                    // thinking counts against this too; a set with many pieces needs room
                    .maxTokens(8000L)
                    .systemOfTextBlockParams(
                        listOf(
                            TextBlockParam.builder().text(system)
                                .cacheControl(CacheControlEphemeral.builder().build()).build()
                        )
                    )
                    .outputConfig(
                        OutputConfig.builder()
                            .effort(OutputConfig.Effort.LOW)
                            .format(
                                JsonOutputFormat.builder().schema(
                                    JsonOutputFormat.Schema.builder().apply {
                                        schema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) }
                                    }.build()
                                ).build()
                            )
                            .build()
                    )
                    .addUserMessageOfContentBlockParams(
                        photoNames.map { name ->
                            ContentBlockParam.ofImage(
                                ImageBlockParam.builder().source(
                                    Base64ImageSource.builder()
                                        .mediaType(Base64ImageSource.MediaType.IMAGE_JPEG)
                                        .data(Base64.encodeToString(photos.file(name).readBytes(), Base64.NO_WRAP))
                                        .build()
                                ).build()
                            )
                        } + ContentBlockParam.ofText(TextBlockParam.builder().text(question).build())
                    )
                    .build()
                val response = client.createLogged(logName, params)
                if (response.stopReason().orElse(null) == StopReason.REFUSAL) {
                    throw RecognitionException(RecognitionException.Kind.Refused, "Refused")
                }
                if (response.stopReason().orElse(null) == StopReason.MAX_TOKENS) {
                    throw RecognitionException(RecognitionException.Kind.Incomplete, "Cut off (max_tokens)")
                }
                val text = response.content().mapNotNull { it.text().getOrNull()?.text() }.joinToString("")
                JSONObject(text)
            } catch (e: RecognitionException) {
                throw e
            } catch (e: com.anthropic.errors.UnauthorizedException) {
                android.util.Log.w("Recognizer", "Unauthorized", e)
                throw RecognitionException(RecognitionException.Kind.Auth, e.message ?: "auth")
            } catch (e: com.anthropic.errors.AnthropicServiceException) {
                if (!RecognitionException.isBusy(e)) {
                    android.util.Log.w("Recognizer", "Recognition failed", e)
                    throw RecognitionException(RecognitionException.Kind.Other, e.message ?: "error")
                }
                settings.budget.refund() // nothing was answered, so it does not count
                throw RecognitionException(RecognitionException.Kind.Busy, e.message ?: "busy")
            } catch (e: com.anthropic.errors.AnthropicIoException) {
                settings.budget.refund()
                throw RecognitionException(RecognitionException.Kind.Network, e.message ?: "network")
            } catch (e: Exception) {
                android.util.Log.w("Recognizer", "Recognition failed", e)
                throw RecognitionException(RecognitionException.Kind.Other, e.message ?: "error")
            } finally {
                client.close()
            }
        }

    private companion object {
        fun obj(props: Map<String, Any>): Map<String, Any> = mapOf(
            "type" to "object", "properties" to props, "required" to props.keys.toList(), "additionalProperties" to false,
        )

        val MOTIF_SCHEMA: Map<String, Any> = obj(
            mapOf(
                "isMoomin" to mapOf("type" to "boolean"),
                "itemType" to mapOf("type" to "string", "enum" to listOf("mug", "mini_mug", "bowl", "plate", "jug", "set", "other")),
                "candidates" to mapOf(
                    "type" to "array",
                    "items" to obj(
                        mapOf(
                            "catalogId" to mapOf("type" to listOf("string", "null")),
                            "name" to mapOf("type" to "string"),
                            "confidence" to mapOf("type" to "number"),
                            "reason" to mapOf("type" to "string"),
                        )
                    ),
                ),
                "sticker" to mapOf("type" to "boolean"),
                "hangTag" to mapOf("type" to "boolean"),
                "unopened" to mapOf("type" to "boolean"),
                "setItems" to mapOf(
                    "type" to "array",
                    "items" to obj(mapOf(
                        "catalogId" to mapOf("type" to listOf("string", "null")),
                        "name" to mapOf("type" to "string"),
                        "kind" to mapOf("type" to "string", "enum" to listOf("mug", "mini_mug", "bowl", "plate", "jug", "other")),
                    )),
                ),
                "notes" to mapOf("type" to "string"),
            )
        )

        val STAMP_SCHEMA: Map<String, Any> = obj(
            mapOf(
                "legible" to mapOf("type" to "boolean"),
                "crownStamp" to mapOf("type" to "boolean"),
                "yearStamp" to mapOf("type" to listOf("integer", "null")),
                "ghostStamp" to mapOf("type" to listOf("string", "null")),
                "label" to mapOf(
                    "type" to "string",
                    "enum" to listOf("made_in_finland", "made_in_thailand", "designed_in_finland", "other", "none"),
                ),
                "notes" to mapOf("type" to "string"),
            )
        )
    }
}
