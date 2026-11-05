package no.mummi.samling.ai

import org.json.JSONObject

enum class StampLabel { MadeInFinland, MadeInThailand, DesignedInFinland, Other, None }

/** What the model could read from a photo of the bottom. Stored as JSON on the item. */
data class StampReading(
    val legible: Boolean,
    val crownStamp: Boolean,
    val yearStamp: Int?,
    val label: StampLabel,
    val ghostStamp: String?,
    val notes: String?,
) {
    fun toJson(): String = JSONObject().apply {
        put("legible", legible); put("crownStamp", crownStamp)
        put("yearStamp", yearStamp ?: JSONObject.NULL)
        put("label", label.name)
        put("ghostStamp", ghostStamp ?: JSONObject.NULL)
        put("notes", notes ?: JSONObject.NULL)
    }.toString()

    companion object {
        fun fromJson(text: String?): StampReading? = runCatching {
            val o = JSONObject(text ?: return null)
            StampReading(
                legible = o.optBoolean("legible", true),
                crownStamp = o.optBoolean("crownStamp"),
                yearStamp = if (o.isNull("yearStamp")) null else o.optInt("yearStamp"),
                label = runCatching { StampLabel.valueOf(o.optString("label")) }.getOrDefault(StampLabel.None),
                ghostStamp = o.optString("ghostStamp").takeIf { it.isNotBlank() && it != "null" },
                notes = o.optString("notes").takeIf { it.isNotBlank() && it != "null" },
            )
        }.getOrNull()
    }
}

/** A collector tip derived from a [StampReading]. Kept as data so the UI can localise it. */
sealed interface StampHint {
    data object CrownStamp : StampHint                         // crown stamp: 1981-2014
    data class YearStamp(val year: Int) : StampHint            // 1996-2001: likely worth more
    data class YearStampOutOfRange(val year: Int) : StampHint
    data class GhostStamp(val code: String, val month: Int, val year: Int) : StampHint
    data object MadeInFinland : StampHint
    data object MadeInThailand : StampHint
    data object DesignedInFinland : StampHint
}

/** Rules from the collector notes in SPEC.md. Pure function, easy to unit test. */
fun StampReading.hints(): List<StampHint> = buildList {
    if (crownStamp) add(StampHint.CrownStamp)
    yearStamp?.let { y ->
        add(if (y in 1996..2001) StampHint.YearStamp(y) else StampHint.YearStampOutOfRange(y))
    }
    ghostStamp?.let { code ->
        // Two letters + four digits, e.g. CR1013 = month 10, year 2013.
        val m = Regex("^[A-Za-z]{2}(\\d{2})(\\d{2})$").matchEntire(code.trim())
        if (m != null) {
            val month = m.groupValues[1].toInt()
            if (month in 1..12) add(StampHint.GhostStamp(code.trim().uppercase(), month, 2000 + m.groupValues[2].toInt()))
        }
    }
    when (label) {
        StampLabel.MadeInFinland -> add(StampHint.MadeInFinland)
        StampLabel.MadeInThailand -> add(StampHint.MadeInThailand)
        StampLabel.DesignedInFinland -> add(StampHint.DesignedInFinland)
        else -> Unit
    }
}
