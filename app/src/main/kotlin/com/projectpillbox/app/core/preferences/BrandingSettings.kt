package com.projectpillbox.app.core.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

internal data class BrandingPalette(
    val id: String,
    val name: String,
    val primary: Color,
    val soft: Color,
    val darkPrimary: Color,
    val darkSoft: Color,
)

internal val brandingPalettes = listOf(
    BrandingPalette("turquesa", "Turquesa", Color(0xFF007E78), Color(0xFFD6F7EF), Color(0xFF4BE0D1), Color(0xFF153B38)),
    BrandingPalette("oceano", "Océano", Color(0xFF245DA8), Color(0xFFDCEBFF), Color(0xFF83B9FF), Color(0xFF1B2D45)),
    BrandingPalette("lavanda", "Lavanda", Color(0xFF6747A6), Color(0xFFEBE3FF), Color(0xFFC2A9FF), Color(0xFF302442)),
    BrandingPalette("coral", "Coral", Color(0xFFAE4E42), Color(0xFFFFE7E1), Color(0xFFFFA99D), Color(0xFF432724)),
)

internal data class BrandingSettings(
    val paletteId: String = "turquesa",
    val darkMode: Boolean = false,
    /** Ruta de caché local; el original compartido vive en Supabase. */
    val logoPath: String? = null,
    val appName: String = "Pillbox",
) {
    val palette: BrandingPalette get() = brandingPalettes.firstOrNull { it.id == paletteId } ?: brandingPalettes.first()
    val accent: Color get() = if (darkMode) palette.darkPrimary else palette.primary
    val accentSoft: Color get() = if (darkMode) palette.darkSoft else palette.soft
    val backgroundGradient: List<Color> get() = if (darkMode) listOf(
        Color.Black,
        lerp(Color(0xFF090B0F), palette.darkSoft, .24f),
        Color.Black,
    ) else listOf(
        Color(0xFFFAFCFF),
        lerp(Color(0xFFF4F8FC), palette.soft, .58f),
        lerp(palette.soft, palette.primary, .11f),
    )
    val glassGradient: List<Color> get() = if (darkMode) listOf(
        Color(0xFF17191E),
        lerp(Color(0xFF101216), palette.darkSoft, .12f),
        lerp(Color(0xFF101216), palette.darkPrimary, .07f),
    ) else listOf(
        Color(0xFFFAFFFF),
        palette.soft,
        lerp(palette.soft, palette.primary, .17f),
    )
}

/** Valores observables que actualizan el tema y el logo de todas las pantallas abiertas. */
internal object BrandingRuntime {
    var settings by mutableStateOf(BrandingSettings())
        private set

    fun apply(value: BrandingSettings) { settings = value }
}

internal class BrandingSettingsStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("pillbox_branding", Context.MODE_PRIVATE)

    fun load(userId: String? = null): BrandingSettings {
        val suffix = userId?.takeIf(String::isNotBlank)?.let { "_$it" }.orEmpty()
        return BrandingSettings(
            paletteId = prefs.getString("palette$suffix", "turquesa") ?: "turquesa",
            darkMode = prefs.getBoolean("dark$suffix", false),
            logoPath = prefs.getString("logo_path", null)?.takeIf { File(it).isFile },
            appName = prefs.getString("app_name", "Pillbox")?.trim()?.takeIf(String::isNotEmpty) ?: "Pillbox",
        )
    }

    fun setPalette(userId: String, id: String): BrandingSettings {
        val safeId = brandingPalettes.firstOrNull { it.id == id }?.id ?: "turquesa"
        prefs.edit().putString("palette_$userId", safeId).apply()
        return load(userId)
    }

    fun setDarkMode(userId: String, enabled: Boolean): BrandingSettings {
        prefs.edit().putBoolean("dark_$userId", enabled).apply()
        return load(userId)
    }

    fun setAppName(userId: String, name: String): BrandingSettings {
        val safeName = name.trim().take(40).ifBlank { "Pillbox" }
        prefs.edit().putString("app_name", safeName).apply()
        return load(userId)
    }

    suspend fun encodeLogo(uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, info, _ ->
                    val factor = minOf(1f, 1200f / max(info.size.width, info.size.height))
                    decoder.setTargetSize(
                        (info.size.width * factor).toInt().coerceAtLeast(1),
                        (info.size.height * factor).toInt().coerceAtLeast(1),
                    )
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        } else null
        val decoded = bitmap ?: run {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: error("Android no pudo acceder al archivo seleccionado.")
            require(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "Android no pudo leer esa imagen. Prueba guardarla como JPG o PNG en el teléfono."
            }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
            app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("Android no pudo decodificar esa imagen. Prueba con un archivo JPG o PNG local.")
        }
        val factor = minOf(1f, 900f / max(decoded.width, decoded.height))
        val resized = if (factor < 1f) Bitmap.createScaledBitmap(
            decoded, (decoded.width * factor).toInt().coerceAtLeast(1),
            (decoded.height * factor).toInt().coerceAtLeast(1), true,
        ) else decoded
        val bytes = ByteArrayOutputStream().use { output ->
            check(resized.compress(Bitmap.CompressFormat.PNG, 100, output))
            output.toByteArray()
        }
        if (resized !== decoded) resized.recycle()
        decoded.recycle()
        require(bytes.size <= 3_000_000) { "La imagen es demasiado pesada. Elige un logo más liviano." }
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun cacheLogo(userId: String, base64: String?): BrandingSettings {
        val target = File(app.filesDir, "pillbox-brand-logo.png")
        if (base64.isNullOrBlank()) {
            runCatching { target.delete() }
            prefs.edit().remove("logo_path").apply()
        } else {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            require(bytes.size <= 3_000_000) { "El logo guardado supera el límite de tamaño." }
            target.writeBytes(bytes)
            prefs.edit().putString("logo_path", target.absolutePath).apply()
        }
        return load(userId)
    }
}
