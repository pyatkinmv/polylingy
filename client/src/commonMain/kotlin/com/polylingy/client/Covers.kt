package com.polylingy.client

import io.github.oshai.kotlinlogging.KotlinLogging

private val log = KotlinLogging.logger {}

/** A cover as the catalog sends it: its file name (made of its hash, so one name is one picture for ever) and its bytes. */
class CoverImage(val name: String, val bytes: ByteArray)

/** Where the covers of the library are kept on this device, by file name. */
interface CoverStore {
    fun has(name: String): Boolean
    fun get(name: String): ByteArray?
    fun put(name: String, bytes: ByteArray)
}

class MemoryCoverStore : CoverStore {
    private val files = mutableMapOf<String, ByteArray>()
    override fun has(name: String) = name in files
    override fun get(name: String) = files[name]
    override fun put(name: String, bytes: ByteArray) { files[name] = bytes }
}

/**
 * The covers of the courses of the library: what is not on this device yet is asked for in batches (one request for [BATCH] courses, as many
 * requests as that makes), and kept by file name, so a cover is fetched once and a new picture of a course is a new name. Failing is quiet:
 * a tile without its cover shows the initials.
 */
class CoverLibrary(private val catalog: CatalogApi, private val store: CoverStore) {
    /** Makes sure the covers of [entries] are in the store; returns the names that are there now. */
    fun ensure(entries: List<CatalogEntry>): Set<String> {
        val wanted = entries.mapNotNull { e -> e.cover?.let { e.id to it } }
        val missing = wanted.filterNot { store.has(it.second) }.map { it.first }
        try {
            for (chunk in missing.chunked(BATCH)) for ((_, image) in catalog.covers(chunk)) store.put(image.name, image.bytes)
        } catch (e: Exception) {
            log.info(e) { "The covers couldn't be fetched" }
        }
        return wanted.map { it.second }.filter(store::has).toSet()
    }

    fun bytes(name: String): ByteArray? = store.get(name)

    companion object {
        /** The most ids one request carries (the server refuses more). */
        const val BATCH = 50
    }
}
