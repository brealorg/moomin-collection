package no.mummi.samling.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import no.mummi.samling.data.BackupStore
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.PricePoint
import java.io.File

/** A change that arrived from the shared collection. */
sealed interface RemoteEvent {
    /** [fromThisPhone]: the echo of a write made here, not yet confirmed by the server (not news from the other phone). */
    data class ItemChanged(val item: CollectionItem, val fromThisPhone: Boolean = false) : RemoteEvent
    data class PointAdded(val point: PricePoint, val fromThisPhone: Boolean = false) : RemoteEvent
}

/** The shared copy (Firestore in the app, an in-memory fake in tests). Never knows about Room. */
interface SyncRemote {
    /** Every document that exists, then live updates. Completes only when cancelled. */
    fun events(): Flow<RemoteEvent>
    /** Queues the write; must not wait for the network (offline writes are queued by the SDK). */
    fun push(item: CollectionItem)
    fun push(point: PricePoint)
    fun uploadPhoto(name: String, bytes: ByteArray)
    /** The photo's bytes, or null when it is not there (yet) or cannot be fetched. */
    suspend fun downloadPhoto(name: String): ByteArray?
    /** True when the shared copy answers right now (used by pull to refresh). */
    suspend fun reachable(): Boolean = true
}

/** Called by the repository after every local write so the change is sent to the shared copy. */
interface SyncHooks {
    fun itemChanged(id: String)
    fun pointAdded(point: PricePoint)
}

object NoSync : SyncHooks {
    override fun itemChanged(id: String) = Unit
    override fun pointAdded(point: PricePoint) = Unit
}

/** Remembers which photos (or price estimates) are already in the shared copy, so they are sent once. */
interface SyncedIds {
    fun contains(name: String): Boolean
    fun add(name: String)
    fun addAll(names: Collection<String>) = names.forEach(::add)
}

/** Kept only while the app runs: fine for tests, and the fallback when nothing is stored. */
class MemorySyncedIds : SyncedIds {
    private val ids = java.util.Collections.synchronizedSet(HashSet<String>())
    override fun contains(name: String) = name in ids
    override fun add(name: String) { ids.add(name) }
}

/**
 * Two-way sync between the local database (the source of truth, works offline) and a shared copy.
 *
 * - Local writes arrive through [SyncHooks] and are pushed (photos first, so others can fetch them).
 * - Remote changes are applied with last-write-wins on `updatedAt`; remote changes are written
 *   straight to the store, never through the repository, so they are not sent back (no echo).
 * - When the remote copy is older than ours (e.g. right after joining), ours is pushed instead.
 * - Deletes are soft deletes (`deletedAt`), so they travel like any other change.
 * The remote must refuse a write whose `updatedAt` is older than what it holds (Firestore rule), so
 * a phone that was offline cannot overwrite newer edits when it reconnects.
 */
class SyncEngine(
    private val store: BackupStore,
    private val photoDir: File,
    private val remote: SyncRemote,
    private val scope: CoroutineScope,
    private val synced: SyncedIds,
    /**
     * Price estimates already in the shared copy. They never change once written (the rules refuse an overwrite),
     * so sending them again at every start only produces refused writes.
     */
    private val syncedPoints: SyncedIds = MemorySyncedIds(),
    /** Called whenever something arrives from the shared copy (for the "last update" line). */
    private val onRemoteActivity: () -> Unit = {},
    /** The shared copy stopped answering (the listener ended with an error); sharing is not working any more. */
    private val onStopped: (Throwable) -> Unit = {},
) : SyncHooks {

    fun start() {
        scope.launch {
            try {
                remote.events().collect { event ->
                    // one bad change (a full disk, a broken photo) must not stop the rest or crash the app
                    try { apply(event) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                        android.util.Log.w("SyncEngine", "Could not apply a change", e)
                    }
                    val fromHere = (event as? RemoteEvent.ItemChanged)?.fromThisPhone ?: (event as RemoteEvent.PointAdded).fromThisPhone
                    if (!fromHere) onRemoteActivity()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onStopped(e)
            }
        }
        resyncAll()
    }

    /** Sends everything local again (used when joining and after restoring a backup); stale copies are refused remotely. */
    fun resyncAll() { scope.launch { pushEverything() } }

    /** Pull to refresh: sends everything local again and checks that the shared copy answers. */
    suspend fun refresh(): Boolean {
        pushEverything()
        return remote.reachable()
    }

    override fun itemChanged(id: String) {
        scope.launch { store.item(id)?.let { pushItem(it) } }
    }

    override fun pointAdded(point: PricePoint) {
        remote.push(point)
        syncedPoints.add(point.id)
    }

    private suspend fun pushEverything() {
        store.items().forEach { pushItem(it) }
        val unsent = store.points().filterNot { syncedPoints.contains(it.id) }
        unsent.forEach { remote.push(it) }
        syncedPoints.addAll(unsent.map { it.id })
    }

    private fun pushItem(item: CollectionItem) {
        listOfNotNull(item.motifPhotoPath, item.motifBackPhotoPath, item.bottomPhotoPath).forEach { name ->
            if (!synced.contains(name)) {
                val file = File(photoDir, name)
                if (file.isFile) { remote.uploadPhoto(name, file.readBytes()); synced.add(name) }
            }
        }
        remote.push(item)
    }

    private suspend fun apply(event: RemoteEvent) {
        when (event) {
            // an empty point is removed locally at start; the listener must not bring it back every time
            is RemoteEvent.PointAdded -> {
                syncedPoints.add(event.point.id)
                if (event.point.lowNok != null || event.point.highNok != null) store.save(event.point)
            }
            is RemoteEvent.ItemChanged -> {
                val incoming = event.item
                val local = store.item(incoming.id)
                when {
                    local == null || incoming.updatedAt > local.updatedAt -> {
                        // Fetch photos before the item shows up, so the screen never draws a missing file.
                        fetchPhotos(incoming)
                        store.save(incoming)
                    }
                    local.updatedAt > incoming.updatedAt -> pushItem(local) // the shared copy is stale
                    else -> fetchPhotos(local)                                // same version: just make sure photos are here
                }
            }
        }
    }

    private suspend fun fetchPhotos(item: CollectionItem) {
        listOfNotNull(item.motifPhotoPath, item.motifBackPhotoPath, item.bottomPhotoPath).forEach { name ->
            val file = File(photoDir, name)
            if (!file.exists()) {
                remote.downloadPhoto(name)?.let { bytes ->
                    // via a temp file: a download cut off halfway must not leave a broken photo that is never fetched again
                    val part = File(photoDir, "$name.part")
                    part.writeBytes(bytes)
                    if (part.renameTo(file)) synced.add(name) else part.delete()
                }
            } else synced.add(name)
        }
    }
}
