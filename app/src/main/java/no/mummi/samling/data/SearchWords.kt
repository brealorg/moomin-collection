package no.mummi.samling.data

import android.content.Context

enum class Marketplace { Finn, Tori, Ebay }

/**
 * Search words the user has corrected for a mug, kept on this phone. Marketplaces match every word and
 * sellers spell names differently ("Snusmumrikken" / "Snusmumriken"), so the defaults from [PriceLinks]
 * can be changed per mug. [key] is the catalog id when the mug has one, so the collection and the
 * catalog page share the same words.
 */
class SearchWords(context: Context) {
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
}
