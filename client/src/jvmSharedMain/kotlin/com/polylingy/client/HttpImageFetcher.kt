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
            val body = connection.inputStream.use { it.readNBytes(maxBytes + 1) }
            check(body.size <= maxBytes) { "larger than ${maxBytes / 1024 / 1024} MB" }
            return body
        } finally {
            connection.disconnect()
        }
    }
}
