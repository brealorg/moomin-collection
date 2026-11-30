package no.mummi.samling.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What the backup needs from the database; the Room-backed version is [RoomBackupStore]. */
interface BackupStore {
    suspend fun items(): List<CollectionItem>
    suspend fun points(): List<PricePoint>
    suspend fun item(id: String): CollectionItem?
    suspend fun save(item: CollectionItem)
    suspend fun save(point: PricePoint)
}

class RoomBackupStore(private val dao: CollectionDao, private val priceDao: PricePointDao) : BackupStore {
    override suspend fun items() = dao.getAll()
    override suspend fun points() = priceDao.getAll()
    override suspend fun item(id: String) = dao.getRaw(id)
    override suspend fun save(item: CollectionItem) = dao.upsert(item)
    override suspend fun save(point: PricePoint) = priceDao.insert(point)
}

data class ExportSummary(val items: Int, val photos: Int)
data class ImportSummary(val added: Int, val updated: Int, val unchanged: Int, val photos: Int)

class BackupException(message: String) : Exception(message)

/** Human-readable words for the CSV, in the app's language (the database keeps internal names). */
class CsvText(
    val status: (Status) -> String,
    val category: (Category) -> String,
    val season: (Season) -> String,
    val condition: (Condition) -> String,
    val yes: String,
)

/**
 * ZIP backup of the whole collection: `collection.json` (items and price estimates, including
 * soft-deleted rows so a later sync sees the deletes) plus `photos/<file>`. The API key and
 * settings are never included. Restoring merges: the newest `updatedAt` wins per item.
 */
class Backup(private val store: BackupStore, private val photoDir: File, private val words: SearchWordsStore? = null) {

    suspend fun exportZip(out: OutputStream): ExportSummary {
        val items = store.items()
        val points = store.points()
        val photoNames = items.flatMap { listOfNotNull(it.motifPhotoPath, it.motifBackPhotoPath, it.bottomPhotoPath) }
            .distinct().filter { File(photoDir, it).isFile }

        val json = JSONObject()
            .put("app", FORMAT).put("version", VERSION).put("exportedAt", System.currentTimeMillis())
            .put("items", JSONArray(items.map { it.toJson() }))
            .put("pricePoints", JSONArray(points.map { it.toJson() }))
            .put("searchWords", JSONObject(words?.all().orEmpty()))
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY))
            zip.write(json.toString(1).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            photoNames.forEach { name ->
                zip.putNextEntry(ZipEntry("photos/$name"))
                File(photoDir, name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return ExportSummary(items.count { it.deletedAt == null }, photoNames.size)
    }

    suspend fun importZip(input: InputStream): ImportSummary {
        var added = 0; var updated = 0; var unchanged = 0; var photos = 0
        var sawJson = false
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name == JSON_ENTRY -> {
                        sawJson = true
                        val root = try { JSONObject(String(zip.readBytes(), Charsets.UTF_8)) } catch (e: Exception) {
                            throw BackupException("collection.json is not valid")
                        }
                        if (root.optString("app") != FORMAT) throw BackupException("Not a backup from this app")
                        if (root.optInt("version", 0) > VERSION) throw BackupException("Backup is from a newer version of the app")
                        val items = root.optJSONArray("items") ?: JSONArray()
                        for (i in 0 until items.length()) {
                            val incoming = itemFromJson(items.getJSONObject(i))
                            val existing = store.item(incoming.id)
                            when {
                                existing == null -> { store.save(incoming); added++ }
                                incoming.updatedAt > existing.updatedAt -> { store.save(incoming); updated++ }
                                else -> unchanged++
                            }
                        }
                        val points = root.optJSONArray("pricePoints") ?: JSONArray()
                        for (i in 0 until points.length()) store.save(pointFromJson(points.getJSONObject(i)))
                        root.optJSONObject("searchWords")?.let { o ->
                            words?.addMissing(o.keys().asSequence().associateWith { k -> o.getString(k) })
                        }
                    }
                    entry.name.startsWith("photos/") && !entry.isDirectory -> {
                        val name = entry.name.removePrefix("photos/")
                        // Only plain file names: nothing from the zip can escape the photo folder.
                        if (SAFE_NAME.matches(name)) {
                            val target = File(photoDir, name)
                            if (!target.exists()) {
                                // Write to a temp file and rename it into place, so an interrupted restore never
                                // leaves a half-written photo under the real name (a later restore would skip it).
                                val part = File(photoDir, "$name$PARTIAL")
                                try {
                                    part.outputStream().use { zip.copyTo(it) }
                                    if (!part.renameTo(target)) throw BackupException("Could not save photo $name")
                                    photos++
                                } finally {
                                    part.delete()
                                }
                            }
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        if (!sawJson) throw BackupException("Not a backup from this app")
        return ImportSummary(added, updated, unchanged, photos)
    }

    /** One row per item (collection and wishlist), for spreadsheets. Facts from the catalog are filled in. */
    suspend fun exportCsv(out: OutputStream, catalog: Catalog, headers: List<String>, text: CsvText) {
        val latest = store.points().groupBy { it.itemId }.mapValues { (_, l) -> l.maxBy { it.checkedAt } }
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("\uFEFF") // BOM so Excel reads the UTF-8 (æøå) correctly
            w.write(csvRow(headers)); w.write("\r\n")
            store.items().filter { it.deletedAt == null }.map { it.withCatalog(catalog) }.sortedBy { it.name.lowercase() }.forEach { i ->
                val p = latest[i.id]
                w.write(
                    csvRow(
                        listOf(
                            i.name, text.status(i.status), text.category(i.category), i.year?.toString(), i.series, i.season?.let(text.season), i.designer,
                            i.motifSource, i.condition?.let(text.condition), if (i.originalBox) text.yes else "",
                            if (i.originalSticker) text.yes else "", if (i.hangTag) text.yes else "",
                            if (i.sealed) text.yes else "", SetParts.decode(i.setContents).joinToString("; ") { it.name }.ifEmpty { null }, i.purchasePriceNok?.toString(),
                            i.ownValueNok?.toString(), p?.lowNok?.toString(), p?.highNok?.toString(),
                            p?.let { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it.checkedAt)) },
                            i.note, i.catalogId,
                        )
                    )
                )
                w.write("\r\n")
            }
        }
    }

    companion object {
        const val FORMAT = "moomin-collection"
        const val VERSION = 1
        private const val JSON_ENTRY = "collection.json"
        private val SAFE_NAME = Regex("^[A-Za-z0-9._-]+$")
        /** Suffix of a photo still being restored; such files are never treated as photos. */
        const val PARTIAL = ".part"
    }
}

