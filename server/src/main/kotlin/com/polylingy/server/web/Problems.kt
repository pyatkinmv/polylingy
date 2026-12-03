package com.polylingy.server.web

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

/** An error the client is told about, as `application/problem+json` (RFC 9457, docs/server-i3-plan.md, section 4); [extra] are added members. */
class ApiException(val status: HttpStatus, val type: String, message: String, val extra: Map<String, Any> = emptyMap()) : RuntimeException(message)

fun problem(status: HttpStatus, type: String, detail: String, extra: Map<String, Any> = emptyMap()): ProblemDetail =
    ProblemDetail.forStatusAndDetail(status, detail).also {
        it.type = URI.create("https://polylingy.app/problems/$type")
        it.title = type
        extra.forEach { (k, v) -> it.setProperty(k, v) }
    }

@RestControllerAdvice
class ApiExceptionHandler {
    private val log = org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler::class.java)

    private fun answer(status: HttpStatus, type: String, detail: String): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(status).header("Content-Type", "application/problem+json").body(problem(status, type, detail))

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException::class)
    fun unreadable(e: Exception) = answer(HttpStatus.BAD_REQUEST, "invalid-body", "The body of the request can't be read")

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException::class, org.springframework.web.bind.MissingServletRequestParameterException::class)
    fun badParameter(e: Exception) = answer(HttpStatus.BAD_REQUEST, "invalid-parameter", "A parameter of the request is missing or has the wrong form")

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException::class)
    fun wrongMethod(e: Exception) = answer(HttpStatus.METHOD_NOT_ALLOWED, "method-not-allowed", "This path does not take this method")

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException::class, org.springframework.web.servlet.NoHandlerFoundException::class)
    fun nowhere(e: Exception) = answer(HttpStatus.NOT_FOUND, "not-found", "No such path")

    /** Anything unforeseen: the cause goes to the log, the client is told nothing of the insides. */
    @ExceptionHandler(Exception::class)
    fun unforeseen(e: Exception): ResponseEntity<ProblemDetail> {
        log.error("Unhandled error", e)
        return answer(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Something went wrong on the server")
    }

    @ExceptionHandler(ApiException::class)
    fun handle(e: ApiException): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(e.status).header("Content-Type", "application/problem+json").body(problem(e.status, e.type, e.message ?: e.type, e.extra))
}
