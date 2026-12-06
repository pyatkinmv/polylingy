package com.polylingy.server

import com.polylingy.server.files.DiskFileStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [DiskFileStore] on a temporary folder: what tests and a run from the sources use. */
class DiskFileStoreTest {
    private val dir = Files.createTempDirectory("files-test")
    private val store = DiskFileStore(dir.toString())

    @Test fun bytesAndFilesComeBackUnderTheirKeys() {
        store.put("a/b.bin", byteArrayOf(1, 2))
        val file = Files.createTempFile("src", ".bin").also { Files.write(it, byteArrayOf(7, 8, 9)) }
        store.put("courses/x/v1.zip", file)
        assertContentEquals(byteArrayOf(1, 2), store.get("a/b.bin"))
        assertContentEquals(byteArrayOf(7, 8, 9), store.get("courses/x/v1.zip"))
        assertTrue(store.exists("courses/x/v1.zip"))
        assertNull(store.get("none"))
        val opened = store.open("courses/x/v1.zip")!!
        assertContentEquals(byteArrayOf(7, 8, 9), opened.stream.use { it.readBytes() })
        assertNull(store.open("none"))
    }
}
