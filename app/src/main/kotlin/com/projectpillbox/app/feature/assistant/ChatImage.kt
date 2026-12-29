package com.projectpillbox.app.feature.assistant

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream

// Re-encode to bounded JPEG, preserving orientation and removing EXIF metadata.
internal fun prepareChatImage(resolver: ContentResolver, uri: Uri): ByteArray {
    fun open() = requireNotNull(resolver.openInputStream(uri))
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2
    }
    val orientation = runCatching {
        open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrDefault(1)
    val source = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
    val matrix = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }
    val image = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    try {
        for (quality in listOf(85, 70, 50, 30)) {
            val bytes = ByteArrayOutputStream().use {
                check(image.compress(Bitmap.CompressFormat.JPEG, quality, it))
                it.toByteArray()
            }
            if (bytes.size <= 800_000) return bytes
        }
        error("Imagen demasiado grande")
    } finally {
        if (image !== source) image.recycle()
        source.recycle()
    }
}
