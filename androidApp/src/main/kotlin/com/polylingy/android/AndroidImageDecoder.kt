package com.polylingy.android

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.polylingy.app.ImageDecoder

/** Pictures of a course (PNG, JPEG, WebP, GIF) are decoded by Android itself. */
val AndroidImageDecoder = ImageDecoder { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
