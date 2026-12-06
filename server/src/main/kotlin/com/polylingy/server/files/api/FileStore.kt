package com.polylingy.server.files.api

/**
 * Where the files of courses live (D34): a folder of the server's disk, or a bucket when one is named (D39). Keys are paths like `courses/<slug>/v<N>.zip`;
 * no component knows which store it has.
 */
interface FileStore {
    fun put(key: String, bytes: ByteArray)

    /** The file, or null when there is none under [key]. */
    fun get(key: String): ByteArray?

    fun exists(key: String): Boolean
}
