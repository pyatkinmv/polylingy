package com.polylingy.client

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertContentEquals

class CourseFilesOnDiskTest {
    @Test
    fun readsFilesLazilyAndDeletesTheZipOnClose() {
        val zip = Files.createTempFile("test-course-", ".zip")
        Files.write(zip, CourseArchive.zip("{}", mapOf("images/a.png" to byteArrayOf(1, 2, 3), "audio/b.mp3" to ByteArray(10) { it.toByte() })))
        val files = CourseFilesOnDisk.open(zip)
        assertEquals(setOf("images/a.png", "audio/b.mp3"), files.keys)
        assertContentEquals(byteArrayOf(1, 2, 3), files["images/a.png"])
        assertNull(files["missing"])
        assertEquals(10, files.getValue("audio/b.mp3").size)
        assertEquals(2, files.entries.map { it.value.size }.size)
        files.close()
        assertFalse(Files.exists(zip))
    }
}
