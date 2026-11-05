package no.mummi.samling.update

import org.json.JSONObject

/** A newer version published as a GitHub release. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val apkName: String,
    /** The API URL of the apk asset (downloaded with Accept: application/octet-stream). */
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String,
)

/** What a release's update.json says. */
data class UpdateManifest(val versionCode: Int, val versionName: String, val apk: String, val sha256: String) {
    companion object {
        fun parse(text: String): UpdateManifest? = runCatching {
            val o = JSONObject(text)
            UpdateManifest(o.getInt("versionCode"), o.getString("versionName"), o.getString("apk"), o.getString("sha256").lowercase())
        }.getOrNull()
    }
}

/** Parses GET /repos/{repo}/releases/latest. Returns null when the release has no update.json or no apk. */
object ReleaseParser {
    data class Asset(val name: String, val url: String, val size: Long)

    fun assets(releaseJson: String): List<Asset> = runCatching {
        val a = JSONObject(releaseJson).getJSONArray("assets")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Asset(it.getString("name"), it.getString("url"), it.optLong("size")) }
    }.getOrDefault(emptyList())

    fun notes(releaseJson: String): String = runCatching { JSONObject(releaseJson).optString("body") }.getOrDefault("")

    fun toInfo(releaseJson: String, manifest: UpdateManifest): UpdateInfo? {
        val apk = assets(releaseJson).firstOrNull { it.name == manifest.apk } ?: return null
        return UpdateInfo(manifest.versionCode, manifest.versionName, notes(releaseJson).trim(), apk.name, apk.url, apk.size, manifest.sha256)
    }
}

/** Newer only when the version code is higher; equal or lower is never offered (no downgrades). */
fun isNewer(candidate: Int, installed: Int) = candidate > installed
