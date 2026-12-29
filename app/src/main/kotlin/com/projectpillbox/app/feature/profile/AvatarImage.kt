package com.projectpillbox.app.feature.profile

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal object AvatarImage {
    private const val SIZE = 512

    fun prepare(resolver: ContentResolver, uri: Uri): ByteArray =
        encode { requireNotNull(resolver.openInputStream(uri)) }

    // Acotar el tamaño antes de decodificar y volver a codificar sin EXIF ni datos de ubicación.
    fun encode(open: () -> InputStream): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        val rotation = try {
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        } catch (_: java.io.IOException) {
            1
        }
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > SIZE * 2) {
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            }
        }
        val bitmap = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
        val side = minOf(bitmap.width, bitmap.height)
        val transform = Matrix().apply {
            when (rotation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
            val factor = (SIZE.toFloat() / side).coerceAtMost(1f)
            postScale(factor, factor)
        }
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2,
            side, side, transform, true)
        val output = ByteArrayOutputStream()
        try {
            check(square.compress(Bitmap.CompressFormat.JPEG, 90, output))
            return output.toByteArray()
        } finally {
            square.recycle()
            if (square !== bitmap) bitmap.recycle()
        }
    }

    fun decode(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..SIZE && bounds.outHeight in 1..SIZE)
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }
}
