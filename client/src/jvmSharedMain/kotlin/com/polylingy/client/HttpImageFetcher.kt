package com.polylingy.client

import java.net.HttpURLConnection
import java.net.URI

/** Downloads over HTTPS with a timeout and a size limit (follows redirects within https). */
class HttpImageFetcher(private val maxBytes: Int = 10 * 1024 * 1024) : ImageFetcher {
    override fun fetch(url: String): ByteArray {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            val status = connection.responseCode
            check(status == 200) { "HTTP $status" }
            val out = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    check(out.size() + n <= maxBytes) { "larger than ${maxBytes / 1024 / 1024} MB" }
                    out.write(buffer, 0, n)
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }
}
