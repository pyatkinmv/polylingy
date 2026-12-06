package com.polylingy.core.content

import com.polylingy.content.Content
import com.polylingy.content.Exercise
import com.polylingy.content.Inline
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** At most this many extra keys, each at most this long (docs/content-format.md). */
const val MAX_EXTRA_KEYS = 12
const val MAX_EXTRA_KEY_LENGTH = 8

/** A cover (of a course or a unit) is a small picture: at most this many bytes (docs/content-format.md). */
const val MAX_COVER_BYTES = 250 * 1024

/**
 * A course is a versioned document: it is always saved and synced as a whole, in the same JSON as the course file.
 * On conflict the higher [version] wins; [updatedAt] breaks ties. A course has either [units] or [topics].
 */
@Serializable
data class Course(
    val id: Uuid,
    val name: String,
    val description: Inline? = null,
    /**
     * The course's picture on its tile, a file of the archive (`images/…`, png, jpg or webp, at most [MAX_COVER_BYTES]); its name is the author's,
     * nothing is looked for by a fixed name. Without it the tile shows the initials of the name. The server takes it out of the archive when the
     * course is published, so the library shows it before the course is downloaded.
     */
    val cover: String? = null,
    val createdAt: Instant,
    /**
     * The version of the course's content: 1 for the first, and one more with every change of the document, whether made in the app
     * (a unit or topic edited, the name or description) or by a newer file of the course ([CourseService.update]). It is kept as it is
     * on import, so an exported file carries it; a file of a course already in the app updates it only when its version is higher.
     * Every answer in the journal remembers the version it was given on. On conflict the higher version wins.
     */
    @EncodeDefault val version: Int = 1,
    val updatedAt: Instant,
    val theme: Theme? = null,
    /**
     * Keys the course adds to every text field because the keyboard has none for them (the letters of its language, say):
     * the field shows them above itself while it has focus, and a key puts its text where the cursor is.
     */
    val extraKeys: List<String> = emptyList(),
    /**
     * Course policies as the file gives them; without them, the ladder preset. They are copied into the course's settings
     * on import and not used after that: the settings are what counts (docs/architecture.md, section 5).
     */
    val rules: RulesSpec? = null,
    val units: List<CourseUnit> = emptyList(),
    val topics: List<Topic> = emptyList(),
    /**
     * The first version of the app that can read this course: the version of the app that checked it when it was saved. It is not in the
     * course file but beside it (a column of the course table, later of the server's), and it tells which of [CourseMigrations] a stored
     * document still needs. Null for a course not stored yet.
     */
    @Transient val minAppVersion: AppVersion? = null,
) {
    /** Topics in course order: unit by unit, or the course's own topics. */
    val allTopics: List<Topic> get() = units.flatMap { it.topics } + topics
}

/** A part of a course: a page of theory and the topics that practise it. */
@Serializable
data class CourseUnit(
    val id: Uuid,
    val title: String,
    val subtitle: Inline? = null,
    /** The unit's picture on its tile, like [Course.cover]; only seen inside an installed course. */
    val cover: String? = null,
    val theory: Content? = null,
    val topics: List<Topic>,
)

/** The unit of spaced repetition; each time it is shown, one of its [exercises] is picked. */
@Serializable
data class Topic(
    val id: Uuid,
    val title: String,
    /** Shown after an exercise is checked when the exercise has no explanation of its own. */
    val explanation: Content? = null,
    val exercises: List<Exercise>,
)

/** [accent] is a colour like `#2F6B5E`; without it the app's own colour is used. */
@Serializable
data class Theme(val accent: String? = null)
