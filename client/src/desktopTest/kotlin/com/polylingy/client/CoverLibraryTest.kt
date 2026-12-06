package com.polylingy.client

import com.polylingy.core.content.AppVersion
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class CoverLibraryTest {
    private fun name(n: Int) = n.toString(16).padStart(64, '0') + ".png"

    private class Catalog(val failing: Boolean = false) : CatalogApi {
        val requests = mutableListOf<List<Uuid>>()
        override fun list() = emptyList<CatalogEntry>()
        override fun course(id: Uuid) = null
        override fun files(id: Uuid, progress: (Float) -> Unit) = emptyMap<String, ByteArray>()
        override fun covers(ids: List<Uuid>): Map<Uuid, CoverImage> {
            requests += ids
            if (failing) throw AccountException(true, "down")
            return ids.associateWith { CoverImage("%064x.png".format(it.hashCode().toLong() and 0xffff), byteArrayOf(1, 2, 3)) }
        }
    }

    private fun entries(count: Int, withCover: Boolean = true) =
        List(count) { CatalogEntry(Uuid.random(), "C$it", 1, AppVersion(0, 9, 3), if (withCover) name(it) else null) }

    @Test fun manyCoversAreAskedForInBatchesOfFifty() {
        val catalog = Catalog(); val store = MemoryCoverStore()
        CoverLibrary(catalog, store).ensure(entries(120))
        assertEquals(listOf(50, 50, 20), catalog.requests.map { it.size })
    }

    @Test fun whatIsOnTheDeviceIsNotAskedForAgainAndACourseWithoutACoverIsNotAskedAtAll() {
        val catalog = Catalog(); val store = MemoryCoverStore()
        val list = entries(3) + entries(2, withCover = false)
        store.put(name(0), byteArrayOf(9))
        val library = CoverLibrary(catalog, store)
        library.ensure(list)
        assertEquals(listOf(2), catalog.requests.map { it.size }, "the cover that is stored and the courses without one stay out")
        library.ensure(list.take(1))
        assertEquals(1, catalog.requests.size, "nothing to fetch the second time")
    }

    @Test fun aServerThatCantBeReachedLeavesTheTilesWithTheirInitials() {
        val library = CoverLibrary(Catalog(failing = true), MemoryCoverStore())
        assertTrue(library.ensure(entries(3)).isEmpty())
    }

    @Test fun theFolderKeepsOnlyNamesThatLookLikeAHash() {
        val dir = Files.createTempDirectory("covers-test")
        val store = FileCoverStore(dir)
        store.put(name(5), byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), store.get(name(5)))
        assertTrue(store.has(name(5)))
        // A name from a server is never a path.
        store.put("../evil.png", byteArrayOf(1)); store.put("x.exe", byteArrayOf(1))
        assertFalse(store.has("../evil.png")); assertNull(store.get("x.exe"))
        assertEquals(listOf(name(5)), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
        dir.toFile().deleteRecursively()
    }
}
