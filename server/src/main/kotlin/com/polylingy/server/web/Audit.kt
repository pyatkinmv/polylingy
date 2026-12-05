package com.polylingy.server.web

import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * The journal of actions that matter for security: who signed in, ended sessions, made or revoked tokens, published or deleted a course
 * (docs/server-i3-plan.md, step 3.6). One line each, with ids and counts and never with content: no tokens, no course text, no answers.
 */
object Audit {
    private val log = LoggerFactory.getLogger("audit")

    fun record(action: String, userId: UUID?, vararg details: Pair<String, Any?>) {
        log.info("audit action={} user={}{}", action, userId, details.joinToString("") { " ${it.first}=${it.second}" })
    }
}
