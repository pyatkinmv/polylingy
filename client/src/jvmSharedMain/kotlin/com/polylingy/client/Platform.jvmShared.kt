package com.polylingy.client

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path

actual val systemFileSystem: FileSystem get() = FileSystem.SYSTEM

actual val systemTempDir: Path get() = FileSystem.SYSTEM_TEMPORARY_DIRECTORY

actual fun <T> runBlockingIo(block: suspend CoroutineScope.() -> T): T = runBlocking(block = block)
