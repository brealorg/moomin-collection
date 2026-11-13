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
    data class ItemChanged(val item: CollectionItem) : RemoteEvent
    data class PointAdded(val point: PricePoint) : RemoteEvent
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

/** Remembers which photos are already in the shared copy, so they are uploaded once. */
interface SyncedPhotos {
    fun contains(name: String): Boolean
    fun add(name: String)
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
    private val synced: SyncedPhotos,
    /** Called whenever something arrives from the shared copy (for the "last update" line). */
    private val onRemoteActivity: () -> Unit = {},
) : SyncHooks {

    fun start() {
        scope.launch { remote.events().collect { apply(it); onRemoteActivity() } }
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
    }

    private suspend fun pushEverything() {
        store.items().forEach { pushItem(it) }
        store.points().forEach { remote.push(it) }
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
            is RemoteEvent.PointAdded -> store.save(event.point)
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
                remote.downloadPhoto(name)?.let { bytes -> file.writeBytes(bytes); synced.add(name) }
            } else synced.add(name)
        }
    }
}
