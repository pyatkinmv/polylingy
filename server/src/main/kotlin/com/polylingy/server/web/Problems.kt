package com.polylingy.server.web

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

/** An error the client is told about, as `application/problem+json` (RFC 9457, docs/server-i3-plan.md, section 4). */
class ApiException(val status: HttpStatus, val type: String, message: String) : RuntimeException(message)

fun problem(status: HttpStatus, type: String, detail: String): ProblemDetail =
    ProblemDetail.forStatusAndDetail(status, detail).also {
        it.type = URI.create("https://polylingy.app/problems/$type")
        it.title = type
    }

@RestControllerAdvice
class ApiExceptionHandler {
    @ExceptionHandler(ApiException::class)
    fun handle(e: ApiException): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(e.status).header("Content-Type", "application/problem+json").body(problem(e.status, e.type, e.message ?: e.type))
}
