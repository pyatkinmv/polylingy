package com.polylingy.client

import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path

/*
 * What common code needs from the platform and cannot get from a library. Everything else of the adapters (HTTP, files, zips, hashes) is common:
 * Ktor, okio and the standard library. A new platform writes these three, nothing more.
 */

/** The disk the app's files are on. */
expect val systemFileSystem: FileSystem

/** Where a file that lives a short while (a course being downloaded) goes. */
expect val systemTempDir: Path

/** The ports of this module are blocking (they run on a worker thread); this waits for a suspending call from there. */
expect fun <T> runBlockingIo(block: suspend CoroutineScope.() -> T): T
