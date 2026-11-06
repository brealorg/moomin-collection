package no.mummi.samling.data

import android.content.Context

enum class Marketplace { Finn, Tori, Ebay }

/**
 * Search words the user has corrected for a mug, kept on this phone. Marketplaces match every word and
 * sellers spell names differently ("Snusmumrikken" / "Snusmumriken"), so the defaults from [PriceLinks]
 * can be changed per mug. [key] is the catalog id when the mug has one, so the collection and the
 * catalog page share the same words.
 */
interface SearchWordsStore {
    fun all(): Map<String, String>
    /** Adds the entries that this phone does not have its own version of; local corrections win. */
    fun addMissing(entries: Map<String, String>)
}

class SearchWords(context: Context) : SearchWordsStore {
    private val prefs = context.getSharedPreferences("search_words", Context.MODE_PRIVATE)

    private fun k(market: Marketplace, key: String) = "${market.name}:$key"

    fun get(market: Marketplace, key: String): String? = prefs.getString(k(market, key), null)

    /** Saves [words]; blank or equal to the default means "use the default" and removes the override. */
    fun set(market: Marketplace, key: String, words: String, default: String) {
        val clean = words.trim().replace(Regex("\\s+"), " ")
        val edit = prefs.edit()
        if (clean.isEmpty() || clean == default) edit.remove(k(market, key)) else edit.putString(k(market, key), clean)
        edit.apply()
    }

    override fun all(): Map<String, String> =
        prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    override fun addMissing(entries: Map<String, String>) {
        val edit = prefs.edit()
        entries.forEach { (k, v) -> if (!prefs.contains(k)) edit.putString(k, v) }
        edit.apply()
    }
}
