package com.polylingy.server

import com.google.cloud.storage.contrib.nio.testing.LocalStorageHelper
import com.polylingy.server.files.GcsFileStore
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [GcsFileStore] against a Storage held in memory (no bucket, no network): the same promises as the folder store. */
class GcsFileStoreTest {
    private val store = GcsFileStore("b", LocalStorageHelper.getOptions().service)

    @Test fun whatWasPutComesBackUnderTheSameKey() {
        store.put("courses/spanish/v1.zip", byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), store.get("courses/spanish/v1.zip"))
        assertTrue(store.exists("courses/spanish/v1.zip"))
    }

    @Test fun aFileCanBePutWithoutHoldingItInMemory() {
        val file = java.nio.file.Files.createTempFile("gcs-test", ".bin")
        try {
            java.nio.file.Files.write(file, byteArrayOf(4, 5, 6))
            store.put("courses/spanish/v2.zip", file)
            assertContentEquals(byteArrayOf(4, 5, 6), store.get("courses/spanish/v2.zip"))
        } finally {
            java.nio.file.Files.deleteIfExists(file)
        }
    }

    @Test fun aFileIsReadAsAStreamWithItsSize() {
        store.put("courses/spanish/v3.zip", byteArrayOf(1, 2, 3, 4))
        val file = store.open("courses/spanish/v3.zip")!!
        assertEquals(4L, file.size)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), file.stream.use { it.readBytes() })
        assertNull(store.open("courses/none/v3.zip"))
    }

    @Test fun aMissingKeyIsNullAndNotThere() {
        assertNull(store.get("courses/none/v1.zip"))
        assertFalse(store.exists("courses/none/v1.zip"))
    }

    @Test fun puttingAgainReplacesTheFile() {
        store.put("k", byteArrayOf(1)); store.put("k", byteArrayOf(9))
        assertContentEquals(byteArrayOf(9), store.get("k"))
    }

    @Test fun aKeyThatLeavesTheBucketFolderIsRefused() {
        assertFailsWith<IllegalArgumentException> { store.get("../x") }
        assertFailsWith<IllegalArgumentException> { store.put("/abs", byteArrayOf(1)) }
        assertEquals(false, runCatching { store.get("") }.isSuccess)
    }
}
