package com.polylingy.server.ai

/** One turn of what the model is asked: a message of the person, or an earlier answer of the model. */
class ModelTurn(val fromModel: Boolean, val text: String)

/** What the model is asked: the [system] instruction (the preset), the [turns], and the [schema] its answer must have (JSON Schema as text). */
class ModelRequest(val model: String, val system: String, val turns: List<ModelTurn>, val thinkingBudget: Int?, val schema: String)

class ModelReply(val text: String, val inputTokens: Int?, val outputTokens: Int?, val thinkingTokens: Int?)

/** The model could not be reached or refused to answer (the server's side of things, not the person's). */
class ModelUnavailable(message: String) : RuntimeException(message)

class ModelTimeout : RuntimeException("The model did not answer in time")

/** The one place the AI is asked; the real one is [GeminiTopicModel], tests use a fake. */
interface TopicModel {
    fun generate(request: ModelRequest): ModelReply
}
