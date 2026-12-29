package com.projectpillbox.app.core.preferences

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** El logo compartido se lee para toda sesión y solo el servidor admite escrituras de administradores. */
internal class SupabaseBrandingRepository(
    private val client: SupabaseClient,
    private val userId: String,
) {
    private fun checkSession() {
        check(userId.isNotBlank() && client.auth.currentUserOrNull()?.id == userId) {
            "La sesión cambió. Vuelve a iniciar sesión."
        }
    }

    suspend fun loadLogo(): String? {
        val response = client.postgrest.rpc("pillbox_get_app_logo").data.trim()
        if (response.isBlank() || response == "null") return null
        return runCatching { Json.parseToJsonElement(response).jsonPrimitive.contentOrNull }
            .getOrNull() ?: response.trim('"')
    }

    suspend fun loadAppName(): String {
        val value = client.postgrest.rpc("pillbox_get_app_name").data.trim().trim('"')
        return value.takeUnless { it.isBlank() || it == "null" } ?: "Pillbox"
    }

    suspend fun saveLogo(base64: String?) {
        checkSession()
        client.postgrest.rpc("pillbox_set_app_logo", buildJsonObject {
            put("p_logo_base64", base64)
        })
    }

    suspend fun saveAppName(name: String) {
        checkSession()
        val safeName = name.trim()
        require(safeName.length in 1..40) { "El nombre debe tener entre 1 y 40 caracteres." }
        client.postgrest.rpc("pillbox_set_app_name", buildJsonObject {
            put("p_app_name", safeName)
        })
    }
}
