package com.projectpillbox.app.core.supabase

/** Solo datos publicables del cliente. Una configuración incompleta deja la red inactiva. */
class SupabaseConfig private constructor(
    val url: String,
    val publishableKey: String,
) {
    companion object {
        fun from(url: String, publishableKey: String): SupabaseConfig? {
            if (url.isBlank() || publishableKey.isBlank()) return null
            require(url.startsWith("https://")) { "La conexión a Supabase requiere HTTPS." }
            require(publishableKey.startsWith("sb_publishable_")) {
                "Android solo admite la clave pública de Supabase."
            }
            return SupabaseConfig(url.trimEnd('/'), publishableKey)
        }
    }
}
