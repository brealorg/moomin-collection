package no.mummi.samling.data

import android.content.Context
import org.json.JSONObject

/** One known Mummi item. Facts only; the user's own photos are never part of the catalog. */
data class CatalogEntry(
    val id: String,
    val name: String,
    val otherNames: List<String>,
    val category: Category,
    val year: Int?,
    /** Last year in production; null with [ongoing] = no end year listed in the source. */
    val yearEnd: Int?,
    val ongoing: Boolean,
    val season: Season?,
    val series: String?,
    val designer: String?,
    val motifSource: String?,
    val stamp: String?,
    /** Short description from the moomin.com guide (English). */
    val description: String? = null,
    /** moomin.com article about the mug, opened in the browser. */
    val moreUrl: String? = null,
    /** Finnish name from the Finnish version of the guide; sellers on Tori use it. */
    val nameFi: String? = null,
    /** Finn search words from what Norwegian shops call this mug (only some mugs have them). */
    val finnQuery: String? = null,
    /** Added by the user from one of their own items (id "u-<itemId>"); not part of the bundled catalog. */
    val custom: Boolean = false,
    /** For custom entries: file URI of the item's own photo, used as the catalog picture. */
    val localImage: String? = null,
    /** Who made it when it is not Arabia (e.g. "Porsgrund"); null = Arabia, like most of the catalog. */
    val maker: String? = null,
    /** What Norwegian shops call it ("Ferieklar" for Holiday Rush); used for search and name matching. */
    val namesNo: List<String> = emptyList(),
    /** Moomin Arabia's product ids for this entry (moominarabia.com), so the weekly check knows it already. */
    val shopIds: List<Long> = emptyList(),
    /** Set on entries the weekly check found in the shop (not in the bundled catalog): when it was added. */
    val fetchedAt: Long? = null,
)

/** True for an entry the app found in Moomin Arabia's shop by itself (shown as "New"). */
val CatalogEntry.isNew: Boolean get() = fetchedAt != null

/** The maker to name in searches and prompts: the entry's own, else Arabia. */
val CatalogEntry.makerName: String get() = maker ?: "Arabia"

/**
 * Fills fields the user has not set from the catalog entry the item is linked to.
 * Values the user typed always win; only null/blank fields are filled.
 */
fun CollectionItem.withCatalog(catalog: Catalog): CollectionItem {
    val e = catalog.find(catalogId) ?: return this
    fun String?.orCatalog(value: String?) = this?.takeIf { it.isNotBlank() } ?: value
    return copy(
        year = year ?: e.year,
        season = season ?: e.season,
        series = series.orCatalog(e.series),
        designer = designer.orCatalog(e.designer),
        motifSource = motifSource.orCatalog(e.motifSource),
    )
}

/**
 * The catalog entry known by exactly [name] (ignoring case and punctuation), if exactly one is: its English name,
 * its Finnish name or one of its other names. So "Uimahuone" or "Bath house" both find the pitcher.
 */
fun Catalog.matchByName(name: String, category: Category? = null): CatalogEntry? {
    val wanted = nameKey(name).ifEmpty { return null }
    return entries.filter { e ->
        (category == null || e.category == category) &&
            (listOf(e.name) + listOfNotNull(e.nameFi) + e.namesNo + e.otherNames).any { nameKey(it) == wanted }
    }.singleOrNull()
}

