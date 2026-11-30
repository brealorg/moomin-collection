package no.mummi.samling.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private class FakeStore : BackupStore {
    val itemsById = linkedMapOf<String, CollectionItem>()
    val pointsById = linkedMapOf<String, PricePoint>()
    override suspend fun items() = itemsById.values.toList()
    override suspend fun points() = pointsById.values.toList()
    override suspend fun item(id: String) = itemsById[id]
    override suspend fun save(item: CollectionItem) { itemsById[item.id] = item }
    override suspend fun save(point: PricePoint) { pointsById[point.id] = point }
}

private class FakeWords(initial: Map<String, String> = emptyMap()) : SearchWordsStore {
    val map = initial.toMutableMap()
    override fun all(): Map<String, String> = map
    override fun addMissing(entries: Map<String, String>) { entries.forEach { (k, v) -> map.putIfAbsent(k, v) } }
}

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private val full = CollectionItem(
        id = "item-1", catalogId = "m113", name = "Stinky in Action, \"special\"", category = Category.Kopp, series = "Alphabet",
        year = 2022, season = Season.Vinter, designer = "Tove Slotte", motifSource = "A (1956); B (1957)", status = Status.Samling,
        condition = Condition.God, originalBox = true, originalSticker = true, hangTag = true, sealed = true, setContents = SetParts.encode(listOf(SetPart("m1", "Mini A"), SetPart(null, "Mini B"))), purchasePriceNok = 150, ownValueNok = 900, note = "Gift, from dad",
        motifPhotoPath = "a.jpg", motifBackPhotoPath = "b.jpg", bottomPhotoPath = "c.jpg", stampInfo = "{\"legible\":true}",
        addedBy = "Kari", createdAt = 100, updatedAt = 200, deletedAt = null,
    )
    private val point = PricePoint(id = "p1", itemId = "item-1", checkedAt = 5, lowNok = 400, highNok = 800, basis = "Sold", confidence = "High", note = "n", sourcesJson = "[]")

    @Test fun everyItemFieldIsWrittenToTheBackup() {
        // If a field is added to CollectionItem but not to toJson(), it would silently be lost in backups.
        val keys = full.toJson().keys().asSequence().toSet()
        val fields = CollectionItem::class.java.declaredFields.map { it.name }.filter { !it.startsWith("$") && it != "Companion" }
        assertEquals("fields missing from toJson()", emptySet<String>(), fields.toSet() - keys)
    }

    @Test fun itemSurvivesAJsonRoundTrip() {
        assertEquals(full, itemFromJson(full.toJson()))
        val deleted = full.copy(deletedAt = 300, note = null, season = null)
        assertEquals(deleted, itemFromJson(deleted.toJson()))
    }

    @Test fun aPhotoNameThatIsAPathIsDropped() {
        // a broken or crafted backup (or shared copy) must not point at other files in the app's folder
        val bad = full.copy(motifPhotoPath = "../databases/mummi.db", motifBackPhotoPath = "..", bottomPhotoPath = "sub/c.jpg")
        val back = itemFromJson(bad.toJson())
        assertEquals(null, back.motifPhotoPath); assertEquals(null, back.motifBackPhotoPath); assertEquals(null, back.bottomPhotoPath)
        assertEquals("a.jpg", itemFromJson(full.toJson()).motifPhotoPath)
    }

    @Test fun exportThenImportRestoresItemsPointsAndPhotos() = runBlocking {
        val photos = tmp.newFolder("photos").apply { listOf("a.jpg", "b.jpg", "c.jpg").forEach { File(this, it).writeText("img-$it") } }
        val source = FakeStore().apply { save(full); save(point) }
        val zip = ByteArrayOutputStream().also { Backup(source, photos).exportZip(it) }.toByteArray()

        val newPhotos = tmp.newFolder("new")
        val target = FakeStore()
        val summary = Backup(target, newPhotos).importZip(ByteArrayInputStream(zip))
        assertEquals(ImportSummary(added = 1, updated = 0, unchanged = 0, photos = 3), summary)
        assertEquals(full, target.itemsById["item-1"]); assertEquals(point, target.pointsById["p1"])
        assertEquals("img-b.jpg", File(newPhotos, "b.jpg").readText())
    }

    @Test fun importMergesNewestWinsAndNeverTouchesNewerLocalData() = runBlocking {
        val photos = tmp.newFolder("p")
        val backupStore = FakeStore().apply { save(full.copy(updatedAt = 200, name = "From backup")) }
        val zip = ByteArrayOutputStream().also { Backup(backupStore, photos).exportZip(it) }.toByteArray()

        val newer = FakeStore().apply { save(full.copy(updatedAt = 500, name = "Edited later on this phone")) }
        assertEquals(1, Backup(newer, tmp.newFolder("q")).importZip(ByteArrayInputStream(zip)).unchanged)
        assertEquals("Edited later on this phone", newer.itemsById["item-1"]!!.name)

        val older = FakeStore().apply { save(full.copy(updatedAt = 100, name = "Old")) }
        assertEquals(1, Backup(older, tmp.newFolder("r")).importZip(ByteArrayInputStream(zip)).updated)
        assertEquals("From backup", older.itemsById["item-1"]!!.name)
    }

    @Test fun searchWordsTravelWithTheBackupAndNeverOverwriteLocalCorrections() = runBlocking {
        val out = ByteArrayOutputStream()
        Backup(FakeStore(), tmp.newFolder("a"), FakeWords(mapOf("Finn:m014" to "mummipappa", "Tori:m014" to "muumipappa"))).exportZip(out)

        val local = FakeWords(mapOf("Finn:m014" to "my own words"))     // this phone already corrected Finn for m014
        Backup(FakeStore(), tmp.newFolder("b"), local).importZip(ByteArrayInputStream(out.toByteArray()))

        assertEquals("my own words", local.map["Finn:m014"])           // not overwritten
        assertEquals("muumipappa", local.map["Tori:m014"])             // missing one added
    }

    @Test fun softDeletedItemsAreCarriedSoADeleteSurvivesRestore() = runBlocking {
        val photos = tmp.newFolder("p")
        val store = FakeStore().apply { save(full.copy(deletedAt = 999)) }
        val zip = ByteArrayOutputStream().also { Backup(store, photos).exportZip(it) }.toByteArray()
        val target = FakeStore()
        Backup(target, tmp.newFolder("q")).importZip(ByteArrayInputStream(zip))
        assertEquals(999L, target.itemsById["item-1"]!!.deletedAt)
    }

    @Test fun zipEntriesCannotEscapeThePhotoFolder() = runBlocking {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("collection.json")); z.write("{\"app\":\"moomin-collection\",\"version\":1,\"items\":[],\"pricePoints\":[]}".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("photos/../evil.jpg")); z.write("x".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("photos/ok.jpg")); z.write("y".toByteArray()); z.closeEntry()
        }
        val dir = tmp.newFolder("safe")
        val summary = Backup(FakeStore(), dir).importZip(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, summary.photos); assertTrue(File(dir, "ok.jpg").exists())
        assertFalse(File(dir.parentFile, "evil.jpg").exists())
    }

    @Test fun rejectsFilesThatAreNotThisAppsBackup() {
        val out = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("other.txt")); z.write("x".toByteArray()); z.closeEntry() } }
        try { runBlocking { Backup(FakeStore(), tmp.newFolder("x")).importZip(ByteArrayInputStream(out.toByteArray())) }; fail("expected BackupException") }
        catch (e: BackupException) { /* expected */ }
        val newer = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("collection.json")); z.write("{\"app\":\"moomin-collection\",\"version\":99}".toByteArray()); z.closeEntry() } }
        try { runBlocking { Backup(FakeStore(), tmp.newFolder("y")).importZip(ByteArrayInputStream(newer.toByteArray())) }; fail("expected BackupException") }
        catch (e: BackupException) { /* expected */ }
    }

    @Test fun csvQuotesCommasQuotesAndNewlines() {
        assertEquals("plain,\"a,b\",\"say \"\"hi\"\"\",,\"two\nlines\"", csvRow(listOf("plain", "a,b", "say \"hi\"", null, "two\nlines")))
    }

    @Test fun csvHasReadableWordsHeaderAndBom() = runBlocking {
        val store = FakeStore().apply {
            save(full); save(full.copy(id = "gone", name = "Deleted one", deletedAt = 5)); save(point)
        }
        val text = CsvText(
            status = { if (it == Status.Samling) "Collection" else "Wishlist" }, category = { "Mug" },
            season = { "Winter" }, condition = { "Good" }, yes = "yes",
        )
        val out = ByteArrayOutputStream()
        Backup(store, tmp.newFolder("c")).exportCsv(out, Catalog(emptyList()), listOf("Name", "Status", "Type"), text)
        val csv = String(out.toByteArray(), Charsets.UTF_8)
        assertTrue("starts with a BOM so Excel reads UTF-8", csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").trim().split("\r\n")
        assertEquals("Name,Status,Type", lines[0])
        assertEquals(2, lines.size)  // header + the one active item; the deleted one is left out
        assertTrue(lines[1].startsWith("\"Stinky in Action, \"\"special\"\"\",Collection,Mug,2022,Alphabet,Winter,"))
        assertTrue(lines[1].contains(",yes,yes,yes,yes,Mini A; Mini B,150,900,400,800,"))  // box, sticker, hang tag, unopened, contents
    }
}
