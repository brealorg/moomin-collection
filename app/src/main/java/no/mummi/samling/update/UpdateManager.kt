package no.mummi.samling.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.security.MessageDigest

sealed interface UpdateState {
    /** No token in this build, so updates cannot be checked. */
    data object NotConfigured : UpdateState
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val done: Long, val total: Long) : UpdateState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val reason: Reason, val detail: String? = null) : UpdateState

    enum class Reason { NoRelease, BadRelease, Unauthorized, Network, Checksum }
}

/** Where the manager remembers when it last checked (SharedPreferences in the app). */
interface UpdatePrefs {
    var lastCheck: Long
}

/**
 * Checks the private GitHub repository's latest release for a newer version, downloads the apk,
 * verifies its SHA-256 against the release's update.json, and hands it to the installer.
 */
class UpdateManager(
    private val config: UpdateConfig?,
    private val http: UpdateHttp,
    private val installedVersionCode: Int,
    private val cacheDir: File,
    private val scope: CoroutineScope,
    private val prefs: UpdatePrefs,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<UpdateState>(if (config == null) UpdateState.NotConfigured else UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private fun json(c: UpdateConfig) = mapOf(
        "Authorization" to "Bearer ${c.token}", "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28", "User-Agent" to "moomin-collection",
    )
    private fun binary(c: UpdateConfig) = json(c) + ("Accept" to "application/octet-stream")

    /** Checks at most once per [minIntervalMs]; used at app start so it does not hit GitHub every launch. */
    fun checkIfDue(minIntervalMs: Long = 12 * 60 * 60 * 1000L) {
        if (config != null && now() - prefs.lastCheck >= minIntervalMs) check()
    }

    fun check() {
        val c = config ?: return
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        scope.launch(io) { _state.value = doCheck(c) }
    }

    internal fun doCheck(c: UpdateConfig): UpdateState = try {
        val release = http.getText("${c.apiBase}/repos/${c.repo}/releases/latest", json(c))
        prefs.lastCheck = now()
        val manifestAsset = ReleaseParser.assets(release).firstOrNull { it.name == "update.json" }
        val manifest = manifestAsset?.let { UpdateManifest.parse(http.getText(it.url, binary(c))) }
        val info = manifest?.let { ReleaseParser.toInfo(release, it) }
        when {
            info == null -> UpdateState.Failed(UpdateState.Reason.BadRelease)
            isNewer(info.versionCode, installedVersionCode) -> UpdateState.Available(info)
            else -> UpdateState.UpToDate
        }
    } catch (e: HttpException) {
        when (e.code) {
            401, 403 -> UpdateState.Failed(UpdateState.Reason.Unauthorized, e.message)
            404 -> UpdateState.Failed(UpdateState.Reason.NoRelease, e.message)
            else -> UpdateState.Failed(UpdateState.Reason.Network, e.message)
        }
    } catch (e: IOException) {
        UpdateState.Failed(UpdateState.Reason.Network, e.message)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        // anything unexpected must not crash the app or leave the state on Checking for good
        UpdateState.Failed(UpdateState.Reason.Network, e.message)
    }

    fun download() {
        val c = config ?: return
        val info = (_state.value as? UpdateState.Available)?.info ?: return
        _state.value = UpdateState.Downloading(info, 0, info.sizeBytes)
        scope.launch(io) { _state.value = doDownload(c, info) }
    }

    internal fun doDownload(c: UpdateConfig, info: UpdateInfo): UpdateState {
        val dir = File(cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val dest = File(dir, info.apkName)
        return try {
            http.download(info.apkUrl, binary(c), dest) { done, total ->
                _state.value = UpdateState.Downloading(info, done, if (total > 0) total else info.sizeBytes)
            }
            if (sha256(dest) != info.sha256.lowercase()) {
                dest.delete()
                UpdateState.Failed(UpdateState.Reason.Checksum)
            } else UpdateState.Ready(info, dest)
        } catch (e: HttpException) {
            dest.delete()
            UpdateState.Failed(if (e.code == 401 || e.code == 403) UpdateState.Reason.Unauthorized else UpdateState.Reason.Network, e.message)
        } catch (e: IOException) {
            dest.delete(); UpdateState.Failed(UpdateState.Reason.Network, e.message)
        } catch (e: kotlinx.coroutines.CancellationException) {
            dest.delete(); throw e
        } catch (e: Exception) {
            dest.delete(); UpdateState.Failed(UpdateState.Reason.Network, e.message)
        }
    }

    /**
     * The downloaded file is gone (Android may clear the cache before it is installed): back to "update available",
     * so it can be downloaded again. Returns true when that happened.
     */
    fun downloadGone(): Boolean {
        val s = _state.value as? UpdateState.Ready ?: return false
        if (s.file.isFile) return false
        _state.value = UpdateState.Available(s.info)
        return true
    }

    /** Back to the "update available" step, e.g. after a failed install attempt. */
    fun reset() { _state.value = if (config == null) UpdateState.NotConfigured else UpdateState.Idle }

    companion object {
        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