private fun nameKey(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/**
 * The catalog entry for this item only when it is the same kind of thing (a plate linked to a plate entry).
 * A bowl or plate that merely borrows a mug's illustration is linked to a mug entry and gets null here,
 * so that mug's product picture is not shown as if it were the item itself.
 */
fun Catalog.sameKindEntry(item: CollectionItem): CatalogEntry? = find(item.catalogId)?.takeIf { it.category == item.category }

/** "1990–1993", "1996–" (no end listed), "2017", or null when no year is known. */
fun CatalogEntry.yearsText(): String? = when {
    year == null -> null
    ongoing -> "$year–"
    yearEnd != null && yearEnd != year -> "$year–$yearEnd"
    else -> year.toString()
}

class Catalog(
    private val bundled: List<CatalogEntry>,
    private val imageIds: Set<String> = emptySet(),
    val version: Int = 1,
    /** Shop products that are not catalog items (towels, bags ...) or were left out on purpose. */
    val knownShopIds: Set<Long> = emptySet(),
) {
    private val customEntries = kotlinx.coroutines.flow.MutableStateFlow<List<CatalogEntry>>(emptyList())
    private val fetchedEntries = kotlinx.coroutines.flow.MutableStateFlow<List<CatalogEntry>>(emptyList())
    /** Entries the user added from their own items; emits again whenever they change. */
    val custom: kotlinx.coroutines.flow.StateFlow<List<CatalogEntry>> = customEntries
    /** Entries the weekly shop check added (newest first); emits again whenever it finds more. */
    val fetched: kotlinx.coroutines.flow.StateFlow<List<CatalogEntry>> = fetchedEntries

    fun setCustom(list: List<CatalogEntry>) { customEntries.value = list }

    /** Entries found in the shop; ones a newer bundled catalog already has (same product id) are left out. */
    fun setFetched(list: List<CatalogEntry>) {
        val bundledIds = bundledShopIds
        fetchedEntries.value = list.filter { e -> e.shopIds.none { it in bundledIds } }.sortedByDescending { it.fetchedAt }
    }

    /** Every shop product id the bundled catalog knows, as an item or as something to leave out. */
    val bundledShopIds: Set<Long> by lazy { knownShopIds + bundled.flatMap { it.shopIds } }

    /** The bundled catalog, the entries found in the shop and the user's own entries. */
    val entries: List<CatalogEntry> get() = fetchedEntries.value + bundled + customEntries.value

    /** Asset path of the bundled catalog picture for [id], or null if there is none. */
    fun imageUri(id: String): String? =
        if (id in imageIds) "file:///android_asset/catalog-img/$id.jpg"
        else find(id)?.let { e -> if (e.id in imageIds) "file:///android_asset/catalog-img/${e.id}.jpg" else e.localImage }

    /**
     * The bundled entries' names (English, Finnish, Norwegian, other names) grouped by the English name, so a plate
     * or mini mug with the mug's motif ("Holiday rush") is also found by the mug's Norwegian or Finnish name.
     */
    private val motifNames: Map<String, Set<String>> by lazy {
        bundled.groupBy { Search.key(it.name) }
            .mapValues { (_, list) -> list.flatMapTo(LinkedHashSet()) { listOfNotNull(it.nameFi) + it.namesNo + it.otherNames } }
    }

    /** Everything a search may match for [e]: its names in every language, the motif's other names, series and maker. */
    fun searchTexts(e: CatalogEntry): List<String> =
        listOfNotNull(e.name, e.nameFi, e.series, e.maker) + e.namesNo + e.otherNames +
            (if (e.custom) emptySet() else motifNames[Search.key(e.name)].orEmpty())

    /** True when [query] is blank or matches [e] (see [searchTexts]). */
    fun matches(e: CatalogEntry, query: String): Boolean = Search.matches(query, searchTexts(e))

    fun find(id: String?): CatalogEntry? = id?.let { wanted ->
        when {
            wanted.startsWith("u-") -> customEntries.value.firstOrNull { it.id == wanted }
            // found in the shop; once a newer app version bundles the product, the bundled entry takes its place
            wanted.startsWith(SHOP_PREFIX) -> fetchedEntries.value.firstOrNull { it.id == wanted }
                ?: wanted.removePrefix(SHOP_PREFIX).toLongOrNull()?.let { pid -> bundled.firstOrNull { pid in it.shopIds } }
            else -> bundled.firstOrNull { it.id == wanted }
        }
    }

    /** Compact one-line-per-item listing for the recognition prompt. */
    fun asPromptList(): String = entries.joinToString("\n") { e ->
        listOfNotNull(
            e.id, e.name, e.otherNames.takeIf { it.isNotEmpty() }?.joinToString("/"),
            e.yearsText(), e.season?.name, e.series,
            e.category.takeIf { it != Category.Kopp }?.let { "[" + it.name + "]" },
            e.maker?.let { "(by $it)" },
        ).joinToString(" | ")
    }

    companion object {
        /** Id prefix of entries found in the shop: "shop-" + Moomin Arabia's product id. */
        const val SHOP_PREFIX = "shop-"

        fun load(context: Context): Catalog = runCatching {
            val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(text).getJSONArray("items")
            val images = context.assets.list("catalog-img").orEmpty()
                .filter { it.endsWith(".jpg") }.map { it.removeSuffix(".jpg") }.toSet()
            Catalog((0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                fun str(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }
                CatalogEntry(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    otherNames = o.optJSONArray("otherNames")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                    category = runCatching { Category.valueOf(o.optString("category", "Kopp")) }.getOrDefault(Category.Kopp),
                    year = if (o.has("year") && !o.isNull("year")) o.getInt("year") else null,
                    yearEnd = if (o.has("yearEnd") && !o.isNull("yearEnd")) o.getInt("yearEnd") else null,
                    ongoing = o.optBoolean("ongoing", false),
                    season = runCatching { Season.valueOf(o.optString("season")) }.getOrNull(),
                    series = str("series"),
                    designer = str("designer"),
                    motifSource = str("motifSource"),
                    stamp = str("stamp"),
                    description = str("description"),
                    moreUrl = str("moreUrl"),
                    nameFi = str("nameFi"),
                    finnQuery = str("finnQuery"),
                    maker = str("maker"),
                    namesNo = o.optJSONArray("namesNo")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                    shopIds = o.optJSONArray("shopIds")?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty(),
                )
            }, images, JSONObject(text).optInt("version", 1),
                JSONObject(text).optJSONArray("knownShopIds")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() }.orEmpty())
        }.getOrDefault(Catalog(emptyList()))
    }
}

/** A catalog entry built from one of the user's own items that they added to the catalog. */
fun CollectionItem.toCatalogEntry(photoUri: String?) = CatalogEntry(
    id = "u-$id", name = name, otherNames = emptyList(), category = category, year = year, yearEnd = null,
    ongoing = false, season = season, series = series, designer = designer, motifSource = motifSource, stamp = null,
    custom = true, localImage = photoUri,
)
