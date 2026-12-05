package com.polylingy.core.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppVersionTest {
    @Test fun aVersionIsReadAndWrittenAsThreeNumbers() {
        assertEquals(AppVersion(0, 8, 10), AppVersion.parse("0.8.10"))
        assertEquals("0.8.10", AppVersion(0, 8, 10).toString())
    }

    @Test fun theStageAfterTheVersionIsNotPartOfIt() {
        assertEquals(AppVersion(0, 8, 0), AppVersion.parse("0.8.0 alpha"))
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse(" 1.2.3-beta "))
    }

    @Test fun numbersAreComparedAsNumbersNotAsText() {
        assertTrue(AppVersion.parse("0.8.10") > AppVersion.parse("0.8.9"))
        assertTrue(AppVersion.parse("0.10.0") > AppVersion.parse("0.9.9"))
        assertTrue(AppVersion.parse("1.0.0") > AppVersion.parse("0.99.99"))
        assertTrue(AppVersion.ZERO < AppVersion.parse("0.0.1"))
        assertEquals(0, AppVersion.parse("0.8.1").compareTo(AppVersion(0, 8, 1)))
    }

    @Test fun somethingThatIsNotAVersionIsRefused() {
        for (bad in listOf("", "0.8", "0.8.", "0..1", "a.b.c", "0.8.1.2", "v0.8.1")) {
            assertFailsWith<IllegalArgumentException>(bad) { AppVersion.parse(bad) }
            assertNull(AppVersion.parseOrNull(bad), bad)
        }
    }
}
