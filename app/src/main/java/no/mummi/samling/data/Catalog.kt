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
)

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

/** The catalog entry whose name equals [name] (ignoring case), if exactly one does. */
fun Catalog.matchByName(name: String, category: Category? = null): CatalogEntry? =
    entries.filter { it.name.equals(name.trim(), ignoreCase = true) && (category == null || it.category == category) }.singleOrNull()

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

class Catalog(val entries: List<CatalogEntry>, private val imageIds: Set<String> = emptySet()) {
    /** Asset path of the bundled catalog picture for [id], or null if there is none. */
    fun imageUri(id: String): String? = if (id in imageIds) "file:///android_asset/catalog-img/$id.jpg" else null

    fun find(id: String?): CatalogEntry? = id?.let { wanted -> entries.firstOrNull { it.id == wanted } }

    /** Compact one-line-per-item listing for the recognition prompt. */
    fun asPromptList(): String = entries.joinToString("\n") { e ->
        listOfNotNull(
            e.id, e.name, e.otherNames.takeIf { it.isNotEmpty() }?.joinToString("/"),
            e.yearsText(), e.season?.name, e.series,
            e.category.takeIf { it != Category.Kopp }?.let { "[" + it.name + "]" },
        ).joinToString(" | ")
    }

    companion object {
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
                )
            }, images)
        }.getOrDefault(Catalog(emptyList()))
    }
}
