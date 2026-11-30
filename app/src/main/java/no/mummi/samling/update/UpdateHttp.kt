package no.mummi.samling.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The two things the updater needs from the network; faked in tests. */
interface UpdateHttp {
    fun getText(url: String, headers: Map<String, String>): String
    /** Downloads to [dest], calling [onProgress] with (bytesSoFar, totalOrMinus1). */
    fun download(url: String, headers: Map<String, String>, dest: File, onProgress: (Long, Long) -> Unit)
}

class HttpException(val code: Int, message: String) : IOException(message)

/**
 * GitHub answers an asset download with a redirect to a signed file URL. That second request must
 * not carry our Authorization header (the file host rejects it), so redirects are followed by hand
 * and the header is only sent to the first host.
 */
/** HttpURLConnection is not Closeable; disconnect when done. */
private inline fun <R> HttpURLConnection.use(block: (HttpURLConnection) -> R): R = try { block(this) } finally { disconnect() }

class GitHubHttp : UpdateHttp {
    override fun getText(url: String, headers: Map<String, String>): String =
        open(url, headers).use { it.inputStream.bufferedReader().readText() }

    override fun download(url: String, headers: Map<String, String>, dest: File, onProgress: (Long, Long) -> Unit) {
        dest.parentFile?.mkdirs()
        open(url, headers).use { c ->
            val total = c.contentLengthLong
            var done = 0L
            c.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n; onProgress(done, total)
                    }
                }
            }
        }
    }

    private fun open(start: String, headers: Map<String, String>): HttpURLConnection {
        var url = start
        var sendHeaders = headers
        repeat(5) {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 30_000
                sendHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            when (val code = c.responseCode) {
                in 200..299 -> return c
                301, 302, 303, 307, 308 -> {
                    val location = c.getHeaderField("Location") ?: throw HttpException(code, "redirect without Location")
                    val next = URL(URL(url), location) // a relative Location is resolved against the current address
                    if (next.protocol != "https") throw HttpException(code, "redirect to a non-https address")
                    // the token only goes to the host it was meant for (GitHub's API); a moved repo on the same host keeps it
                    if (next.host != URL(url).host) sendHeaders = headers.filterKeys { !it.equals("Authorization", ignoreCase = true) }
                    url = next.toString()
                    c.disconnect()
                }
                else -> { val msg = c.errorStream?.bufferedReader()?.readText().orEmpty().take(200); c.disconnect(); throw HttpException(code, "HTTP $code $msg") }
            }
        }
        throw HttpException(310, "too many redirects")
    }
}
