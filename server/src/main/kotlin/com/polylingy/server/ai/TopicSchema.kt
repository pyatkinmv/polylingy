package com.polylingy.server.ai

/**
 * The shape the model must answer in: a topic of the course file (without ids). It helps the model keep to the format; the answer is read and
 * checked again by the server whatever the model does ([TopicDraftChecker]).
 */
object TopicSchema {
    private const val STR = """{"type":"string"}"""

    private fun exercise(kind: String, item: String) =
        """{"type":"object","properties":{"type":{"type":"string","enum":["$kind"]},"instruction":$STR,"items":{"type":"array","items":$item}},"required":["type","instruction","items"]}"""

    private val gaps = exercise("gaps", """{"type":"object","properties":{"text":$STR,"note":$STR},"required":["text"]}""")
    private val choice = exercise("choice", """{"type":"object","properties":{"text":$STR,"options":{"type":"array","items":$STR}},"required":["text","options"]}""")
    private val order = exercise("order", """{"type":"object","properties":{"answer":$STR},"required":["answer"]}""")
    private val fix = exercise("fix", """{"type":"object","properties":{"text":$STR},"required":["text"]}""")
    private val match =
        """{"type":"object","properties":{"type":{"type":"string","enum":["match"]},"instruction":$STR,"pairs":{"type":"array","items":{"type":"array","items":$STR}}},"required":["type","instruction","pairs"]}"""

    val JSON: String =
        """{"type":"object","properties":{"title":$STR,"explanation":{"type":"object","properties":{"format":{"type":"string","enum":["blocks"]},"blocks":{"type":"array","items":{"type":"object","properties":{"type":{"type":"string","enum":["text"]},"text":$STR},"required":["type","text"]}}},"required":["format","blocks"]},"exercises":{"type":"array","items":{"anyOf":[$gaps,$choice,$match,$order,$fix]}}},"required":["title","explanation","exercises"]}"""
}
