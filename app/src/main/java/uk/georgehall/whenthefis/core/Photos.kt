package uk.georgehall.whenthefis.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** An upright picture ready to upload: a plain (baseline) JPEG with no EXIF, and its pixel size. */
class UprightJpeg(val bytes: ByteArray, val width: Int, val height: Int)

object Photos {
    /**
     * Reads [uri], turns it upright, shrinks it to at most [maxMegapixels] and re-encodes it as a baseline JPEG
     * (the server refuses progressive JPEG, PNG and HEIC). Quality steps down until it fits in [maxBytes].
     */
    suspend fun prepare(ctx: Context, uri: Uri, maxMegapixels: Double, maxBytes: Long): UprightJpeg = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0) { "That picture couldn't be opened." }
        val limit = maxMegapixels * 1_000_000 * 0.98
        var sample = 1
        while ((bounds.outWidth / (sample * 2.0)) * (bounds.outHeight / (sample * 2.0)) >= limit) sample *= 2
        var bmp = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("That picture couldn't be opened.")
        val px = bmp.width.toDouble() * bmp.height
        if (px > limit) {
            val k = sqrt(limit / px)
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
        }
        val orientation = runCatching { cr.openInputStream(uri)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        bmp = upright(bmp, orientation)
        var quality = 90
        var out: ByteArray
        do {
            out = ByteArrayOutputStream().use { s -> bmp.compress(Bitmap.CompressFormat.JPEG, quality, s); s.toByteArray() }
            quality -= 10
        } while (out.size > maxBytes && quality >= 50)
        UprightJpeg(out, bmp.width, bmp.height)
    }

    private fun upright(b: Bitmap, o: Int): Bitmap {
        val m = Matrix()
        when (o) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return b
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }
}

/** A 16:9 crop of an upright picture, in its pixels. */
data class Crop(val x: Int, val y: Int, val width: Int) {
    val height get() = width * 9 / 16

    companion object {
        const val MIN_WIDTH = 160

        /** The largest 16:9 area of a [w]×[h] picture, scaled by [zoom] (1 = largest) around the centre ([cx], [cy] as 0..1). */
        fun of(w: Int, h: Int, zoom: Float = 1f, cx: Float = 0.5f, cy: Float = 0.5f): Crop {
            val fullW = minOf(w, h * 16 / 9)
            val cw = max(MIN_WIDTH.coerceAtMost(fullW), (fullW / zoom.coerceAtLeast(1f)).roundToInt()).coerceAtMost(fullW)
            val ch = cw * 9 / 16
            val x = kotlin.math.floor((w * cx) - cw / 2f).toInt().coerceIn(0, w - cw)
            val y = kotlin.math.floor((h * cy) - ch / 2f).toInt().coerceIn(0, h - ch)
            return Crop(x, y, cw)
        }
    }
}
