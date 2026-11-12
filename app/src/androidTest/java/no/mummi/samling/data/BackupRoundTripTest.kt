package no.mummi.samling.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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

    private class MemWords(val map: MutableMap<String, String> = mutableMapOf()) : SearchWordsStore {
        override fun all(): Map<String, String> = map
        override fun addMissing(entries: Map<String, String>) { entries.forEach { (k, v) -> map.putIfAbsent(k, v) } }
    }

    private inner class Phone(name: String) {
        val db = Room.databaseBuilder(context, MummiDatabase::class.java, "roundtrip-$name.db").build().also { opened += it }
        val photos = File(root, "photos-$name").apply { mkdirs() }
        val words = MemWords()
        val backup = Backup(RoomBackupStore(db.collectionDao(), db.pricePointDao()), photos, words)
    }

    @Before fun clean() {
        root.deleteRecursively(); root.mkdirs()
        listOf("a", "b").forEach { context.deleteDatabase("roundtrip-$it.db") }
    }

    @After fun close() {
        opened.forEach { it.close() }
        listOf("a", "b").forEach { context.deleteDatabase("roundtrip-$it.db") }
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

    @Test fun backupRestoresEverythingOnAnEmptyPhone() = runBlocking {
        val a = Phone("a")
        val items = (1..60).map(::item)
        val points = (0 until 25).map(::point)
        items.forEach { a.db.collectionDao().upsert(it) }
        points.forEach { a.db.pricePointDao().insert(it) }
        a.words.map["item-1"] = "mumi «blå»"
        // Photos of realistic size (a few hundred kB each), random bytes so any corruption shows.
        val rnd = Random(42)
        items.flatMap { listOfNotNull(it.motifPhotoPath, it.motifBackPhotoPath, it.bottomPhotoPath) }
            .forEach { File(a.photos, it).writeBytes(rnd.nextBytes(200_000 + rnd.nextInt(300_000))) }

        val zip = File(root, "backup.zip")
        val exported = zip.outputStream().use { a.backup.exportZip(it) }
        assertEquals(items.count { it.deletedAt == null }, exported.items)

        val b = Phone("b")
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

    @Test fun restoreKeepsNewerEditsOnThePhone() = runBlocking {
        val a = Phone("a")
        val old = item(1)
        a.db.collectionDao().upsert(old)
        val zip = File(root, "backup.zip")
        zip.outputStream().use { a.backup.exportZip(it) }

        val b = Phone("b")
        val newer = old.copy(name = "Edited after the backup", updatedAt = old.updatedAt + 10)
        b.db.collectionDao().upsert(newer)
        val r = zip.inputStream().use { b.backup.importZip(it) }
        assertEquals(1, r.unchanged)
        assertEquals("Edited after the backup", b.db.collectionDao().getRaw(old.id)!!.name)
    }
}
