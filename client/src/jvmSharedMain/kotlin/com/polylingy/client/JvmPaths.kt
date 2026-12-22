package com.polylingy.client

import okio.Path.Companion.toOkioPath
import java.nio.file.Path

/** The stores take an okio path (common code); the desktop, Android and the tools have `java.nio` paths. */
fun FileImageStore(dir: Path) = FileImageStore(dir.toOkioPath())

fun FileCoverStore(dir: Path) = FileCoverStore(dir.toOkioPath())

fun CourseFilesOnDisk.Companion.open(path: Path) = open(path.toOkioPath())
