package com.polylingy.server

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The components of the server (docs/server-i3-plan.md, section 2; D32) keep to their own tables and reach each other only through
 * the `api` package of the other: `com.polylingy.server.<component>.api`. Checked on the imports of the sources, so no library is needed.
 */
class DependencyRuleTest {
    private val components = setOf("auth", "journal", "userdata", "catalog", "files", "ai")
    private val root = File("src/main/kotlin/com/polylingy/server")

    @Test fun aComponentUsesAnotherOnlyThroughItsApiPackage() {
        val violations = components.flatMap { own ->
            File(root, own).walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
                file.readLines().filter { it.startsWith("import com.polylingy.server.") }.mapNotNull { line ->
                    val rest = line.removePrefix("import com.polylingy.server.")
                    val target = rest.substringBefore('.')
                    val inApi = rest.substringAfter('.').startsWith("api.")
                    if (target in components && target != own && !inApi) "${file.name}: $line" else null
                }
            }.toList()
        }
        assertEquals(emptyList(), violations)
    }

    @Test fun theSourcesAreWhereTheTestLooks() = assertEquals(true, File(root, "auth").isDirectory)
}
