package no.mummi.samling.data

import java.net.URLEncoder

/** Ready-made marketplace searches the user opens in the browser or the marketplace's own app. */
object PriceLinks {
    private fun enc(q: String) = URLEncoder.encode(q.trim(), "UTF-8")

    /** Norwegian marketplace. */
    fun finn(name: String, year: Int?): String =
        "https://www.finn.no/recommerce/forsale/search?q=" + enc(listOfNotNull("arabia mummi kopp", name, year?.toString()).joinToString(" "))

    /** Finnish marketplace (Moomin mugs are most common there). */
    fun tori(name: String, year: Int?): String =
        "https://www.tori.fi/recommerce/forsale/search?q=" + enc(listOfNotNull("arabia muumimuki", name, year?.toString()).joinToString(" "))

    /** eBay, restricted to completed and sold listings so the prices are real sales. */
    fun ebaySold(name: String, year: Int?): String =
        "https://www.ebay.com/sch/i.html?_nkw=" + enc(listOfNotNull("arabia moomin mug", name, year?.toString()).joinToString(" ")) +
            "&LH_Sold=1&LH_Complete=1"
}
