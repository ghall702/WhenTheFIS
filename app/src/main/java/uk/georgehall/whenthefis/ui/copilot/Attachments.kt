package uk.georgehall.whenthefis.ui.copilot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import uk.georgehall.whenthefis.data.remote.CopilotAttachment
import java.io.ByteArrayOutputStream

/** Turns a photo / PDF Uri into the { name, type, dataUrl } the Copilot endpoint takes. Photos are downscaled. */
object Attachments {
    private const val MAX_EDGE = 1800
    private const val MAX_BYTES = 12_000_000

    fun encode(ctx: Context, uri: Uri): CopilotAttachment? = runCatching {
        val cr = ctx.contentResolver
        val type = cr.getType(uri) ?: "image/jpeg"
        val name = displayName(ctx, uri) ?: if (type.startsWith("image/")) "photo.jpg" else "document"
        if (type.startsWith("image/")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
            val rotated = rotate(ctx, uri, scale(bmp))
            val out = ByteArrayOutputStream()
            rotated.compress(Bitmap.CompressFormat.JPEG, 82, out)
            CopilotAttachment(name.substringBeforeLast('.') + ".jpg", "image/jpeg", "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
        } else {
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.size > MAX_BYTES) return null
            CopilotAttachment(name, type, "data:$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
    }.getOrNull()

    private fun scale(b: Bitmap): Bitmap {
        val edge = maxOf(b.width, b.height)
        if (edge <= MAX_EDGE) return b
        val f = MAX_EDGE.toFloat() / edge
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    private fun rotate(ctx: Context, uri: Uri, b: Bitmap): Bitmap {
        val deg = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
        if (deg == 0f) return b
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
    }

    private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
