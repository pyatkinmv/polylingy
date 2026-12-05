package com.polylingy.server.journal

import com.polylingy.core.sync.RawEvent
import com.polylingy.core.sync.SYNC_PROTOCOL_VERSION
import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Clock

/** Events travel as the JSON text of their envelope, so the server keeps them exactly as they came. */
data class PushRequest(val events: List<String>)
data class PushResponse(val accepted: Int, val duplicates: Int)
data class WireEvent(val seq: Long, val receivedAt: String, val json: String)
data class PullResponse(val events: List<WireEvent>, val lastSeq: Long, val more: Boolean)
data class Hello(val serverNow: String, val protocol: Int)

const val MAX_PUSH_EVENTS = 1000
const val MAX_PUSH_CHARS = 5_000_000
const val MAX_PULL_LIMIT = 1000

@RestController
@RequestMapping("/api/v1/sync")
class JournalController(private val journal: JournalService, private val clock: Clock) {
    /** The check of protocol and clock is the interceptor's; getting here means both are fine. */
    @GetMapping("/hello")
    fun hello() = Hello(clock.instant().toString(), SYNC_PROTOCOL_VERSION)

    @PostMapping("/events")
    fun push(request: HttpServletRequest, @RequestBody body: PushRequest): PushResponse {
        if (body.events.size > MAX_PUSH_EVENTS) throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", "At most $MAX_PUSH_EVENTS events in one push")
        if (body.events.sumOf { it.length } > MAX_PUSH_CHARS) throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", "A push is at most $MAX_PUSH_CHARS characters")
        val raw = body.events.mapIndexed { i, json ->
            try {
                RawEvent.parse(json).also { com.polylingy.core.journal.ZonedInstant.parse(it.occurredAt) }
            } catch (e: IllegalArgumentException) {
                throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "invalid-event", "Event $i: ${e.message}")
            }
        }
        val pushed = journal.push(request.currentUser().userId, raw)
        return PushResponse(pushed.accepted, pushed.duplicates)
    }

    @GetMapping("/events")
    fun pull(request: HttpServletRequest, @RequestParam(defaultValue = "0") after: Long, @RequestParam(defaultValue = "500") limit: Int): PullResponse {
        if (after < 0 || limit !in 1..MAX_PULL_LIMIT) throw ApiException(HttpStatus.BAD_REQUEST, "bad-request", "after must be >= 0 and limit 1..$MAX_PULL_LIMIT")
        val page = journal.pull(request.currentUser().userId, after, limit)
        return PullResponse(page.events.map { WireEvent(it.seq, it.receivedAt.toString(), it.json) }, page.lastSeq, page.more)
    }
}
