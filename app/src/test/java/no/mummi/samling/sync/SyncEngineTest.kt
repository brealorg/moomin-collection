package no.mummi.samling.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.runBlocking
import no.mummi.samling.data.BackupStore
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.PricePoint
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The shared copy, with the same rule the real one has: a write older than what is stored is refused. */
private class FakeCloud {
    val items = LinkedHashMap<String, CollectionItem>()
    val points = LinkedHashMap<String, PricePoint>()
    val photos = HashMap<String, ByteArray>()
    var refusedWrites = 0
    var pointPushes = 0
    private val listeners = mutableListOf<(RemoteEvent) -> Unit>()

    fun remote() = object : SyncRemote {
        override fun events(): Flow<RemoteEvent> = callbackFlow {
            val l: (RemoteEvent) -> Unit = { trySend(it) }
            items.values.toList().forEach { l(RemoteEvent.ItemChanged(it)) }
            points.values.toList().forEach { l(RemoteEvent.PointAdded(it)) }
            listeners += l
            awaitClose { listeners -= l }
        }
        override fun push(item: CollectionItem) {
            val old = items[item.id]
            if (old != null && item.updatedAt < old.updatedAt) {
                refusedWrites++
                // The real SDK drops the refused local write and re-delivers the server's newer version.
                listeners.toList().forEach { it(RemoteEvent.ItemChanged(old)) }
                return
            }
            if (old == item) return                      // identical: no change event
            items[item.id] = item
            listeners.toList().forEach { it(RemoteEvent.ItemChanged(item)) }
        }
        override fun push(point: PricePoint) {
            pointPushes++
            if (points.putIfAbsent(point.id, point) == null) listeners.toList().forEach { it(RemoteEvent.PointAdded(point)) }
        }
        override fun uploadPhoto(name: String, bytes: ByteArray) { photos.putIfAbsent(name, bytes) }
        override suspend fun downloadPhoto(name: String): ByteArray? = photos[name]
    }
}

private class MapStore : BackupStore {
    val items = LinkedHashMap<String, CollectionItem>()
    val points = LinkedHashMap<String, PricePoint>()
    override suspend fun items() = items.values.toList()
    override suspend fun points() = points.values.toList()
    override suspend fun item(id: String) = items[id]
    override suspend fun save(item: CollectionItem) { items[item.id] = item }
    override suspend fun save(point: PricePoint) { points[point.id] = point }
}

private class MemorySynced : SyncedIds {
    private val names = HashSet<String>()
    override fun contains(name: String) = name in names
    override fun add(name: String) { names += name }
}

class SyncEngineTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scopes = mutableListOf<CoroutineScope>()
    @After fun stop() = scopes.forEach { it.cancel() }

    private inner class Phone(cloud: FakeCloud, name: String) {
        val store = MapStore()
        val dir: File = tmp.newFolder(name)
        val engine = SyncEngine(store, dir, cloud.remote(), CoroutineScope(Dispatchers.Unconfined + Job()).also { scopes += it }, MemorySynced())
        /** A local edit: written to the store, then announced the way the repository does. */
        fun edit(item: CollectionItem) { runBlocking { store.save(item) }; engine.itemChanged(item.id) }
    }

    private fun item(id: String, name: String, at: Long, photo: String? = null, deleted: Long? = null) =
        CollectionItem(id = id, name = name, createdAt = 1, updatedAt = at, motifPhotoPath = photo, deletedAt = deleted)

    @Test fun anItemAddedOnOnePhoneAppearsOnTheOtherWithItsPhoto() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        a.engine.start(); b.engine.start()
        File(a.dir, "p1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        a.edit(item("i1", "Stinky", 10, photo = "p1.jpg"))
        assertEquals("Stinky", b.store.items["i1"]?.name)
        assertArrayEquals(byteArrayOf(1, 2, 3), File(b.dir, "p1.jpg").readBytes())
    }

    @Test fun theNewestEditWinsOnBothPhones() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        a.engine.start(); b.engine.start()
        a.edit(item("i1", "First", 10)); b.edit(item("i1", "Second, later", 20))
        assertEquals("Second, later", a.store.items["i1"]!!.name); assertEquals("Second, later", b.store.items["i1"]!!.name)
    }

    @Test fun anOldOfflineEditCannotOverwriteANewerOne() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        a.engine.start(); b.engine.start()
        b.edit(item("i1", "Newer from B", 50))
        a.edit(item("i1", "Older from A (was offline)", 20))   // arrives late with an old timestamp
        assertEquals("Newer from B", cloud.items["i1"]!!.name)
        assertEquals(1, cloud.refusedWrites)
        assertEquals("Newer from B", a.store.items["i1"]!!.name)  // A is brought up to date from the remote
    }

    @Test fun deletesTravelAsSoftDeletes() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        a.engine.start(); b.engine.start()
        a.edit(item("i1", "Gone soon", 10)); a.edit(item("i1", "Gone soon", 20, deleted = 20))
        assertEquals(20L, b.store.items["i1"]!!.deletedAt)
    }

    @Test fun joiningMergesBothListsAndNeitherSideLosesAnything() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        runBlocking {
            a.store.save(item("only-a", "Only on A", 10)); a.store.save(item("both", "Old name", 10))
            b.store.save(item("only-b", "Only on B", 11)); b.store.save(item("both", "New name on B", 30))
        }
        a.engine.start(); b.engine.start()   // both join the same, empty shared copy
        for (p in listOf(a, b)) {
            assertEquals(setOf("only-a", "only-b", "both"), p.store.items.keys)
            assertEquals("New name on B", p.store.items["both"]!!.name)
        }
    }

    @Test fun priceEstimatesAreShared() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        a.engine.start(); b.engine.start()
        val p = PricePoint("pp1", "i1", 5, 100, 200, "Sold", "High", null, "[]")
        a.engine.pointAdded(p)
        assertEquals(p, b.store.points["pp1"])
    }

    @Test fun aPhotoIsUploadedOnlyOnce() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a")
        a.engine.start()
        File(a.dir, "p1.jpg").writeBytes(byteArrayOf(9))
        a.edit(item("i1", "x", 10, photo = "p1.jpg")); a.edit(item("i1", "x edited", 11, photo = "p1.jpg"))
        assertEquals(1, cloud.photos.size)
    }

    @Test fun anItemWithAMissingRemotePhotoStillArrives() {
        val cloud = FakeCloud(); val a = Phone(cloud, "a"); val b = Phone(cloud, "b")
        cloud.items["i1"] = item("i1", "Photo not uploaded yet", 10, photo = "missing.jpg")
        b.engine.start()
        assertNotNull(b.store.items["i1"]); assertNull(File(b.dir, "missing.jpg").takeIf { it.exists() })
        assertTrue(a.store.items.isEmpty())
    }

    @Test fun priceEstimatesAreSentOnceNotAtEveryStart() {
        val cloud = FakeCloud()
        val store = MapStore(); val dir = tmp.newFolder("c"); val sent = MemorySynced()
        runBlocking { store.save(PricePoint("mine", "i1", 5, 100, 200, "Sold", "High", null, "[]")) }
        cloud.points["theirs"] = PricePoint("theirs", "i1", 6, 110, 210, "Sold", "High", null, "[]")
        fun startOnce() = SyncEngine(store, dir, cloud.remote(), CoroutineScope(Dispatchers.Unconfined + Job()).also { scopes += it }, MemorySynced(), syncedPoints = sent).start()
        startOnce()
        assertEquals(1, cloud.pointPushes)          // only our own estimate; the one that came from the cloud is not sent back
        startOnce(); startOnce()                    // the app starting again later
        assertEquals(1, cloud.pointPushes)
        assertEquals(setOf("mine", "theirs"), cloud.points.keys)
    }
}
