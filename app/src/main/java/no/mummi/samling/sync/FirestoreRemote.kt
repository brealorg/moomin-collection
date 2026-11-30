package no.mummi.samling.sync

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.PricePoint
import no.mummi.samling.data.itemFromJson
import no.mummi.samling.data.pointFromJson
import no.mummi.samling.data.toJson
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * The shared copy in Firestore: `households/{id}/items|pricePoints|photos`. Writes are not awaited:
 * with offline persistence the SDK queues them and sends them when the phone is online again.
 * The security rules (firestore.rules) refuse writes that are older than what is stored.
 */
class FirestoreRemote(private val db: FirebaseFirestore, private val householdId: String) : SyncRemote {
    private fun col(name: String) = db.collection("households").document(householdId).collection(name)

    override fun events(): Flow<RemoteEvent> = callbackFlow {
        val items = col("items").addSnapshotListener { snap, error ->
            // Firestore ends a listener after an error: end the flow too, so the app can say sharing stopped
            if (error != null) { Log.w(TAG, "items listener", error); close(error); return@addSnapshotListener }
            snap?.documentChanges?.filter { it.type != DocumentChange.Type.REMOVED }?.forEach { change ->
                runCatching { itemFromJson(JSONObject(change.document.data)) }
                    .onSuccess { trySend(RemoteEvent.ItemChanged(it, fromThisPhone = change.document.metadata.hasPendingWrites())) }
                    .onFailure { Log.w(TAG, "bad item document ${change.document.id}", it) }
            }
        }
        val points = col("pricePoints").addSnapshotListener { snap, error ->
            if (error != null) { Log.w(TAG, "points listener", error); close(error); return@addSnapshotListener }
            snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { change ->
                runCatching { pointFromJson(JSONObject(change.document.data)) }
                    .onSuccess { trySend(RemoteEvent.PointAdded(it, fromThisPhone = change.document.metadata.hasPendingWrites())) }
                    .onFailure { Log.w(TAG, "bad point document ${change.document.id}", it) }
            }
        }
        awaitClose { items.remove(); points.remove() }
        // Unlimited: joining delivers every document in one go, far more than the default 64; none may be dropped.
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

    /** One small read from the server (not the local cache): fails when the phone is offline. */
    override suspend fun reachable(): Boolean = runCatching {
        col("items").limit(1).get(com.google.firebase.firestore.Source.SERVER).await()
    }.onFailure { Log.w(TAG, "server not reachable", it) }.isSuccess

    override fun push(item: CollectionItem) {
        col("items").document(item.id).set(item.toJson().toMap())
            .addOnFailureListener { Log.w(TAG, "item write refused or failed: ${item.id}", it) }
    }

    override fun push(point: PricePoint) {
        col("pricePoints").document(point.id).set(point.toJson().toMap())
            .addOnFailureListener { Log.w(TAG, "point write refused or failed: ${point.id}", it) }
    }

    override fun uploadPhoto(name: String, bytes: ByteArray) {
        col("photos").document(name).set(mapOf("data" to Blob.fromBytes(fitInDocument(bytes)), "size" to bytes.size))
            .addOnFailureListener { Log.w(TAG, "photo write refused or failed: $name", it) }
    }

    override suspend fun downloadPhoto(name: String): ByteArray? = try {
        col("photos").document(name).get().await().getBlob("data")?.toBytes()
    } catch (e: Exception) {
        Log.w(TAG, "photo download failed: $name", e); null
    }

    /** A Firestore document is at most 1 MB; photos are normally ~250 KB, so this is only a safeguard. */
    private fun fitInDocument(bytes: ByteArray): ByteArray {
        if (bytes.size <= MAX_PHOTO_BYTES) return bytes
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        var quality = 75
        while (true) {
            val out = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (out.size <= MAX_PHOTO_BYTES || (quality <= 40 && bmp.width < 600)) return out
            if (quality > 40) quality -= 15 else bmp = Bitmap.createScaledBitmap(bmp, bmp.width * 3 / 4, bmp.height * 3 / 4, true)
        }
    }

    private companion object {
        const val TAG = "FirestoreRemote"
        const val MAX_PHOTO_BYTES = 850_000
    }
}

/** org.json -> Map for Firestore (nulls kept as explicit nulls). */
internal fun JSONObject.toMap(): Map<String, Any?> =
    keys().asSequence().associateWith { k -> opt(k).let { if (it == JSONObject.NULL) null else it } }
