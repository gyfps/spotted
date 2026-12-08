package app.spotted.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Http {
    class HttpError(val code: Int, message: String) : IOException(message)

    private const val UA = "Spotted/1.0 (Android; +https://github.com/gyfps/spotted)"

    suspend fun request(url: String, method: String = "GET", body: String? = null, timeoutMs: Int = 15_000): String =
        withContext(Dispatchers.IO) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = timeoutMs
                c.readTimeout = timeoutMs
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("User-Agent", UA)
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) throw HttpError(code, "HTTP $code: ${text.take(200)}")
                text
            } finally {
                c.disconnect()
            }
        }

    suspend fun <T> retrying(times: Int = 3, block: suspend () -> T): T {
        var last: Exception? = null
        repeat(times) { i ->
            try {
                return block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                if (e is HttpError && e.code in 400..499 && e.code != 429) throw e
                delay(700L * (i + 1))
            }
        }
        throw last ?: IOException("request failed")
    }
}
