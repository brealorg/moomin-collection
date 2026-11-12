package no.mummi.samling.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/**
 * Backup round trip on a real device: the real Room database, real photo files and Android's own org.json
 * (the JVM unit tests use a different org.json). Fills one "phone", saves a backup, restores it on an empty
 * "new phone" and checks that every row, every field and every photo byte came back.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "backup-roundtrip")
    private val opened = mutableListOf<MummiDatabase>()
    private var phones = 0

    private class MemWords(val map: MutableMap<String, String> = mutableMapOf()) : SearchWordsStore {
        override fun all(): Map<String, String> = map
        override fun addMissing(entries: Map<String, String>) { entries.forEach { (k, v) -> map.putIfAbsent(k, v) } }
    }

    private inner class Phone {
        val db = Room.inMemoryDatabaseBuilder(context, MummiDatabase::class.java).build().also { opened += it }
        val photos = File(root, "photos-${phones++}").apply { mkdirs() }
        val words = MemWords()
        val backup = Backup(RoomBackupStore(db.collectionDao(), db.pricePointDao()), photos, words)
    }

    @Before fun clean() {
        root.deleteRecursively(); root.mkdirs()
    }

    @After fun close() {
        opened.forEach { it.close() }
        root.deleteRecursively()
    }

    private val now = 1_790_000_000_000L
    private val tricky = "Mumi «blå» – æøå ÆØÅ, \"sitat\", komma\nlinje 2 ☃ 😀 null"

    private fun item(i: Int) = CollectionItem(
        id = "item-$i", catalogId = if (i % 5 == 0) null else "m%03d".format(i % 180 + 1),
        name = if (i == 1) tricky else "Kopp $i", category = Category.entries[i % Category.entries.size],
        series = if (i % 2 == 0) "Serie $i" else null, year = if (i % 3 == 0) null else 1990 + i,
        season = if (i % 4 == 0) Season.Vinter else null, designer = if (i == 2) "Tove Slotte" else null,
        motifSource = if (i == 3) "A (1956); B (1957)" else null, status = if (i % 7 == 0) Status.Onske else Status.Samling,
        condition = Condition.entries[i % Condition.entries.size].takeIf { i % 6 != 0 }, originalBox = i % 2 == 1,
        purchasePriceNok = if (i % 2 == 0) 100 + i else null, ownValueNok = if (i % 3 == 0) 1_000_000 + i else null,
        note = if (i == 4) tricky else null,
        motifPhotoPath = "p${i}_side1.jpg", motifBackPhotoPath = if (i % 2 == 0) "p${i}_side2.jpg" else null,
        bottomPhotoPath = if (i % 3 == 0) "p${i}_bottom.jpg" else null,
        stampInfo = if (i % 3 == 0) """{"legible":true,"crownStamp":true,"yearStamp":1995,"ghostStamp":null,"label":"MadeInFinland","notes":"$i"}""" else null,
        addedBy = if (i % 2 == 0) "Gisle" else null, inCatalog = i == 8,
        createdAt = now - i * 1000L, updatedAt = now + i, deletedAt = if (i == 9) now + 50 else null,
    )

    private fun point(i: Int) = PricePoint(
        id = "pp-$i", itemId = "item-${i % 10 + 1}", checkedAt = now + i, lowNok = if (i == 0) null else 150 + i,
        highNok = 300 + i, basis = "listings", confidence = "medium", note = if (i == 1) tricky else null,
        sourcesJson = """[{"title":"Finn «x»","url":"https://www.finn.no/$i"}]""",
    )

    /** A filled phone and its backup file. Random photo bytes so any corruption shows; two are photo-sized. */
    private suspend fun filledPhoneWithBackup(): Triple<Phone, List<CollectionItem>, File> {
        val a = Phone()
        val items = (1..60).map(::item)
        items.forEach { a.db.collectionDao().upsert(it) }
        (0 until 25).map(::point).forEach { a.db.pricePointDao().insert(it) }
        a.words.map["item-1"] = "mumi «blå»"
        val rnd = Random(42)
        items.flatMap { listOfNotNull(it.motifPhotoPath, it.motifBackPhotoPath, it.bottomPhotoPath) }
            .forEachIndexed { i, name -> File(a.photos, name).writeBytes(rnd.nextBytes(if (i < 2) 1_500_000 else 2_000 + rnd.nextInt(8_000))) }
        val zip = File(root, "backup.zip")
        val exported = zip.outputStream().use { a.backup.exportZip(it) }
        assertEquals(items.count { it.deletedAt == null }, exported.items)
        return Triple(a, items, zip)
    }

    @Test fun backupRestoresEverythingOnAnEmptyPhone(): Unit = runBlocking {
        val (a, items, zip) = filledPhoneWithBackup()
        val points = (0 until 25).map(::point)

        val b = Phone()
        val restored = zip.inputStream().use { b.backup.importZip(it) }
        assertEquals(items.size, restored.added)
        assertEquals(0, restored.updated)

        assertEquals(items.sortedBy { it.id }, b.db.collectionDao().getAll().sortedBy { it.id })
        assertEquals(points.sortedBy { it.id }, b.db.pricePointDao().getAll().sortedBy { it.id })
        assertEquals(a.words.map, b.words.map)
        val photoNames = a.photos.list()!!.sorted()
        assertEquals(photoNames, b.photos.list()!!.sorted())
        photoNames.forEach { assertArrayEquals(it, File(a.photos, it).readBytes(), File(b.photos, it).readBytes()) }

        // Restoring the same file again changes nothing and makes no duplicates.
        val again = zip.inputStream().use { b.backup.importZip(it) }
        assertEquals(0, again.added); assertEquals(0, again.updated); assertEquals(items.size, again.unchanged)
        assertEquals(items.size, b.db.collectionDao().getAll().size)
        assertEquals(points.size, b.db.pricePointDao().getAll().size)
    }

    @Test fun restoreKeepsNewerEditsOnThePhone(): Unit = runBlocking {
        val a = Phone()
        val old = item(1)
        a.db.collectionDao().upsert(old)
        val zip = File(root, "backup.zip")
        zip.outputStream().use { a.backup.exportZip(it) }

        val b = Phone()
        val newer = old.copy(name = "Edited after the backup", updatedAt = old.updatedAt + 10)
        b.db.collectionDao().upsert(newer)
        val r = zip.inputStream().use { b.backup.importZip(it) }
        assertEquals(1, r.unchanged)
        assertEquals("Edited after the backup", b.db.collectionDao().getRaw(old.id)!!.name)
    }

    @Test fun restoreReplacesOlderRowsOnThePhone(): Unit = runBlocking {
        val a = Phone()
        val fresh = item(2)
        a.db.collectionDao().upsert(fresh)
        val zip = File(root, "backup.zip")
        zip.outputStream().use { a.backup.exportZip(it) }

        val b = Phone()
        b.db.collectionDao().upsert(fresh.copy(name = "Stale copy", updatedAt = fresh.updatedAt - 10))
        val r = zip.inputStream().use { b.backup.importZip(it) }
        assertEquals(1, r.updated)
        assertEquals(fresh, b.db.collectionDao().getRaw(fresh.id))
    }

    @Test fun interruptedRestoreLeavesNoHalfPhotoAndCanBeRunAgain(): Unit = runBlocking {
        val (a, _, zip) = filledPhoneWithBackup()
        val b = Phone()
        // The restore stops halfway through the file (app killed, file cut off): no photo may be half-written.
        val cut = zip.readBytes().let { it.copyOf(it.size / 2) }
        try { cut.inputStream().use { b.backup.importZip(it) }; fail("a cut-off backup should not restore cleanly") } catch (_: Exception) {}
        b.photos.listFiles()!!.forEach { f ->
            assertFalse("leftover temp file ${f.name}", f.name.endsWith(Backup.PARTIAL))
            assertArrayEquals(f.name, File(a.photos, f.name).readBytes(), f.readBytes())
        }
        assertTrue("the first half should have restored some photos", b.photos.list()!!.isNotEmpty())

        // Running the restore again with the whole file completes every photo.
        zip.inputStream().use { b.backup.importZip(it) }
        val names = a.photos.list()!!.sorted()
        assertEquals(names, b.photos.list()!!.sorted())
        names.forEach { assertArrayEquals(it, File(a.photos, it).readBytes(), File(b.photos, it).readBytes()) }
    }
}
