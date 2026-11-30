package no.mummi.samling.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * One thing inside a set: a catalog entry when known, otherwise just a name. [kind] says what the piece is
 * (a mini mug, a mug …) so it shows under that filter; null for parts saved before kinds were kept.
 * Identical pieces are separate parts: four Snow Moonlight mini mugs are four parts.
 */
data class SetPart(val catalogId: String?, val name: String, val kind: Category? = null)

/** Stored on the item as a JSON array, so the column stays a single text value. */
object SetParts {
    fun encode(parts: List<SetPart>): String? = parts.takeIf { it.isNotEmpty() }?.let { list ->
        JSONArray().apply {
            list.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.catalogId ?: JSONObject.NULL); put("name", p.name)
                    p.kind?.let { put("kind", it.name) }
                })
            }
        }.toString()
    }

    fun decode(text: String?): List<SetPart> = runCatching {
        val arr = JSONArray(text ?: return emptyList())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val id = if (o.isNull("id")) null else o.optString("id").takeIf { it.isNotBlank() }
            val kind = o.optString("kind").takeIf { it.isNotBlank() }?.let { k -> runCatching { Category.valueOf(k) }.getOrNull() }
            if (name.isEmpty() && id == null) null else SetPart(id, name, kind)
        }
    }.getOrDefault(emptyList())
}

/** Catalog ids of the things in this set (empty for anything that is not a set). */
fun CollectionItem.setCatalogIds(catalog: Catalog? = null): Set<String> =
    if (category == Category.Sett) SetParts.decode(setContents)
        // with a catalog: only pieces of the entry's own kind (four mini mugs linked to a mug's motif do not own the mug)
        .filter { part -> catalog == null || part.kindIn(catalog) == catalog.find(part.catalogId)?.category }
        .mapNotNull { it.catalogId }.toSet()
    else emptySet()

/** The parts of a set (empty for anything else). */
fun CollectionItem.setParts(): List<SetPart> = if (category == Category.Sett) SetParts.decode(setContents) else emptyList()

/** How many pieces this counts as: a set with listed contents counts each piece, anything else counts one. */
fun CollectionItem.pieces(): Int = setParts().size.coerceAtLeast(1)

/** What a part is: its own kind, else the kind of the catalog entry it is linked to. */
fun SetPart.kindIn(catalog: Catalog): Category? = kind ?: catalog.find(catalogId)?.category
