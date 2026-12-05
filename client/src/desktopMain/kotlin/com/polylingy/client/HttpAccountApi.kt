package com.polylingy.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Sign-in and sessions of the server over HTTP (the same library as [HttpSyncServer]). */
class HttpAccountApi(private val baseUrl: String) : AccountApi, AutoCloseable {
    private val http = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
    }

    override fun close() = http.close()

    private fun call(method: String, path: String, body: JsonElement? = null, token: String? = null): JsonElement? {
        val (status, text) = try {
            runBlocking {
                val response = http.request("$baseUrl/api/v1$path") {
                    this.method = HttpMethod.parse(method)
                    if (token != null) header("Authorization", "Bearer $token")
                    if (body != null) {
                        contentType(ContentType.Application.Json)
                        setBody(body.toString())
                    }
                }
                response.status.value to response.bodyAsText()
            }
        } catch (e: Exception) {
            throw AccountException(unreachable = true, "Can't reach the server: ${e.message ?: e::class.simpleName}")
        }
        if (status >= 400) throw if (status == 401 || status == 404) SyncHttpException(status, "HTTP $status: $text") else AccountException(unreachable = status >= 500, "HTTP $status: $text")
        return text.takeIf { it.isNotBlank() }?.let(Json::parseToJsonElement)
    }

    override fun signInDev(email: String, deviceId: Uuid, deviceName: String): AccountSession {
        val answer = call("POST", "/auth/dev", buildJsonObject {
            put("email", email)
            put("deviceId", deviceId.toString())
            put("deviceName", deviceName)
        })!!.jsonObject
        return AccountSession(answer.getValue("userId").jsonPrimitive.content, answer.getValue("sessionToken").jsonPrimitive.content, email.lowercase())
    }

    override fun signInWithGoogle(idToken: String, deviceId: Uuid, deviceName: String): AccountSession {
        val answer = try {
            call("POST", "/auth/google", buildJsonObject {
                put("idToken", idToken)
                put("deviceId", deviceId.toString())
                put("deviceName", deviceName)
            })!!.jsonObject
        } catch (e: SyncHttpException) {
            throw AccountException(
                unreachable = false,
                if (e.status == 404) "This server doesn't accept Google sign-in yet." else "The server didn't accept the sign-in from Google.",
            )
        }
        return AccountSession(answer.getValue("userId").jsonPrimitive.content, answer.getValue("sessionToken").jsonPrimitive.content, idTokenEmail(idToken))
    }

    override fun devices(token: String): List<DeviceSession> = call("GET", "/sessions", token = token)!!.jsonArray.map {
        val e = it.jsonObject
        DeviceSession(
            e.getValue("id").jsonPrimitive.content, e.getValue("deviceName").jsonPrimitive.content,
            Instant.parse(e.getValue("lastUsedAt").jsonPrimitive.content), e.getValue("current").jsonPrimitive.content.toBoolean(),
        )
    }

    override fun revoke(token: String, sessionId: String) { call("DELETE", "/sessions/$sessionId", token = token) }

    override fun signOutEverywhere(token: String) { call("DELETE", "/sessions", token = token) }
}
