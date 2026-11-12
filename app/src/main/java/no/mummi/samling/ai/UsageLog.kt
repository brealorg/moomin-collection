package no.mummi.samling.ai

import com.anthropic.models.messages.Message

/**
 * Logs token usage per Claude call (logcat tag "ClaudeUsage") so prompt caching can be checked:
 * cacheRead > 0 means the cached prefix was reused, cacheWrite > 0 means a new cache entry was written.
 */
internal object UsageLog {
    fun log(call: String, response: Message) {
        val u = response.usage()
        android.util.Log.i(
            "ClaudeUsage",
            "$call model=${response.model().asString()} input=${u.inputTokens()} " +
                "cacheWrite=${u.cacheCreationInputTokens().orElse(0L)} cacheRead=${u.cacheReadInputTokens().orElse(0L)} " +
                "output=${u.outputTokens()} stop=${response.stopReason().orElse(null)}",
        )
    }
}
