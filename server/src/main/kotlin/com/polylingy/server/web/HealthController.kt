package com.polylingy.server.web

import org.springframework.boot.info.BuildProperties
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class Health(val status: String, val version: String, val syncProtocol: Int)

@RestController
@RequestMapping("/api/v1")
class HealthController(private val db: JdbcClient, private val build: BuildProperties) {
    /** Ready when the database answers. */
    @GetMapping("/health")
    fun health(): Health {
        try {
            db.sql("SELECT 1").query(Int::class.java).single()
        } catch (e: org.springframework.dao.DataAccessException) {
            throw ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "unavailable", "The database does not answer")
        }
        return Health("ok", build.version ?: "unknown", com.polylingy.core.sync.SYNC_PROTOCOL_VERSION)
    }
}
