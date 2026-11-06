package no.mummi.samling.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How the user's choice compared with what photo recognition suggested, kept on this phone. */
data class RecognitionCounts(val first: Int, val other: Int, val none: Int) {
    val total get() = first + other + none
}

/**
 * Counts how often the first suggestion was right (the user accepted it), how often another suggestion was
 * picked, and how often none fit. It is the only measure of how well recognition works on this collection.
 */
class RecognitionStats(context: Context) {
    private val prefs = context.getSharedPreferences("recognition_stats", Context.MODE_PRIVATE)
    private val _counts = MutableStateFlow(read())
    val counts: StateFlow<RecognitionCounts> = _counts

    private fun read() = RecognitionCounts(prefs.getInt("first", 0), prefs.getInt("other", 0), prefs.getInt("none", 0))

    /** [picked]: the index of the suggestion the user confirmed, or null if they added the item without a match. */
    fun record(picked: Int?) {
        val key = when {
            picked == null -> "none"
            picked == 0 -> "first"
            else -> "other"
        }
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        _counts.value = read()
    }
}
