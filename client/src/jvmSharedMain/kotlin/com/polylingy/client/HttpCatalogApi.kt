package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.sync.PublishedCourse
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.uuid.Uuid

/** The public catalog over HTTP; no token, the catalog is open (D18). */
class HttpCatalogApi(private val baseUrl: String) : CatalogApi, AutoCloseable {
    private val http = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 300_000
        }
    }

    override fun close() = http.close()

    private fun <T> get(path: String, onProgress: ((Float) -> Unit)? = null, read: suspend (io.ktor.client.statement.HttpResponse) -> T): Pair<Int, T> = try {
        runBlocking {
            val response = http.get("$baseUrl/api/v1/catalog/courses$path") {
                if (onProgress != null) onDownload { sent, total -> if (total != null && total > 0) onProgress(sent.toFloat() / total) }
            }
            response.status.value to read(response)
        }
    } catch (e: Exception) {
        throw AccountException(unreachable = true, "Can't reach the server: ${e.message ?: e::class.simpleName}")
    }

    override fun list(): List<CatalogEntry> {
        val all = mutableListOf<CatalogEntry>()
        var after: String? = null
        do {
            val (status, text) = get("?limit=200" + (after?.let { "&after=$it" } ?: "")) { it.bodyAsText() }
            if (status >= 400) throw AccountException(unreachable = status >= 500, "HTTP $status")
            val page = Json.parseToJsonElement(text).jsonObject
            page.getValue("courses").jsonArray.mapTo(all) {
                val e = it.jsonObject
                CatalogEntry(
                    Uuid.parse(e.getValue("id").jsonPrimitive.content), e.getValue("name").jsonPrimitive.content,
                    e.getValue("version").jsonPrimitive.content.toInt(), AppVersion.parse(e.getValue("minAppVersion").jsonPrimitive.content),
                    e["cover"]?.takeIf { c -> c !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.content,
                )
            }
            after = page["next"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.content
        } while (after != null)
        return all
    }

    override fun covers(ids: List<Uuid>): Map<Uuid, CoverImage> {
        if (ids.isEmpty()) return emptyMap()
        val (status, text) = try {
            runBlocking {
                val response = http.get("$baseUrl/api/v1/catalog/covers?ids=${ids.joinToString(",")}")
                response.status.value to response.bodyAsText()
            }
        } catch (e: Exception) {
            throw AccountException(unreachable = true, "Can't reach the server: ${e.message ?: e::class.simpleName}")
        }
        if (status >= 400) throw AccountException(unreachable = status >= 500, "HTTP $status")
        return Json.parseToJsonElement(text).jsonObject.entries.associate { (id, v) ->
            val c = v.jsonObject
            Uuid.parse(id) to CoverImage(c.getValue("cover").jsonPrimitive.content, java.util.Base64.getDecoder().decode(c.getValue("data").jsonPrimitive.content))
        }
    }

    override fun course(id: Uuid): PublishedCourse? {
        val (status, text) = get("/$id") { it.bodyAsText() }
        if (status == 404) return null
        if (status >= 400) throw AccountException(unreachable = status >= 500, "HTTP $status")
        val e = Json.parseToJsonElement(text).jsonObject
        return PublishedCourse(
            id, e.getValue("version").jsonPrimitive.content.toInt(), e.getValue("hash").jsonPrimitive.content,
            AppVersion.parse(e.getValue("minAppVersion").jsonPrimitive.content), e.getValue("json").jsonPrimitive.content,
        )
    }

    override fun files(id: Uuid, progress: (Float) -> Unit): Map<String, ByteArray> {
        // The archive goes to a temporary file as it comes and its files are read from there one by one: a course may be 400 MB.
        val (status, file) = get("/$id/download", progress) { if (it.status.value < 400) CourseFilesOnDisk.download(it) else null }
        if (status == 404) return emptyMap()
        if (status >= 400) throw AccountException(unreachable = status >= 500, "HTTP $status while downloading the course")
        return try {
            CourseFilesOnDisk.open(file!!)
        } catch (e: java.io.IOException) {
            throw AccountException(unreachable = false, "The course file from the server is not a readable zip: ${e.message}")
        }
    }
}
