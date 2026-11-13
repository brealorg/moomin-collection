package no.mummi.samling.data

import org.json.JSONArray
import org.json.JSONObject

/** One thing inside a set: a catalog entry when known, otherwise just a name. */
data class SetPart(val catalogId: String?, val name: String)

/** Stored on the item as a JSON array, so the column stays a single text value. */
object SetParts {
    fun encode(parts: List<SetPart>): String? = parts.takeIf { it.isNotEmpty() }?.let { list ->
        JSONArray().apply {
            list.forEach { p -> put(JSONObject().apply { put("id", p.catalogId ?: JSONObject.NULL); put("name", p.name) }) }
        }.toString()
    }

    fun decode(text: String?): List<SetPart> = runCatching {
        val arr = JSONArray(text ?: return emptyList())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val id = if (o.isNull("id")) null else o.optString("id").takeIf { it.isNotBlank() }
            if (name.isEmpty() && id == null) null else SetPart(id, name)
        }
    }.getOrDefault(emptyList())
}

/** Catalog ids of the things in this set (empty for anything that is not a set). */
fun CollectionItem.setCatalogIds(): Set<String> =
    if (category == Category.Sett) SetParts.decode(setContents).mapNotNull { it.catalogId }.toSet() else emptySet()
