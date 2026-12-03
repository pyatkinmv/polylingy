package com.polylingy.server.journal

import com.polylingy.core.sync.MAX_CLOCK_SKEW
import com.polylingy.core.sync.SYNC_PROTOCOL_VERSION
import com.polylingy.server.web.ApiException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Every request of the sync API says which version of the protocol the client speaks and what time its clock shows
 * (`X-Polylingy-Protocol`, `X-Client-Time`); the server refuses a protocol it doesn't know and a clock more than five minutes off,
 * telling the time it has (D13, P2).
 */
@Component
class SyncHeadersInterceptor(private val clock: Clock) : HandlerInterceptor {
    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val protocol = request.getHeader("X-Polylingy-Protocol")?.toIntOrNull()
            ?: throw ApiException(HttpStatus.BAD_REQUEST, "bad-request", "X-Polylingy-Protocol is needed")
        if (protocol != SYNC_PROTOCOL_VERSION) {
            throw ApiException(HttpStatus.BAD_REQUEST, "protocol-unsupported", "The server speaks protocol $SYNC_PROTOCOL_VERSION", mapOf("supported" to listOf(SYNC_PROTOCOL_VERSION)))
        }
        val clientNow = request.getHeader("X-Client-Time")?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: throw ApiException(HttpStatus.BAD_REQUEST, "bad-request", "X-Client-Time is needed, as 2026-12-03T10:00:00Z")
        val now = clock.instant()
        val skew = Duration.between(now, clientNow).abs()
        if (skew.toMillis() > MAX_CLOCK_SKEW.inWholeMilliseconds) {
            throw ApiException(HttpStatus.CONFLICT, "clock-skew", "The device's clock is ${skew.seconds} s off the server's", mapOf("serverNow" to now.toString(), "skewSeconds" to skew.seconds))
        }
        return true
    }
}
