package com.projectpillbox.app.feature.assistant

import androidx.compose.runtime.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*

internal data class ChatLine(
    val user: Boolean,
    val text: String,
    val photo: ByteArray? = null,
    val remote: Boolean = false,
)

internal class AssistantSession(private val request: (suspend (List<ChatLine>) -> String)? = null) {
    var lines by mutableStateOf<List<ChatLine>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    val available get() = request != null

    fun local(question: String, answer: String) {
        if (busy) return
        lines = (lines + ChatLine(true, question) + ChatLine(false, answer)).takeLast(40)
        error = null
    }

    suspend fun send(text: String, photo: ByteArray?) {
        if (busy || (text.isBlank() && photo == null)) return
        val call = request ?: return
        busy = true
        error = null
        val item = ChatLine(true, text.trim().ifBlank { "Describe lo que se ve en esta imagen." }, photo, true)
        val history = lines.filter { it.remote }.takeLast(8).map { it.copy(photo = null) }
        lines = lines + item
        try {
            val answer = call(history + item)
            lines = (lines + ChatLine(false, answer, remote = true)).takeLast(40)
        } catch (e: CancellationException) {
            lines = lines.dropLast(1)
            throw e
        } catch (e: Exception) {
            lines = lines.dropLast(1)
            error = (e as? AssistantProblem)?.message ?: "No se pudo conectar con Gemini. Inténtalo de nuevo."
        } finally {
            busy = false
        }
    }

    fun clear() {
        if (!busy) { lines = emptyList(); error = null }
    }
}

internal class AssistantProblem(message: String) : Exception(message)

internal fun assistantDisplay(value: JsonObject): String {
    if (value["error"] != null) return when (value["error"]?.jsonPrimitive?.contentOrNull) {
        "imagen_no_legible" -> "No pude leer una etiqueta de medicamento clara. Prueba con una foto enfocada y bien iluminada."
        "vision_unavailable" -> "No se pudo analizar la imagen. Inténtalo de nuevo."
        else -> "Información no disponible."
    }
    fun field(name: String, fallback: String = "Información no disponible.") =
        value[name]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: fallback
    val warnings = value["advertencias"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    return buildString {
        appendLine("Medicamento: ${field("nombre_comercial")}")
        appendLine("Principio activo: ${field("principio_activo")}")
        appendLine("Concentración: ${field("concentracion")}")
        appendLine("Para qué sirve: ${field("para_que_sirve")}")
        appendLine("Población indicada: ${field("poblacion_indicada")}")
        appendLine("Dosis en etiqueta: ${field("dosis_referencia_prospecto")}")
        appendLine("Advertencias:")
        warnings.ifEmpty { listOf("Información no disponible.") }.forEach { appendLine("• $it") }
        appendLine("Fuente: ${field("fuente")}")
        append(field("aviso"))
    }.trim()
}

internal fun assistantImageRequest(image: ByteArray): JsonObject = buildJsonObject {
    put("demo", true)
    put("image", java.util.Base64.getEncoder().encodeToString(image))
}

internal fun assistantError(status: Int, code: String?) = AssistantProblem(when {
    code == "not_configured" || status == 404 -> "Gemini está pendiente de configurar en Supabase."
    code == "demo_access" -> "Gemini está disponible únicamente para la cuenta de pruebas autorizada."
    status == 401 || status == 403 -> "No tienes acceso al asistente. Revisa tu sesión."
    status == 429 -> "Se alcanzó el límite de consultas. Inténtalo más tarde."
    code == "blocked" -> "Gemini no pudo responder a esta consulta. No se ofrecen indicaciones médicas."
    status == 400 || status == 413 -> "La pregunta o imagen no cumple los límites de la prueba."
    else -> "Gemini no está disponible por el momento. Inténtalo más tarde."
})

internal fun assistantRequest(lines: List<ChatLine>): JsonObject = buildJsonObject {
    put("demo", true)
    put("messages", buildJsonArray {
        lines.filter { it.remote }.takeLast(9).forEach { line ->
            add(buildJsonObject {
                put("role", if (line.user) "user" else "model")
                put("text", line.text.take(if (line.user) 2000 else 4000))
                line.photo?.let {
                    put("image", java.util.Base64.getEncoder().encodeToString(it))
                }
            })
        }
    })
}

internal class GeminiRepository(private val client: SupabaseClient, private val owner: String) {
    suspend fun ask(lines: List<ChatLine>): String {
        if (client.auth.currentUserOrNull()?.id != owner) throw assistantError(401, null)
        val response = try {
            withTimeout(65_000) {
                val image = lines.lastOrNull()?.photo ?: throw AssistantProblem("Adjunta una foto clara de una etiqueta.")
                client.functions.invoke("patient-assistant") {
                    contentType(ContentType.Application.Json)
                    setBody(assistantImageRequest(image).toString())
                }.bodyAsText()
            }
        } catch (e: RestException) {
            val code = runCatching { Json.parseToJsonElement(e.error).jsonObject["error"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            throw assistantError(e.statusCode, code)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssistantProblem("Gemini tardó demasiado. Inténtalo de nuevo.")
        }
        if (client.auth.currentUserOrNull()?.id != owner) throw assistantError(401, null)
        return assistantDisplay(Json.parseToJsonElement(response).jsonObject)
    }
}

