package no.mummi.samling.update

import android.content.Context
import org.json.JSONObject

/**
 * Where updates come from: the GitHub releases of a private repository. The read-only token is in
 * `assets/update-token.txt` (not in the repository). `assets/update-dev.json` ({"apiBase","repo","token"})
 * points the app at a local test server instead.
 */
data class UpdateConfig(val apiBase: String, val repo: String, val token: String) {
    companion object {
        const val DEFAULT_REPO = "brealorg/moomin-collection"

        fun load(context: Context): UpdateConfig? {
            fun asset(name: String) = runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()
            asset("update-dev.json")?.let { text ->
                runCatching {
                    val o = JSONObject(text)
                    UpdateConfig(o.getString("apiBase").trimEnd('/'), o.getString("repo"), o.getString("token"))
                }.getOrNull()?.let { return it }
            }
            val token = asset("update-token.txt")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return UpdateConfig("https://api.github.com", DEFAULT_REPO, token)
        }
    }
}
