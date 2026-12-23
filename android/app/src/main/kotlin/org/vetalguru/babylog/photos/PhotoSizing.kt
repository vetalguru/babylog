package org.vetalguru.babylog.photos

import kotlin.math.max
import kotlin.math.roundToInt

/** The size a photo is stored at: plain arithmetic, tested on its own. */
object PhotoSizing {
    /** The long side of a stored photo, in pixels: sharp enough for a doctor. */
    const val MAX_SIDE = 2048

    /** JPEG quality of a stored photo. */
    const val QUALITY = 85

    /**
     * The largest power of two to decode with (BitmapFactory's inSampleSize)
     * that keeps the long side at [maxSide] or more, so the exact scaling
     * after it only shrinks.
     */
    fun sampleSize(width: Int, height: Int, maxSide: Int = MAX_SIDE): Int {
        val long = max(width, height)
        var s = 1
        while (long / (s * 2) >= maxSide) s *= 2
        return s
    }

    /** Width and height with the long side at most [maxSide], the ratio kept. */
    fun targetSize(width: Int, height: Int, maxSide: Int = MAX_SIDE): Pair<Int, Int> {
        val long = max(width, height)
        if (long <= maxSide) return width to height
        val scale = maxSide.toDouble() / long
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    /** Degrees to turn a picture by, from its EXIF orientation (1 to 8). */
    @Suppress("MagicNumber") // degrees
    fun rotation(exifOrientation: Int): Int = when (exifOrientation) {
        EXIF_ROTATE_90 -> 90
        EXIF_ROTATE_180 -> 180
        EXIF_ROTATE_270 -> 270
        else -> 0
    }

    private const val EXIF_ROTATE_90 = 6
    private const val EXIF_ROTATE_180 = 3
    private const val EXIF_ROTATE_270 = 8
}
