package org.vetalguru.babylog.photos

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Turns a picture from the camera or the gallery into the JPEG the app
 * stores: the long side at most [PhotoSizing.MAX_SIDE], turned upright, and
 * re-encoded, which also drops the EXIF data (place, phone, time).
 */
object PhotoImport {
    /** The JPEG bytes, or null when [uri] holds no picture. */
    @Throws(IOException::class)
    fun jpeg(resolver: ContentResolver, uri: Uri): ByteArray? {
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = PhotoSizing.sampleSize(bounds.outWidth, bounds.outHeight) }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val upright = scaleAndTurn(decoded, PhotoSizing.rotation(orientation))
        return ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, PhotoSizing.QUALITY, out)
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
            out.toByteArray()
        }
    }

    private fun scaleAndTurn(b: Bitmap, degrees: Int): Bitmap {
        val (w, h) = PhotoSizing.targetSize(b.width, b.height)
        if (degrees == 0 && w == b.width && h == b.height) return b
        val m = Matrix().apply {
            postScale(w.toFloat() / b.width, h.toFloat() / b.height)
            postRotate(degrees.toFloat())
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    /** A small bitmap of a stored photo for a thumbnail, or null. */
    fun thumbnail(file: java.io.File, side: Int): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = PhotoSizing.sampleSize(bounds.outWidth, bounds.outHeight, side) }
        return BitmapFactory.decodeFile(file.path, opts)
    }
}
