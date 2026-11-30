package no.mummi.samling.data

import java.util.Calendar

/** Where the budget keeps its numbers (SharedPreferences in the app, a map in tests). */
interface BudgetStorage {
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
}

/**
 * Caps how many AI lookups (photo recognition, stamp reading, price estimates) are made per calendar
 * month, so the owner of the API key is protected from a runaway bill. A limit of 0 means no limit.
 */
class LookupBudget(private val storage: BudgetStorage, private val now: () -> Long = System::currentTimeMillis) {
    private fun month(): String {
        val c = Calendar.getInstance().apply { timeInMillis = now() }
        return "%04d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    var limit: Int
        get() = storage.getInt("lookup_limit", DEFAULT_LIMIT)
        set(v) = storage.putInt("lookup_limit", v)

    /** Lookups made this calendar month. */
    val used: Int get() = storage.getInt("lookups_${month()}", 0)

    /** Counts one lookup. Returns false (and counts nothing) when the monthly limit is reached. */
    @Synchronized
    fun tryUse(): Boolean {
        val l = limit
        if (l > 0 && used >= l) return false
        storage.putInt("lookups_${month()}", used + 1)
        return true
    }

    /** Gives one lookup back: the request never got an answer (no network, service overloaded). */
    @Synchronized
    fun refund() {
        val u = used
        if (u > 0) storage.putInt("lookups_${month()}", u - 1)
    }

    companion object { const val DEFAULT_LIMIT = 100 }
}
