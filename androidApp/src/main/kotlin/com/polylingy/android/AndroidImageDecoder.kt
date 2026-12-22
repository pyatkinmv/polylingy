package com.polylingy.android

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.polylingy.app.ImageDecoder

/** The longest side a decoded picture keeps: a phone shows nothing bigger, and a full-size bitmap of a big picture costs megabytes of the heap. */
private const val MAX_SIDE = 1600

/** Pictures of a course (PNG, JPEG, WebP, GIF) are decoded by Android itself, shrunk by a power of two when they are bigger than [MAX_SIDE]. */
val AndroidImageDecoder = ImageDecoder { bytes ->
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
