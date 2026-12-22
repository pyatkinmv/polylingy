package com.polylingy.server.auth

import com.polylingy.server.auth.api.Permissions
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.util.UUID

/** The rights of a person are the JSON of their role (`roles.permissions`); only a key set to `true` grants, anything else does not. */
@Component
class RolePermissions(private val db: JdbcClient) : Permissions {
    override fun has(userId: UUID, permission: String): Boolean =
        db.sql("SELECT coalesce(r.permissions -> :p = 'true'::jsonb, false) FROM users u JOIN roles r ON r.name = u.role WHERE u.id = :id")
            .param("p", permission).param("id", userId).query(Boolean::class.java).optional().orElse(false)
}
