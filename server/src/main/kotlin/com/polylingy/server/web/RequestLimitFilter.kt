package com.polylingy.server.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.json.JsonMapper

/**
 * Turns away a request whose declared size is over the limit before anything of it is read (D26): a course file may be 400 MB, every other body
 * a few megabytes. A body with no declared length (chunked) is not caught here; the places that read bodies keep their own limits.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestLimitFilter(private val json: JsonMapper) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest) = !request.requestURI.startsWith("/api/v1/")

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val limit = if (request.requestURI.startsWith("/api/v1/publish")) MAX_COURSE_FILE else MAX_BODY
        if (request.contentLengthLong > limit) {
            response.status = HttpStatus.PAYLOAD_TOO_LARGE.value()
            response.contentType = "application/problem+json"
            response.writer.write(json.writeValueAsString(problem(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", "The request is larger than ${limit / (1024 * 1024)} MB")))
            return
        }
        chain.doFilter(request, response)
    }

    companion object {
        const val MAX_COURSE_FILE = 400L * 1024 * 1024
        const val MAX_BODY = 8L * 1024 * 1024
    }
}
