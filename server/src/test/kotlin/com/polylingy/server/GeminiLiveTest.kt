package com.polylingy.server

import com.polylingy.server.ai.GeminiTopicModel
import com.polylingy.server.ai.ModelRequest
import com.polylingy.server.ai.ModelTurn
import com.polylingy.server.ai.TopicDraftChecker
import com.polylingy.server.ai.TopicSchema
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull

/**
 * The real model, by hand: `POLYLINGY_AI_KEY` is the key, `POLYLINGY_AI_PRESET_FILE` a file with the text of a preset; without them the test is skipped.
 * It asks for a topic and passes the answer through the same checks as the server does, so a change of the model or of the preset is tried here first.
 */
@EnabledIfEnvironmentVariable(named = "POLYLINGY_AI_KEY", matches = ".+")
class GeminiLiveTest {
    @Test fun theRealModelAnswersATopicThatPassesTheChecks() {
        val model = GeminiTopicModel(System.getenv("POLYLINGY_AI_KEY"), "https://generativelanguage.googleapis.com/v1beta", 90)
        val preset = File(System.getenv("POLYLINGY_AI_PRESET_FILE")).readText()
        val started = System.currentTimeMillis()
        val reply = model.generate(
            ModelRequest(
                System.getenv("POLYLINGY_AI_MODEL") ?: "gemini-3.5-flash", preset,
                listOf(ModelTurn(false, "Course: English\nUnit: Tenses\n\nSelected text:\n\"He suggested postponing the launch until the team had run a few more tests.\"\n\nBuild the topic.")),
                1024, TopicSchema.JSON,
            ),
        )
        val checked = TopicDraftChecker.check(reply.text, kotlin.time.Instant.fromEpochMilliseconds(System.currentTimeMillis()))
        println("live: ${System.currentTimeMillis() - started} ms, tokens in=${reply.inputTokens} out=${reply.outputTokens} thinking=${reply.thinkingTokens}, warnings=${checked.warnings}")
        assertNotNull(checked.topic, checked.problems.toString())
    }
}
