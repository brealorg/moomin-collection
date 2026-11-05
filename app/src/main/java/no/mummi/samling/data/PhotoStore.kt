package no.mummi.samling.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Motif = side 1, MotifBack = side 2, Bottom = underside. */
enum class PhotoKind { Motif, MotifBack, Bottom }

/**
 * Stores the user's own photos in the app's private files dir. Only the bare file name is kept
 * in the database, so the folder can move (backup, restore, sync) without breaking references.
 * Images are downscaled and EXIF-rotated on import, which also keeps them small enough to send
 * to a recognition model later.
 */
class PhotoStore(private val context: Context) {
    private val dir = File(context.filesDir, "photos").apply { mkdirs() }

    /** The folder the photo files live in (used by backup). */
    val directory: File get() = dir

    fun file(name: String): File = File(dir, name)

    fun delete(name: String?) {
        if (name != null) file(name).delete()
    }

    /**
     * Deletes photo files nothing refers to, e.g. taken in a form the app was killed during.
     * Only call at process start, when no capture or edit is in flight.
     */
    fun sweep(keep: Set<String>) {
        // Safety margin: never touch files from the last 10 minutes.
        val cutoff = System.currentTimeMillis() - 10 * 60_000L
        dir.listFiles()?.filter { it.isFile && it.name !in keep && it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    /** Copies, rotates and downscales [uri] into the store. Returns the new file name. */
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        fun open() = checkNotNull(resolver.openInputStream(uri)) { "Cannot open $uri" }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2

        val decoded = open().use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Cannot decode $uri")
        val orientation = open().use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val longest = max(decoded.width, decoded.height)
        if (longest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / longest
            matrix.postScale(scale, scale)
        }
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

        val name = "${UUID.randomUUID()}.jpg"
        file(name).outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (result !== decoded) decoded.recycle()
        result.recycle()
        name
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}
