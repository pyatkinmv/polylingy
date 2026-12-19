package com.polylingy.server.auth.api

import java.util.UUID

/** The rights a role can hold (the keys of `roles.permissions`). A right missing from the role's JSON is not granted. */
object Permission {
    /** Publish a new version of any course, delete a course from the catalog, add a topic to a course. */
    const val PUBLISH = "publish"

    /** AI drafts of topics. */
    const val AI = "ai"
}

/** What other components may ask of the accounts: whether a person's role holds a right. */
interface Permissions {
    fun has(userId: UUID, permission: String): Boolean
}
