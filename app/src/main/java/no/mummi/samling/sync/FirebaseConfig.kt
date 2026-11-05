package no.mummi.samling.sync

import android.content.Context
import org.json.JSONObject

/**
 * Where the shared collection lives. Read from a file in `assets/` that is not part of the repository:
 *  - `google-services.json` (downloaded from the Firebase console), or
 *  - `firebase-dev.json` for testing against the local Firebase emulator:
 *    {"projectId":"demo-mummi","apiKey":"demo","appId":"1:1:android:1","emulatorHost":"192.168.1.166"}
 * Without either file, sharing is simply not offered.
 */
data class FirebaseConfig(val projectId: String, val apiKey: String, val appId: String, val emulatorHost: String?) {
    companion object {
        fun load(context: Context): FirebaseConfig? = fromAsset(context, "firebase-dev.json")?.let(::parseDev)
            ?: fromAsset(context, "google-services.json")?.let(::parseGoogleServices)

        private fun fromAsset(context: Context, name: String): String? =
            runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()

        internal fun parseDev(text: String): FirebaseConfig? = runCatching {
            val o = JSONObject(text)
            FirebaseConfig(o.getString("projectId"), o.getString("apiKey"), o.getString("appId"), o.optString("emulatorHost").takeIf { it.isNotBlank() })
        }.getOrNull()

        internal fun parseGoogleServices(text: String): FirebaseConfig? = runCatching {
            val o = JSONObject(text)
            val client = o.getJSONArray("client").getJSONObject(0)
            FirebaseConfig(
                projectId = o.getJSONObject("project_info").getString("project_id"),
                apiKey = client.getJSONArray("api_key").getJSONObject(0).getString("current_key"),
                appId = client.getJSONObject("client_info").getString("mobilesdk_app_id"),
                emulatorHost = null,
            )
        }.getOrNull()
    }
}
