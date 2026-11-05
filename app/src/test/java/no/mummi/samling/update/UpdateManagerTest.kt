package no.mummi.samling.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

private class FakeGitHub(var apk: ByteArray = "apk-bytes".toByteArray()) : UpdateHttp {
    var releaseJson: String? = null
    var manifestJson: String? = null
    var failWith: Exception? = null
    val requests = mutableListOf<Pair<String, Map<String, String>>>()
    override fun getText(url: String, headers: Map<String, String>): String {
        requests += url to headers
        failWith?.let { throw it }
        return when {
            url.endsWith("/releases/latest") -> releaseJson ?: throw HttpException(404, "HTTP 404")
            url.endsWith("/assets/2") -> manifestJson ?: throw HttpException(404, "HTTP 404")
            else -> throw HttpException(404, "HTTP 404 $url")
        }
    }
    override fun download(url: String, headers: Map<String, String>, dest: File, onProgress: (Long, Long) -> Unit) {
        requests += url to headers
        failWith?.let { throw it }
        dest.writeBytes(apk); onProgress(apk.size.toLong(), apk.size.toLong())
    }
}

class UpdateManagerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scopes = mutableListOf<CoroutineScope>()
    @After fun stop() = scopes.forEach { it.cancel() }

    private val cfg = UpdateConfig("https://api.example", "me/repo", "secret-token")
    private class MemPrefs(override var lastCheck: Long = 0) : UpdatePrefs

    private fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun release(versionCode: Int, name: String = "0.$versionCode-test", apkBytes: ByteArray = "apk-bytes".toByteArray()) = FakeGitHub(apkBytes).also {
        it.releaseJson = """{"tag_name":"v$name","body":"Notes for $name",
            "assets":[{"name":"moomin-collection-$name.apk","url":"https://api.example/assets/1","size":${apkBytes.size}},
                      {"name":"update.json","url":"https://api.example/assets/2","size":100}]}"""
        it.manifestJson = """{"versionCode":$versionCode,"versionName":"$name","apk":"moomin-collection-$name.apk","sha256":"${sha(apkBytes)}"}"""
    }

    private fun manager(http: FakeGitHub, installed: Int, prefs: MemPrefs = MemPrefs(), config: UpdateConfig? = cfg, now: () -> Long = { 1_000_000 }) =
        UpdateManager(config, http, installed, tmp.newFolder(), CoroutineScope(Dispatchers.Unconfined + Job()).also { scopes += it }, prefs, now, Dispatchers.Unconfined)

    @Test fun aHigherVersionCodeIsOffered() {
        val m = manager(release(5), installed = 3)
        val s = m.doCheck(cfg) as UpdateState.Available
        assertEquals("0.5-test", s.info.versionName); assertEquals("Notes for 0.5-test", s.info.notes)
    }

    @Test fun theSameOrAnOlderVersionIsNeverOffered() {
        assertEquals(UpdateState.UpToDate, manager(release(3), 3).doCheck(cfg))
        assertEquals(UpdateState.UpToDate, manager(release(2), 3).doCheck(cfg))
    }

    @Test fun theTokenIsSentToTheApiAndTheAssetRequestAsksForBinary() {
        val gh = release(5); manager(gh, 3).doCheck(cfg)
        assertEquals("Bearer secret-token", gh.requests.first().second["Authorization"])
        assertEquals("application/octet-stream", gh.requests.last().second["Accept"])
    }

    @Test fun downloadVerifiesTheChecksumAndReturnsTheFile() {
        val gh = release(5); val m = manager(gh, 3)
        val info = (m.doCheck(cfg) as UpdateState.Available).info
        val ready = m.doDownload(cfg, info) as UpdateState.Ready
        assertTrue(ready.file.exists()); assertEquals("apk-bytes", ready.file.readText())
    }

    @Test fun aFileThatDoesNotMatchTheChecksumIsRejectedAndDeleted() {
        val gh = release(5); val m = manager(gh, 3)
        val info = (m.doCheck(cfg) as UpdateState.Available).info
        gh.apk = "tampered".toByteArray()
        val s = m.doDownload(cfg, info) as UpdateState.Failed
        assertEquals(UpdateState.Reason.Checksum, s.reason)
        assertFalse(File(tmp.root, "updates").walkTopDown().any { it.isFile && it.name.endsWith(".apk") })
    }

    @Test fun failuresAreSortedIntoUsefulReasons() {
        val gh = release(5)
        gh.failWith = HttpException(401, "HTTP 401"); assertEquals(UpdateState.Reason.Unauthorized, (manager(gh, 3).doCheck(cfg) as UpdateState.Failed).reason)
        gh.failWith = HttpException(404, "HTTP 404"); assertEquals(UpdateState.Reason.NoRelease, (manager(gh, 3).doCheck(cfg) as UpdateState.Failed).reason)
        gh.failWith = IOException("offline"); assertEquals(UpdateState.Reason.Network, (manager(gh, 3).doCheck(cfg) as UpdateState.Failed).reason)
    }

    @Test fun aReleaseWithoutUpdateJsonIsReportedAsBad() {
        val gh = release(5); gh.releaseJson = """{"tag_name":"v","body":"","assets":[]}"""
        assertEquals(UpdateState.Reason.BadRelease, (manager(gh, 3).doCheck(cfg) as UpdateState.Failed).reason)
    }

    @Test fun startupCheckIsThrottled() {
        val gh = release(5); var t = 1_000_000L; val prefs = MemPrefs(lastCheck = 1_000_000L - 60_000)  // checked a minute ago
        val m = manager(gh, 3, prefs, now = { t })
        m.checkIfDue(); assertTrue("no request within the interval", gh.requests.isEmpty())
        t += 13 * 60 * 60 * 1000L
        m.checkIfDue(); assertFalse("checks again after 12 h", gh.requests.isEmpty())
    }

    @Test fun withoutAConfigNothingIsEverRequested() {
        val gh = release(5); val m = manager(gh, 3, config = null)
        m.check(); m.checkIfDue()
        assertEquals(UpdateState.NotConfigured, m.state.value); assertTrue(gh.requests.isEmpty())
        assertNull(UpdateManifest.parse("not json")); assertNotNull(UpdateManifest.parse("""{"versionCode":1,"versionName":"a","apk":"b","sha256":"C"}"""))
    }
}
