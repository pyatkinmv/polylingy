package com.polylingy.server.catalog

import com.polylingy.server.web.problem
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

private const val ATTRIBUTE = "polylingy.publisher"

/** The user whose token of publishing the request carried. */
fun HttpServletRequest.publisher(): UUID = getAttribute(ATTRIBUTE) as? UUID ?: error("The request carried no token of publishing")

/** `/publish` takes a token of publishing (`Authorization: Bearer plp_…`), never a session: a stolen device can't change courses. */
@Component
class PublishAuthFilter(private val tokens: TokenService, private val json: JsonMapper) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest) = !request.requestURI.startsWith("/api/v1/publish")

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val token = request.getHeader("Authorization")?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")?.trim()
        val user = token?.let(tokens::authenticate)
        if (user == null) {
            response.status = HttpStatus.UNAUTHORIZED.value()
            response.contentType = "application/problem+json"
            response.setHeader("WWW-Authenticate", "Bearer")
            response.writer.write(json.writeValueAsString(problem(HttpStatus.UNAUTHORIZED, "unauthorized", "A token of publishing is needed")))
            return
        }
        request.setAttribute(ATTRIBUTE, user)
        chain.doFilter(request, response)
    }
}
