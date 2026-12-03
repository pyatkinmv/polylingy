package com.polylingy.server.auth

import com.polylingy.server.auth.api.CurrentUser
import com.polylingy.server.auth.api.setCurrentUser
import com.polylingy.server.web.problem
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.json.JsonMapper

/**
 * Lets requests to protected paths through only with a valid session token (`Authorization: Bearer …`); the open paths are the health
 * check, signing in and (later) the catalog. Everything else is the user's own data and is reached only through the session (D26).
 */
@Component
class SessionAuthFilter(private val sessions: SessionService, private val json: JsonMapper) : OncePerRequestFilter() {
    private fun open(path: String) = path == "/api/v1/health" || path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/catalog/") || path.startsWith("/api/v1/publish")

    override fun shouldNotFilter(request: HttpServletRequest) = !request.requestURI.startsWith("/api/v1/") || open(request.requestURI)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val token = request.getHeader("Authorization")?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")?.trim()
        val found = token?.let(sessions::authenticate)
        if (found == null) {
            response.status = HttpStatus.UNAUTHORIZED.value()
            response.contentType = "application/problem+json"
            response.setHeader("WWW-Authenticate", "Bearer")
            response.writer.write(json.writeValueAsString(problem(HttpStatus.UNAUTHORIZED, "unauthorized", "A valid session is needed")))
            return
        }
        request.setCurrentUser(CurrentUser(found.first, found.second))
        chain.doFilter(request, response)
    }
}
