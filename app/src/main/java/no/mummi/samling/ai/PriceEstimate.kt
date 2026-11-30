package no.mummi.samling.ai

import org.json.JSONArray
import org.json.JSONObject

/** [Retail]: still sold new and too few second-hand sales, so the range is built on today's shop price. */
enum class PriceBasis { Sold, Asking, Mixed, Retail, Unknown }

/**
 * Which version of the price search this phone runs. Raise [VERSION] when the search changes in a way that can find
 * prices it could not before (2: the right maker for non-Arabia items, shop prices for items still sold new).
 * [since] is when this phone started using the current version (set at app start); a "nothing found" from before
 * then came from an older search and is tried again. Per phone, so a phone that updates later is not cut short.
 */
object PriceSearch {
    const val VERSION = 2
    @Volatile var since: Long = 0L
}
enum class PriceConfidence { Low, Medium, High }

data class PriceSource(val title: String, val url: String)

/** A rough market price range from a web search. Stored as JSON on the item. */
data class PriceEstimate(
    val lowNok: Int?,
    val highNok: Int?,
    val basis: PriceBasis,
    val confidence: PriceConfidence,
    val note: String?,
    val sources: List<PriceSource>,
    val checkedAt: Long,
) {
    /** Midpoint used when adding estimates up; null when there is no usable range. */
    val midNok: Int?
        get() = when {
            lowNok != null && highNok != null -> (lowNok + highNok) / 2
            lowNok != null -> lowNok
            highNok != null -> highNok
            else -> null
        }

    fun toPoint(itemId: String) = no.mummi.samling.data.PricePoint(
        itemId = itemId, checkedAt = checkedAt, lowNok = lowNok, highNok = highNok,
        basis = basis.name, confidence = confidence.name, note = note,
        sourcesJson = sourcesJson(sources),
    )

    /** Stored as the shared price of a catalog entry (see data.BasePrice). */
    fun toBase(catalogId: String, category: String) = no.mummi.samling.data.BasePrice(
        catalogId = catalogId, category = category, checkedAt = checkedAt, lowNok = lowNok, highNok = highNok,
        basis = basis.name, confidence = confidence.name, note = note, sourcesJson = sourcesJson(sources),
    )

    fun toJson(): String = JSONObject().apply {
        put("lowNok", lowNok ?: JSONObject.NULL)
        put("highNok", highNok ?: JSONObject.NULL)
        put("basis", basis.name)
        put("confidence", confidence.name)
        put("note", note ?: JSONObject.NULL)
        put("checkedAt", checkedAt)
        put("sources", JSONArray(sources.map { JSONObject().put("title", it.title).put("url", it.url) }))
    }.toString()

    companion object {
        private fun sourcesJson(sources: List<PriceSource>): String =
            JSONArray(sources.map { JSONObject().put("title", it.title).put("url", it.url) }).toString()

        private fun parseSources(json: String): List<PriceSource> = runCatching {
            val a = JSONArray(json)
            (0 until a.length()).map { a.getJSONObject(it) }.map { PriceSource(it.optString("title"), it.optString("url")) }
        }.getOrDefault(emptyList())

        private fun stored(lowNok: Int?, highNok: Int?, basis: String, confidence: String, note: String?, sourcesJson: String, checkedAt: Long) =
            PriceEstimate(
                lowNok = lowNok, highNok = highNok,
                basis = runCatching { PriceBasis.valueOf(basis) }.getOrDefault(PriceBasis.Unknown),
                confidence = runCatching { PriceConfidence.valueOf(confidence) }.getOrDefault(PriceConfidence.Low),
                note = note, sources = parseSources(sourcesJson), checkedAt = checkedAt,
            )

        fun fromPoint(p: no.mummi.samling.data.PricePoint): PriceEstimate =
            stored(p.lowNok, p.highNok, p.basis, p.confidence, p.note, p.sourcesJson, p.checkedAt)

        fun fromBase(b: no.mummi.samling.data.BasePrice): PriceEstimate =
            stored(b.lowNok, b.highNok, b.basis, b.confidence, b.note, b.sourcesJson, b.checkedAt)

        fun fromJson(text: String?): PriceEstimate? = runCatching {
            val o = JSONObject(text ?: return null)
            val src = o.optJSONArray("sources")
            PriceEstimate(
                lowNok = if (o.isNull("lowNok")) null else o.optInt("lowNok"),
                highNok = if (o.isNull("highNok")) null else o.optInt("highNok"),
                basis = runCatching { PriceBasis.valueOf(o.optString("basis")) }.getOrDefault(PriceBasis.Unknown),
                confidence = runCatching { PriceConfidence.valueOf(o.optString("confidence")) }.getOrDefault(PriceConfidence.Low),
                note = o.optString("note").takeIf { it.isNotBlank() && it != "null" },
                sources = (0 until (src?.length() ?: 0)).map { src!!.getJSONObject(it) }
                    .map { PriceSource(it.optString("title"), it.optString("url")) },
                checkedAt = o.optLong("checkedAt"),
            )
        }.getOrNull()

        /** Parses the model's reply: the first {...} object in the text, tolerating stray prose around it. */
        fun fromModelReply(text: String, sources: List<PriceSource>, now: Long): PriceEstimate? = runCatching {
            val start = text.indexOf('{'); val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val o = JSONObject(text.substring(start, end + 1))
            fun num(k: String): Int? = if (o.isNull(k) || !o.has(k)) null else o.optDouble(k).takeIf { !it.isNaN() && it >= 0 }?.toInt()
            var low = num("lowNok"); var high = num("highNok")
            if (low != null && high != null && low > high) { val t = low; low = high; high = t }
            PriceEstimate(
                lowNok = low, highNok = high,
                basis = when (o.optString("basis").lowercase()) {
                    "sold" -> PriceBasis.Sold; "asking" -> PriceBasis.Asking; "mixed" -> PriceBasis.Mixed; "retail" -> PriceBasis.Retail; else -> PriceBasis.Unknown
                },
                confidence = when (o.optString("confidence").lowercase()) {
                    "high" -> PriceConfidence.High; "medium" -> PriceConfidence.Medium; else -> PriceConfidence.Low
                },
                note = o.optString("note").takeIf { it.isNotBlank() && it != "null" },
                sources = sources, checkedAt = now,
            )
        }.getOrNull()
    }
}
