package com.polylingy.client

import com.polylingy.core.ports.CourseRepository
import kotlin.uuid.Uuid

/** A topic that is now in the course on this device: [version] of the course that holds it and the topic's [topicId]. */
data class SavedTopic(val courseId: Uuid, val topicId: Uuid, val version: Int)

/**
 * Puts a draft topic into a course (docs/ai-topic-design.md): first on the server, which makes the course's next version, then on this device,
 * which takes that version from the catalog as any update (the progress stays). The server is never asked to add to a version this device
 * does not hold: a course that is newer there is refused first ([AiProblem.COURSE_CHANGED]), and the version taken afterwards must be the one
 * the server answered, by its number and its hash.
 */
class TopicSaver(
    private val ai: AiGateway,
    private val catalog: CatalogApi,
    private val library: Library,
    private val courses: CourseRepository,
) {
    /** Adds [draft] (named [title] when the person changed it) at the end of [unitId] of [courseId] (none: a course without units). Throws [AiException]. */
    fun add(courseId: Uuid, unitId: Uuid?, draft: TopicDraft, title: String? = null): SavedTopic {
        val published = try {
            catalog.course(courseId)
        } catch (e: AccountException) {
            throw AiException(AiProblem.UNREACHABLE, e.message)
        } ?: throw AiException(AiProblem.NOT_FOUND)
        if (courses.get(courseId)?.version != published.version) throw AiException(AiProblem.COURSE_CHANGED)

        val added = ai.addTopic(courseId, unitId, published.hash, draft, title)

        // From here the topic is on the server; whatever fails next, the person must be told it is there.
        try {
            library.install(courseId)
        } catch (e: Exception) {
            throw AiException(AiProblem.NOT_SAVED, "the topic is on the server as version ${added.version}; update the course from the Library")
        }
        val now = try { catalog.course(courseId) } catch (e: AccountException) { null }
        if (courses.get(courseId)?.version != added.version || now?.hash != added.hash) {
            throw AiException(AiProblem.NOT_SAVED, "the course on this device is not the version the server made (${added.version}); update it from the Library")
        }
        return SavedTopic(courseId, added.topicId, added.version)
    }
}
