package no.mummi.samling.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What Settings shows about the automatic backup. */
data class AutoBackupState(val folderName: String?, val lastOkAt: Long, val failed: Boolean)

/**
 * A backup written by itself, about once a week, to a folder the user picked once (for example a folder
 * that Drive or a NAS syncs). A folder outside the app survives the app being uninstalled, which the
 * phone's own storage does not. The newest [KEEP] files stay, older ones are removed.
 */
class AutoBackup(private val context: Context, private val backup: Backup) {
    private val prefs = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AutoBackupState> = _state

    private fun folder(): Uri? = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse)

    private fun read() = AutoBackupState(
        folderName = folder()?.let(::displayName),
        lastOkAt = prefs.getLong(KEY_LAST_OK, 0),
        failed = prefs.getBoolean(KEY_FAILED, false),
    )

    private fun displayName(tree: Uri): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: tree.lastPathSegment

    /** Remembers the chosen folder (with permission that lasts across restarts) and makes the first backup. */
    suspend fun setFolder(tree: Uri) {
        folder()?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, FLAGS) } }
        runCatching { resolver.takePersistableUriPermission(tree, FLAGS) }
        prefs.edit().putString(KEY_FOLDER, tree.toString()).putBoolean(KEY_FAILED, false).apply()
        _state.value = read()
        runNow()
    }

    fun turnOff() {
        folder()?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, FLAGS) } }
        prefs.edit().remove(KEY_FOLDER).remove(KEY_LAST_OK).remove(KEY_FAILED).apply()
        _state.value = read()
    }

    /** Called at start: backs up when a folder is set and the last good backup is a week old. */
    suspend fun runIfDue(now: Long = System.currentTimeMillis()) {
        if (folder() == null) return
        if (now - prefs.getLong(KEY_LAST_OK, 0) >= WEEK_MS) runNow(now)
    }

    /** True when a backup file was written. Failure is remembered so Settings can say so. */
    suspend fun runNow(now: Long = System.currentTimeMillis()): Boolean {
        val tree = folder() ?: return false
        val ok = runCatching {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val name = "mummisamling-" + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date(now)) + ".zip"
            val file = DocumentsContract.createDocument(resolver, parent, "application/zip", name) ?: error("no file")
            try {
                resolver.openOutputStream(file)?.use { backup.exportZip(it) } ?: error("cannot write")
            } catch (e: Throwable) {
                // a half-written zip must not stay: it would count as one of the backups kept and push a good one out
                runCatching { DocumentsContract.deleteDocument(resolver, file) }
                throw e
            }
            prune(tree, parent)
        }.isSuccess
        prefs.edit().putBoolean(KEY_FAILED, !ok).apply { if (ok) putLong(KEY_LAST_OK, now) }.apply()
        _state.value = read()
        return ok
    }

    private fun prune(tree: Uri, parent: Uri) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val ours = mutableListOf<Pair<String, String>>()   // display name, document id
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)
                if (name.startsWith("mummisamling-") && name.endsWith(".zip")) ours += name to c.getString(0)
            }
        }
        // The date and time (to the second) are in the name, so sorting by name sorts by age.
        ours.sortedByDescending { it.first }.drop(KEEP).forEach { (_, id) ->
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
        }
    }

    private companion object {
        const val KEY_FOLDER = "folder"
        const val KEY_LAST_OK = "last_ok"
        const val KEY_FAILED = "failed"
        const val KEEP = 4
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
