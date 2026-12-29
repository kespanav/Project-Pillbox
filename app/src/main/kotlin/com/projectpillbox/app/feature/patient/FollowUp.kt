package com.projectpillbox.app.feature.patient

import androidx.compose.runtime.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

internal val symptomChoices = listOf("Mareos", "Dolor de cabeza", "Náuseas", "Cansancio", "Erupción",
    "Dificultad para respirar", "Hinchazón de labios o lengua", "Otra molestia", "Ninguna molestia")
internal const val noSymptoms = "Ninguna molestia"
internal val emergencySymptoms = setOf("Dificultad para respirar", "Hinchazón de labios o lengua")

internal data class SymptomEntry(
    val id: String, val at: Instant, val medicine: String, val scheduledAt: Instant?,
    val symptoms: List<String>, val intensity: Int, val notes: String,
)
internal data class CareLink(val id: String, val direction: String, val name: String)
internal data class CareAlert(val id: String, val name: String, val at: Instant, val state: String)

private fun JsonObject.str(key: String) = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
private fun String.asInstant() = OffsetDateTime.parse(this).toInstant()

internal class FollowUpRepository(private val client: SupabaseClient, private val owner: String) {
    private fun checkSession() {
        check(owner.isNotBlank() && client.auth.currentUserOrNull()?.id == owner)
    }

    suspend fun symptoms(): List<SymptomEntry> {
        checkSession()
        val rows = mutableListOf<JsonObject>()
        do {
            val page = client.from("pillbox_symptom_entries").select {
                filter { eq("user_id", owner) }
                order("observed_at", Order.DESCENDING)
                order("id", Order.ASCENDING)
                range(rows.size.toLong(), rows.size + 499L)
            }.decodeList<JsonObject>()
            rows.addAll(page)
        } while (page.size == 500)
        return rows.map { row ->
            SymptomEntry(row.str("id"), row.str("observed_at").asInstant(), row.str("medication_name"),
                row.str("scheduled_at").takeIf { it.isNotBlank() }?.asInstant(),
                row.getValue("symptoms").jsonArray.map { it.jsonPrimitive.content },
                row.getValue("intensity").jsonPrimitive.int, row.str("notes"))
        }
    }

    suspend fun add(id: String, dose: Dose?, selections: Set<String>, intensity: Int, notes: String) {
        checkSession()
        client.from("pillbox_symptom_entries").insert(buildJsonObject {
            put("id", id); put("user_id", owner)
            put("medication_name", dose?.title.orEmpty().take(240))
            put("scheduled_at", dose?.at?.toString())
            putJsonArray("symptoms") { symptomChoices.filter { it in selections }.forEach { add(it) } }
            put("intensity", intensity); put("notes", notes.trim().take(1000))
        }) { noRetry() }
    }

    suspend fun delete(id: String) {
        checkSession()
        client.from("pillbox_symptom_entries").delete { filter { eq("user_id", owner); eq("id", id) } }
    }

    suspend fun invite(): String {
        checkSession()
        return Json.parseToJsonElement(client.postgrest.rpc("pillbox_care_invite").data).jsonPrimitive.content
    }
    suspend fun accept(code: String) {
        checkSession()
        val valid = UUID.fromString(code.trim()).toString()
        client.postgrest.rpc("pillbox_care_accept", buildJsonObject { put("p_code", valid) })
    }
    suspend fun revoke(id: String) {
        checkSession()
        client.postgrest.rpc("pillbox_care_revoke", buildJsonObject { put("p_link", id) })
    }
    suspend fun links(): List<CareLink> {
        checkSession()
        return client.postgrest.rpc("pillbox_care_links").decodeList<JsonObject>().map {
            CareLink(it.str("id"), it.str("direction"), it.str("display_name"))
        }
    }
    suspend fun alerts(): List<CareAlert> {
        checkSession()
        return client.postgrest.rpc("pillbox_care_alerts").decodeList<JsonObject>().map {
            CareAlert(it.str("alert_id"), it.str("patient_name"), it.str("scheduled_at").asInstant(), it.str("dose_state"))
        }
    }
}

internal class FollowUpSession(private val repository: FollowUpRepository, private val scope: CoroutineScope) {
    var entries by mutableStateOf<List<SymptomEntry>>(emptyList()); private set
    var diaryBusy by mutableStateOf(false); private set
    var diaryError by mutableStateOf<String?>(null); private set
    var loaded by mutableStateOf(false); private set
    var links by mutableStateOf<List<CareLink>>(emptyList()); private set
    var alerts by mutableStateOf<List<CareAlert>>(emptyList()); private set
    var careBusy by mutableStateOf(false); private set
    var careError by mutableStateOf<String?>(null); private set
    var invite by mutableStateOf<String?>(null); private set

    fun loadDiary() {
        if (diaryBusy) return
        diaryBusy = true; diaryError = null
        scope.launch {
            try { entries = repository.symptoms(); loaded = true }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { diaryError = "No se pudo cargar el diario. Comprueba la conexión y la migración."; loaded = false }
            finally { diaryBusy = false }
        }
    }

    fun save(id: String, dose: Dose?, choices: Set<String>, severity: Int, notes: String, done: () -> Unit) {
        if (diaryBusy) return
        diaryBusy = true; diaryError = null
        scope.launch {
            try {
                // An ambiguous network failure can be retried without duplicating the entry.
                if (repository.symptoms().none { it.id == id }) repository.add(id, dose, choices, severity, notes)
                entries = repository.symptoms(); loaded = true
                done()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { diaryError = "No pudimos confirmar el registro. Reintenta para comprobar si se guardó." }
            finally { diaryBusy = false }
        }
    }

    fun delete(id: String) {
        if (diaryBusy) return
        diaryBusy = true; diaryError = null
        scope.launch {
            try { repository.delete(id); entries = repository.symptoms(); loaded = true }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { diaryError = "No se pudo eliminar el registro." }
            finally { diaryBusy = false }
        }
    }

    private fun care(action: suspend () -> Unit = {}) {
        if (careBusy) return
        careBusy = true; careError = null
        scope.launch {
            try { action(); links = repository.links(); alerts = repository.alerts() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { careError = "No se pudo completar la operación. Revisa tu conexión, el código y la migración." }
            finally { careBusy = false }
        }
    }
    fun refreshCare() = care()
    fun createInvite() = care { invite = repository.invite() }
    fun accept(code: String) = care { repository.accept(code) }
    fun revoke(id: String) = care { repository.revoke(id); invite = null }
}
