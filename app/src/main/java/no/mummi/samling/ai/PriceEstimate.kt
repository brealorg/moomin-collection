package no.mummi.samling.ai

import org.json.JSONArray
import org.json.JSONObject

enum class PriceBasis { Sold, Asking, Mixed, Unknown }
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
        sourcesJson = JSONArray(sources.map { JSONObject().put("title", it.title).put("url", it.url) }).toString(),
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
        fun fromPoint(p: no.mummi.samling.data.PricePoint): PriceEstimate = PriceEstimate(
            lowNok = p.lowNok, highNok = p.highNok,
            basis = runCatching { PriceBasis.valueOf(p.basis) }.getOrDefault(PriceBasis.Unknown),
            confidence = runCatching { PriceConfidence.valueOf(p.confidence) }.getOrDefault(PriceConfidence.Low),
            note = p.note,
            sources = runCatching {
                val a = JSONArray(p.sourcesJson)
                (0 until a.length()).map { a.getJSONObject(it) }.map { PriceSource(it.optString("title"), it.optString("url")) }
            }.getOrDefault(emptyList()),
            checkedAt = p.checkedAt,
        )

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
                    "sold" -> PriceBasis.Sold; "asking" -> PriceBasis.Asking; "mixed" -> PriceBasis.Mixed; else -> PriceBasis.Unknown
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
