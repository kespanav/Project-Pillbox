package com.projectpillbox.app.feature.patient.data

import com.projectpillbox.app.feature.patient.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.*
import java.time.*
import java.util.UUID

internal interface PatientRepository {
    suspend fun load(): Pillbox
    suspend fun save(plan: Plan, previous: Set<Int>)
    suspend fun archive(medicine: Medicine)
    suspend fun deleteArchived(ids: Set<String>)
    suspend fun record(dose: Dose, status: DoseStatus, takenAt: Instant?)
}

private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.required(key: String) = text(key).also { require(it.isNotBlank()) }
private fun String.instant() = Instant.parse(this)
private fun newId() = UUID.randomUUID().toString()
internal class SoundAlarmSetupRequired : IllegalStateException()

internal class SupabasePatientRepository(
    private val client: SupabaseClient,
    private val owner: String,
) : PatientRepository {
    private fun table(name: String) = client.from(name).also {
        check(owner.isNotBlank() && client.auth.currentUserOrNull()?.id == owner)
    }

    private suspend fun rows(name: String): List<JsonObject> {
        val result = mutableListOf<JsonObject>()
        val columns = if (name == "profiles") Columns.list("user_id", "display_name", "time_zone") else Columns.ALL
        do {
            val page = table(name).select(columns) {
                filter { eq("user_id", owner) }
                order(if (name == "profiles") "user_id" else "id", Order.ASCENDING)
                range(result.size.toLong(), result.size + 499L)
            }.decodeList<JsonObject>()
            result.addAll(page)
        } while (page.size == 500)
        return result
    }

    override suspend fun load(): Pillbox = coroutineScope {
        val profiles = async { rows("profiles") }
        val meds = async { rows("medications") }
        val plans = async { rows("medication_schedules") }
        val reminders = async { rows("reminders") }
        val logs = async { rows("medication_logs") }
        val profile = profiles.await().singleOrNull()
        val zone = profile?.text("time_zone")?.takeIf { it.isNotBlank() }?.let { ZoneId.of(it) } ?: ZoneId.systemDefault()
        val fallback = client.auth.currentUserOrNull()?.userMetadata?.get("full_name") as? JsonPrimitive
        val alerts = reminders.await().filter { it.text("enabled") == "true" }
            .groupBy({ it.required("schedule_id") }, { it.required("minutes_before").toInt() })
        Pillbox(
            displayName = profile?.get("display_name")?.jsonPrimitive?.contentOrNull ?: fallback?.contentOrNull.orEmpty(),
            zone = zone,
            medicines = meds.await().map {
                Medicine(it.required("id"), it.required("name"), it.text("strength"),
                    it.text("dosage_form"), it.text("archived_at").isNotEmpty())
            }.sortedBy { it.name.lowercase() },
            schedules = plans.await().filter { it.text("active") == "true" }.map {
                Schedule(
                    it.required("id"), it.required("medication_id"), it.required("prescribed_dose"),
                    LocalTime.parse(it.required("local_time")),
                    it.getValue("weekdays").jsonArray.map { day -> day.jsonPrimitive.int }.toSet(),
                    ZoneId.of(it.required("time_zone")), LocalDate.parse(it.required("starts_on")),
                    it.text("ends_on").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    alerts[it.required("id")].orEmpty().toSet(),
                    soundAlarm = it.text("sound_alarm") == "true",
                )
            },
            logs = logs.await().map {
                Dose(
                    it.required("schedule_id"), it.required("scheduled_at").instant(), it.required("medication_name"),
                    it.required("prescribed_dose"), DoseStatus.entries.first { status -> status.value == it.text("status") },
                    it.text("taken_at").takeIf(String::isNotEmpty)?.instant(), it.required("id"),
                )
            },
        )
    }

    private suspend fun change(name: String, id: String, data: JsonObject, expected: String? = null) {
        val result = table(name).update(body = data) {
            filter {
                eq("user_id", owner)
                eq("id", id)
                if (expected != null) eq("status", expected)
            }
            select()
            noRetry()
        }
        check(result.decodeList<JsonObject>().size == 1)
    }

    override suspend fun save(plan: Plan, previous: Set<Int>) {
        if (plan.soundAlarm != null) {
            // Comprobar la migración antes de guardar el medicamento si se eligió una alarma.
            try {
                table("medication_schedules").select(Columns.list("sound_alarm")) { limit(1) }
            } catch (error: RestException) {
                if (error.error.contains("sound_alarm") && error.statusCode == 400) throw SoundAlarmSetupRequired()
                throw error
            }
        }
        val medId = plan.medicineId ?: newId()
        val medicine = buildJsonObject {
            put("name", plan.name.trim())
            put("strength", plan.strength.trim().ifBlank { null })
            put("dosage_form", plan.form.trim().ifBlank { null })
        }
        if (plan.medicineId == null) {
            table("medications").insert(buildJsonObject {
                put("user_id", owner); put("id", medId); medicine.forEach { (key, value) -> put(key, value) }
            }) { noRetry() }
        } else {
            change("medications", medId, medicine)
        }

        val slots = plan.times.associateWith { plan.scheduleId ?: newId() }
        fun payload(time: LocalTime) = buildJsonObject {
            put("prescribed_dose", plan.dose.trim())
            put("local_time", time.clock())
            put("time_zone", plan.zone.id)
            putJsonArray("weekdays") { plan.days.sorted().forEach { add(it) } }
            put("starts_on", plan.start.toString())
            put("ends_on", plan.end?.toString())
            plan.soundAlarm?.let { put("sound_alarm", it) }
        }
        if (plan.scheduleId != null) {
            change("medication_schedules", plan.scheduleId, payload(plan.times.single()))
        } else {
            val newSchedules = slots.map { (time, id) ->
                buildJsonObject {
                    put("user_id", owner); put("id", id); put("medication_id", medId)
                    payload(time).forEach { (key, value) -> put(key, value) }
                }
            }
            table("medication_schedules").insert(newSchedules) { noRetry() }
        }

        val changes = slots.values.flatMap { id ->
            (previous + plan.reminders).map { minutes ->
                buildJsonObject {
                    put("user_id", owner); put("schedule_id", id)
                    put("minutes_before", minutes); put("enabled", minutes in plan.reminders)
                }
            }
        }
        if (changes.isNotEmpty()) table("reminders").upsert(changes) {
            onConflict = "user_id,schedule_id,minutes_before"
            noRetry()
        }
    }

    override suspend fun archive(medicine: Medicine) {
        change("medications", medicine.id, buildJsonObject {
            put("archived_at", if (medicine.archived) null else Instant.now().toString())
        })
    }

    override suspend fun deleteArchived(ids: Set<String>) {
        require(ids.isNotEmpty() && ids.size <= 100)
        // SQL RPC validates ownership and archived status and removes dependent rows atomically.
        check(owner.isNotBlank() && client.auth.currentUserOrNull()?.id == owner)
        val response = client.postgrest.rpc("pillbox_delete_archived_medications", buildJsonObject {
            putJsonArray("p_medication_ids") { ids.forEach { add(it) } }
        }).decodeList<JsonObject>()
        check(response.singleOrNull()?.get("deleted_count")?.jsonPrimitive?.intOrNull == ids.size)
    }

    override suspend fun record(dose: Dose, status: DoseStatus, takenAt: Instant?) {
        require((status == DoseStatus.Taken) == (takenAt != null))
        val values = buildJsonObject {
            put("status", status.value)
            put("taken_at", takenAt?.toString())
        }
        if (dose.logId != null) {
            change("medication_logs", dose.logId, values, dose.status.value)
        } else {
            // La restricción única impide que dos dispositivos dupliquen una misma toma.
            table("medication_logs").insert(buildJsonObject {
                put("user_id", owner)
                put("schedule_id", dose.scheduleId)
                put("scheduled_at", dose.at.toString())
                put("medication_name", dose.title)
                put("prescribed_dose", dose.dose)
                values.forEach { (key, value) -> put(key, value) }
            }) { noRetry() }
        }
    }
}