/** RFC 4180 style: quote cells containing a comma, quote or newline, and double any quotes. */
fun csvRow(cells: List<String?>): String = cells.joinToString(",") { c ->
    val v = c.orEmpty()
    if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
}

// ---------- JSON mapping (every CollectionItem field must appear here; a test enforces it) ----------

fun CollectionItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("catalogId", catalogId ?: JSONObject.NULL); put("name", name)
    put("category", category.name); put("series", series ?: JSONObject.NULL); put("year", year ?: JSONObject.NULL)
    put("season", season?.name ?: JSONObject.NULL); put("designer", designer ?: JSONObject.NULL)
    put("motifSource", motifSource ?: JSONObject.NULL); put("status", status.name)
    put("condition", condition?.name ?: JSONObject.NULL); put("originalBox", originalBox)
    put("originalSticker", originalSticker); put("hangTag", hangTag)
    put("sealed", sealed); put("setContents", setContents ?: JSONObject.NULL)
    put("purchasePriceNok", purchasePriceNok ?: JSONObject.NULL); put("ownValueNok", ownValueNok ?: JSONObject.NULL)
    put("note", note ?: JSONObject.NULL); put("motifPhotoPath", motifPhotoPath ?: JSONObject.NULL)
    put("bottomPhotoPath", bottomPhotoPath ?: JSONObject.NULL); put("stampInfo", stampInfo ?: JSONObject.NULL)
    put("motifBackPhotoPath", motifBackPhotoPath ?: JSONObject.NULL)
    put("addedBy", addedBy ?: JSONObject.NULL); put("inCatalog", inCatalog)
    put("createdAt", createdAt); put("updatedAt", updatedAt); put("deletedAt", deletedAt ?: JSONObject.NULL)
}

private fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else getString(k)
private fun JSONObject.int(k: String): Int? = if (isNull(k) || !has(k)) null else getInt(k)
private fun JSONObject.lng(k: String): Long? = if (isNull(k) || !has(k)) null else getLong(k)
private inline fun <reified E : Enum<E>> JSONObject.enum(k: String): E? = str(k)?.let { n -> enumValues<E>().firstOrNull { it.name == n } }

/**
 * A photo file name from a backup or the shared copy: a plain name in the photo folder, or null. A path such as
 * "../databases/mummi.db" would otherwise let a broken or crafted file read (and upload) other app files.
 */
private fun JSONObject.photoName(key: String): String? = str(key)?.takeIf { Regex("^[A-Za-z0-9._-]+$").matches(it) && it != "." && it != ".." }

fun itemFromJson(o: JSONObject) = CollectionItem(
    id = o.getString("id"), catalogId = o.str("catalogId"), name = o.getString("name"),
    category = o.enum<Category>("category") ?: Category.Annet, series = o.str("series"), year = o.int("year"),
    season = o.enum<Season>("season"), designer = o.str("designer"), motifSource = o.str("motifSource"),
    status = o.enum<Status>("status") ?: Status.Samling, condition = o.enum<Condition>("condition"),
    originalBox = o.optBoolean("originalBox"), originalSticker = o.optBoolean("originalSticker"), hangTag = o.optBoolean("hangTag"),
    sealed = o.optBoolean("sealed"), setContents = o.str("setContents"),
    purchasePriceNok = o.int("purchasePriceNok"), ownValueNok = o.int("ownValueNok"),
    note = o.str("note"), motifPhotoPath = o.photoName("motifPhotoPath"), motifBackPhotoPath = o.photoName("motifBackPhotoPath"),
    bottomPhotoPath = o.photoName("bottomPhotoPath"), stampInfo = o.str("stampInfo"),
    addedBy = o.str("addedBy"), inCatalog = o.optBoolean("inCatalog"), createdAt = o.getLong("createdAt"), updatedAt = o.getLong("updatedAt"), deletedAt = o.lng("deletedAt"),
)

fun PricePoint.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("itemId", itemId); put("checkedAt", checkedAt); put("lowNok", lowNok ?: JSONObject.NULL)
    put("highNok", highNok ?: JSONObject.NULL); put("basis", basis); put("confidence", confidence)
    put("note", note ?: JSONObject.NULL); put("sourcesJson", sourcesJson)
}

fun pointFromJson(o: JSONObject) = PricePoint(
    id = o.getString("id"), itemId = o.getString("itemId"), checkedAt = o.getLong("checkedAt"),
    lowNok = o.int("lowNok"), highNok = o.int("highNok"), basis = o.getString("basis"), confidence = o.getString("confidence"),
    note = o.str("note"), sourcesJson = o.optString("sourcesJson", "[]"),
)
