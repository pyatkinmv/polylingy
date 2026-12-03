package com.polylingy.server.auth.api

import jakarta.servlet.http.HttpServletRequest
import java.util.UUID

/** Who made a request, as the sign-in component found out; the only part of `auth` other components may use. */
data class CurrentUser(val userId: UUID, val sessionId: UUID)

private const val ATTRIBUTE = "polylingy.currentUser"

/** The user of a request that passed through the session filter; such a request is always authenticated. */
fun HttpServletRequest.currentUser(): CurrentUser =
    getAttribute(ATTRIBUTE) as? CurrentUser ?: error("The request was not authenticated")

fun HttpServletRequest.setCurrentUser(user: CurrentUser) = setAttribute(ATTRIBUTE, user)
