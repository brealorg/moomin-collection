package no.mummi.samling.data

import org.json.JSONObject

/**
 * Reading Moomin Arabia's public product list (moominarabia.com/products.json, also in /no-no/ and /fi-fi/) and
 * finding the tableware the catalog does not have yet. Pure logic, no network; [CatalogUpdates] does the fetching.
 * tools/sync_moomin_arabia.py applies the same rules when the bundled catalog is rebuilt.
 */
object ShopCatalog {
    const val SHOP = "https://www.moominarabia.com"

    data class Product(
        val id: Long,
        val title: String,
        val handle: String,
        val productType: String?,
        val bodyHtml: String?,
        val imageUrl: String?,
    )

    fun parse(json: String): List<Product> {
        val arr = JSONObject(json).optJSONArray("products") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Product(
                id = o.getLong("id"),
                title = o.optString("title"),
                handle = o.optString("handle"),
                productType = o.optString("product_type").takeIf { it.isNotBlank() },
                bodyHtml = o.optString("body_html").takeIf { it.isNotBlank() && it != "null" },
                imageUrl = o.optJSONArray("images")?.optJSONObject(0)?.optString("src")?.takeIf { it.isNotBlank() },
            )
        }
    }

    /** The catalog kind of a shop product type; null for everything that is not tableware. */
    fun kind(productType: String?): Category? = when (productType?.trim()) {
        "Mugs", "Cups" -> Category.Kopp
        "Mini Mugs", "Minimugs" -> Category.MiniKopp
        "Plates", "Mini plates" -> Category.Tallerken
        "Bowls", "Serving Bowls", "Serving Bowls & Platters" -> Category.Bolle
        "Jugs" -> Category.Kanne
        else -> null
    }

    private val brands = setOf("moomin", "mummi", "muumi", "muumit")
    private val typeWords = """mug cup tea mini minimug plate saucer bowl serving dipping pitcher platter pasta oval
        kopp tekopp minikopp bolle asjett miniasjett minitallerken tallerken skål dyppeskål serveringsskål mugge karaffel fat
        pastatallerken muki teemuki minimuki kuppi kulho lautanen minilautanen pikkulautanen kaadin dippikulho tarjoilukulho
        pastakulho ovaali""".split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
    private val size = Regex("^\\d+(?:[.,]\\d+)?(?:l|cl|ml|cm|mm)?$", RegexOption.IGNORE_CASE)

    /** "Moomin mug 0,3L Winternight glow" -> "Winternight glow"; null when the title does not follow that pattern. */
    fun motif(title: String): String? {
        var t = title.trim().replace(Regex(",\\s*Beams$"), "")
        t = t.replace(Regex("\\s+\\d+\\s*(?:pc|pcs|stk|kpl)\\.?$", RegexOption.IGNORE_CASE), "")
        t = t.replace('´', '\'').replace(' ', ' ')
        t = t.replace(Regex("(\\d)\\s+(l|cl|ml|cm|mm)\\b", RegexOption.IGNORE_CASE), "$1$2")
        t = t.replace(Regex("([a-zäöå])(\\d+(?:[.,]\\d+)?(?:l|cl|ml|cm|mm))\\b", RegexOption.IGNORE_CASE), "$1 $2")
        val words = t.split(' ').filter { it.isNotBlank() }.toMutableList()
        if (words.isNotEmpty() && words[0].lowercase() in brands) words.removeAt(0)
        while (words.isNotEmpty() && (words[0].lowercase().trim(',') in typeWords || size.matches(words[0].trim(',')))) words.removeAt(0)
        val name = words.joinToString(" ").trim(' ', ',', '-', '–')
        if (name.isEmpty()) return null
        val parts = name.split(' ')
        if (parts.any { size.matches(it) && it.any(Char::isDigit) }) return null
        if (parts.takeLast(2).any { it.lowercase() in typeWords - "mini" }) return null
        return name.replaceFirstChar { it.uppercase() }
    }

    /** A gift box of several mugs ("Sweethearts & Loving Care 2pc", "Blindbox"): not an item of its own. */
    private fun isGiftBox(p: Product, kind: Category): Boolean =
        (kind == Category.Kopp || kind == Category.MiniKopp) &&
            (Regex("\\d+\\s*(?:pc|pcs)\\b", RegexOption.IGNORE_CASE).containsMatchIn(p.title) || p.title.contains("blindbox", ignoreCase = true))

    private fun loose(s: String) = Search.key(s).removePrefix("the ").replace(" ", "")

    /**
     * The catalog entry a product is, by name: the motif, or the motif with words dropped from the end
     * ("Moominpappa grey" is the Moominpappa mug), of the same kind; only when exactly one entry fits.
     */
    fun matchByName(catalog: Catalog, motif: String, kind: Category): CatalogEntry? {
        val sameKind = catalog.entries.filter { it.category == kind }
        var words = motif.split(' ')
        while (words.isNotEmpty()) {
            val wanted = loose(words.joinToString(" "))
            val hits = sameKind.filter { e ->
                (listOf(e.name) + e.otherNames + e.namesNo + listOfNotNull(e.nameFi))
                    .any { n -> loose(n) == wanted || loose(n.replace(Regex("\\s*0[.,][34]\\s*l$", RegexOption.IGNORE_CASE), "")) == wanted }
            }
            if (hits.size == 1) return hits[0]
            if (hits.size > 1) return null
            words = words.dropLast(1)
        }
        return null
    }

    data class Found(
        /** Products to add as new catalog entries. */
        val added: List<CatalogEntry>,
        /** Products that turned out to be catalog items already (or gift boxes): not looked at again. */
        val known: Set<Long>,
    )

    /**
     * The tableware in [products] (English list) that the catalog lacks. [seen] are products earlier checks already
     * dealt with. [no]/[fi] are the Norwegian and Finnish lists (by product id) for the names; may be empty.
     */
    fun findNew(
        products: List<Product>,
        catalog: Catalog,
        seen: Set<Long>,
        no: Map<Long, Product> = emptyMap(),
        fi: Map<Long, Product> = emptyMap(),
        now: Long = System.currentTimeMillis(),
    ): Found {
        val skip = catalog.bundledShopIds + seen + catalog.fetched.value.flatMap { it.shopIds }
        val added = mutableListOf<CatalogEntry>()
        val known = mutableSetOf<Long>()
        for (p in products) {
            if (p.id in skip) continue
            val kind = kind(p.productType) ?: continue
            val motif = motif(p.title)
            if (motif == null || isGiftBox(p, kind) || matchByName(catalog, motif, kind) != null) {
                known += p.id
                continue
            }
            val big = kind == Category.Kopp && Regex("0,4\\s*l", RegexOption.IGNORE_CASE).containsMatchIn(p.title)
            fun localName(list: Map<Long, Product>) = list[p.id]?.title?.let(::motif)?.takeIf { Search.key(it) != Search.key(motif) }
            added += CatalogEntry(
                id = Catalog.SHOP_PREFIX + p.id,
                name = if (big) "$motif 0.4l" else motif,
                otherNames = emptyList(),
                category = kind,
                year = null, yearEnd = null, ongoing = true, season = null, series = null, designer = null,
                motifSource = null, stamp = null,
                description = p.bodyHtml?.let(::plainText)?.takeIf { it.isNotBlank() },
                moreUrl = "$SHOP/products/${p.handle}",
                nameFi = localName(fi),
                namesNo = listOfNotNull(localName(no)),
                shopIds = listOf(p.id),
                fetchedAt = now,
            )
        }
        return Found(added, known)
    }

    /** Shop descriptions are short HTML; tags out, the common entities decoded (plain Kotlin, so it runs in unit tests). */
    internal fun plainText(html: String): String = html
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace(Regex("\\s+"), " ").trim()
}
