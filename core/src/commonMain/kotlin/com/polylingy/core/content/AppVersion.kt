package com.polylingy.core.content

/**
 * A version of the app, `MAJOR.MINOR.PATCH` (`0.8.10`), compared number by number, so 0.8.10 is newer than 0.8.9.
 * A course remembers the first version that can read it ([Course.minAppVersion]).
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    init {
        require(major >= 0 && minor >= 0 && patch >= 0) { "A version has no negative numbers: $major.$minor.$patch" }
    }

    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        /** Before every version; a course stamped with it reads as the oldest. */
        val ZERO = AppVersion(0, 0, 0)

        /** `0.8.10` (a stage like `alpha` after a space or a dash is not part of the version). */
        fun parse(text: String): AppVersion {
            val numbers = text.trim().takeWhile { it.isDigit() || it == '.' }.split('.')
            require(numbers.size == 3 && numbers.all { it.isNotEmpty() && it.all(Char::isDigit) }) { "Not a version like 0.8.10: \"$text\"" }
            return AppVersion(numbers[0].toInt(), numbers[1].toInt(), numbers[2].toInt())
        }

        fun parseOrNull(text: String): AppVersion? = try {
            parse(text)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
