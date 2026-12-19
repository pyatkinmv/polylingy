package com.polylingy.server.ai

import com.polylingy.server.auth.api.Permission
import com.polylingy.server.auth.api.Permissions
import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

data class PresetWire(val id: String, val title: String, val description: String)
data class SelectionWire(val text: String)
data class PreviousWire(val topic: JsonNode, val note: String? = null)
data class TopicDraftRequest(
    val requestId: UUID, val courseId: UUID, val unitId: UUID? = null, val presetId: String,
    val selection: SelectionWire, val context: String? = null, val previous: PreviousWire? = null,
)
data class UsageWire(val remainingToday: Int)
data class TopicDraftWire(val topic: JsonNode, val warnings: List<String>, val usage: UsageWire)

/** The AI of the app, always through the server: fixed operations, the key and the presets stay here (docs/server-and-sync.md, D41). */
@RestController
@RequestMapping("/api/v1/ai")
class AiController(private val drafts: TopicDraftService, private val permissions: Permissions, private val json: JsonMapper) {
    @GetMapping("/presets")
    fun presets(request: HttpServletRequest): List<PresetWire> {
        if (!permissions.has(request.currentUser().userId, Permission.AI)) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "This account may not use the AI")
        return drafts.presets().map { PresetWire(it.slug, it.title, it.description) }
    }

    @PostMapping("/topic-drafts")
    fun topicDraft(request: HttpServletRequest, @RequestBody body: TopicDraftRequest): TopicDraftWire {
        val result = drafts.draft(
            request.currentUser().userId,
            DraftRequest(body.requestId, body.courseId, body.unitId, body.presetId, body.selection.text, body.context, body.previous?.topic?.toString(), body.previous?.note),
        )
        return TopicDraftWire(json.readTree(result.topicJson), result.warnings, UsageWire(result.remainingToday))
    }
}
