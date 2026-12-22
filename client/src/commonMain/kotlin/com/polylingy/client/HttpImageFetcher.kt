package com.polylingy.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import okio.Buffer

/** Downloads over HTTPS with a timeout and a size limit (follows redirects). */
class HttpImageFetcher(private val maxBytes: Int = 10 * 1024 * 1024) : ImageFetcher {
    private val http by lazy {
        HttpClient {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 20_000
                requestTimeoutMillis = 120_000
            }
        }
    }

    override fun fetch(url: String): ByteArray = runBlockingIo {
        http.prepareGet(url).execute { response ->
            val status = response.status.value
            check(status == 200) { "HTTP $status" }
            val channel = response.bodyAsChannel()
            val out = Buffer()
            val chunk = ByteArray(8192)
            while (true) {
                val n = channel.readAvailable(chunk)
                if (n < 0) break
                check(out.size + n <= maxBytes) { "larger than ${maxBytes / 1024 / 1024} MB" }
                out.write(chunk, 0, n)
            }
            out.readByteArray()
        }
    }
}
