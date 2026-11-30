package no.mummi.samling.sync

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import no.mummi.samling.data.BackupStore
import no.mummi.samling.data.CollectionRepository
import no.mummi.samling.data.NoSyncHooksHolder
import java.io.File

sealed interface SharingState {
    /** This build has no Firebase configuration, so sharing cannot be offered. */
    data object NotAvailable : SharingState
    data object Off : SharingState
    data class Connecting(val code: String) : SharingState
    data class Active(val code: String) : SharingState
    data class Failed(val code: String?, val message: String) : SharingState
}

/**
 * Turns sharing on and off. The shared collection is identified by its invite code; there are no
 * accounts: each phone signs in anonymously and gets access by knowing the code.
 */
class SharingManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repo: CollectionRepository,
    private val store: BackupStore,
    private val photoDir: File,
) {
    private val prefs = context.getSharedPreferences("sharing", Context.MODE_PRIVATE)
    private val config = FirebaseConfig.load(context)

    private val _state = MutableStateFlow<SharingState>(if (config == null) SharingState.NotAvailable else SharingState.Off)
    val state: StateFlow<SharingState> = _state

    /** When something last arrived from the shared collection (epoch ms), or 0. */
    private val _lastActivity = MutableStateFlow(0L)
    val lastActivity: StateFlow<Long> = _lastActivity

    private var engine: SyncEngine? = null
    private var engineScope: CoroutineScope? = null

    /** Reconnects at app start if this phone was sharing. */
    fun start() {
        prefs.getString(KEY_HOUSEHOLD, null)?.takeIf { config != null }?.let { connect(it) }
    }

    /** Starts a new shared collection with everything on this phone. Returns the invite code. */
    fun create(): String? {
        if (config == null) return null
        val id = InviteCode.generate()
        connect(id)
        return id
    }

    /** Joins an existing shared collection; both lists are merged. False if the code is not valid. */
    fun join(input: String): Boolean {
        if (config == null) return false
        val id = InviteCode.parse(input) ?: return false
        connect(id)
        return true
    }

    fun leave() {
        // also a connect still under way (e.g. waiting for the network): it must not switch sharing back on later
        connectJob?.cancel(); connectJob = null
        engineScope?.cancel(); engineScope = null; engine = null
        repo.sync = NoSyncHooksHolder.none
        prefs.edit().remove(KEY_HOUSEHOLD).apply()
        _state.value = if (config == null) SharingState.NotAvailable else SharingState.Off
    }

    /**
     * Pull to refresh. True when everything is in step: nothing is shared, or the shared copy answered.
     * False when sharing is on but not connected, or the server cannot be reached.
     */
    suspend fun refresh(): Boolean = when (state.value) {
        is SharingState.Active -> engine?.refresh() ?: false
        is SharingState.Connecting, is SharingState.Failed -> false
        else -> true
    }

    /** Sends everything again, e.g. after a backup was restored. */
    fun resync() { engine?.resyncAll() }

    /** The connect in progress; only one at a time, and [leave] cancels it. */
    private var connectJob: kotlinx.coroutines.Job? = null

    private fun connect(id: String) {
        val cfg = config ?: return
        connectJob?.cancel()
        engineScope?.cancel(); engineScope = null; engine = null
        _state.value = SharingState.Connecting(id)
        connectJob = scope.launch {
            try {
                val app = firebaseApp(cfg)
                val db = FirebaseFirestore.getInstance(app)
                val auth = FirebaseAuth.getInstance(app)
                cfg.emulatorHost?.let { host ->
                    runCatching { db.useEmulator(host, 8080) }
                    runCatching { auth.useEmulator(host, 9099) }
                }
                if (auth.currentUser == null) auth.signInAnonymously().await()

                ensureActive() // cancelled while signing in: do not start
                // an unexpected error in a sync job is logged instead of crashing the app (and again at every start)
                val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, t -> Log.w(TAG, "Sync job failed", t) }
                val s = CoroutineScope(SupervisorJob() + Dispatchers.Default + handler)
                engineScope = s
                val e = SyncEngine(
                    store, photoDir, FirestoreRemote(db, id), s, PrefsSyncedIds("synced_photos_$id"),
                    syncedPoints = PrefsSyncedIds("synced_points_$id"),
                    onRemoteActivity = { _lastActivity.value = System.currentTimeMillis() },
                    onStopped = { t ->
                        Log.w(TAG, "Sharing stopped", t)
                        if (engineScope === s) _state.value = SharingState.Failed(id, t.message ?: "unknown error")
                    },
                )
                engine = e
                repo.sync = e
                prefs.edit().putString(KEY_HOUSEHOLD, id).apply()
                e.start()
                _state.value = SharingState.Active(id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not start sharing", e)
                _state.value = SharingState.Failed(id, e.message ?: "unknown error")
            }
        }
    }

    private fun firebaseApp(cfg: FirebaseConfig): FirebaseApp =
        FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME } ?: FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder().setProjectId(cfg.projectId).setApiKey(cfg.apiKey).setApplicationId(cfg.appId).build(),
            APP_NAME,
        )

    /** Photos or price estimates already in the shared copy, kept per shared collection so they are sent once. */
    private inner class PrefsSyncedIds(private val key: String) : SyncedIds {
        override fun contains(name: String) = prefs.getStringSet(key, emptySet())!!.contains(name)
        override fun add(name: String) = addAll(listOf(name))
        override fun addAll(names: Collection<String>) {
            if (names.isEmpty()) return
            synchronized(this) { prefs.edit().putStringSet(key, prefs.getStringSet(key, emptySet())!! + names).apply() }
        }
    }

    private companion object {
        const val TAG = "SharingManager"
        const val APP_NAME = "mummi"
        const val KEY_HOUSEHOLD = "household"
    }
}
