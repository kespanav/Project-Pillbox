package com.projectpillbox.app.feature.patient

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.projectpillbox.app.feature.patient.data.SupabasePatientRepository
import com.projectpillbox.app.feature.profile.PersonalInfo
import com.projectpillbox.app.feature.profile.PersonalProfile
import com.projectpillbox.app.feature.profile.data.SupabaseProfileStore
import io.github.jan.supabase.auth.*
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Protocol
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.*
import java.util.concurrent.ConcurrentHashMap

@RunWith(AndroidJUnit4::class)
class PatientRepositoryTest {
    @Test fun sdkRequestsUseOnlyTheSignedInPatientAndPreserveScheduleData() = runBlocking {
        val owner = "test-owner"
        val zone = ZoneId.of("America/Guayaquil")
        val day = LocalDate.of(2026, 12, 23)
        val written = ConcurrentHashMap<String, List<JsonObject>>()
        // Interceptar todas las solicitudes antes del transporte, sin conexión ni usuarios reales.
        val engine = OkHttp.create {
            addInterceptor { chain ->
                val request = chain.request()
                val table = request.url.pathSegments.last()
                check(request.url.host == "pillbox.invalid")
                val data = when (request.method) {
                    "GET" -> {
                        check(request.url.queryParameter("user_id") == "eq.$owner")
                        JsonArray(written[table].orEmpty()).toString()
                    }
                    "POST" -> {
                        val buffer = Buffer()
                        requireNotNull(request.body).writeTo(buffer)
                        val payload = Json.parseToJsonElement(buffer.readUtf8())
                        val list = if (payload is JsonArray) payload.toList() else listOf(payload)
                        written[table] = list.map { row ->
                            check(row.jsonObject["user_id"]?.jsonPrimitive?.content == owner)
                            buildJsonObject {
                                put("id", "row")
                                if (table == "profiles") put("profile_version", "v1")
                                if (table == "medication_schedules") put("active", true)
                                row.jsonObject.forEach { (k, v) -> put(k, v) }
                            }
                        }
                        if (table == "profiles") JsonArray(written.getValue(table)).toString() else "[]"
                    }
                    "PATCH" -> {
                        check(request.url.queryParameter("user_id") == "eq.$owner")
                        check(request.url.queryParameter("id")?.startsWith("eq.") == true)
                        "[{}]"
                    }
                    else -> error("Método inesperado")
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(data.toResponseBody("application/json".toMediaType())).build()
            }
        }
        val client = createSupabaseClient("https://pillbox.invalid", "test-key") {
            httpEngine = engine
            install(Auth) {
                enableLifecycleCallbacks = false
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSaveToStorage = false
                alwaysAutoRefresh = false
            }
            install(Postgrest)
        }
        try {
            client.auth.awaitInitialization()
            client.auth.importSession(UserSession("local", "local", expiresIn = 3600L,
                tokenType = "bearer", user = UserInfo(aud = "authenticated", id = owner)))
            val repo = SupabasePatientRepository(client, owner)
            val hours = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
            val profiles = SupabaseProfileStore(client, owner)
            val info = PersonalInfo(firstName = "Sofía", birthDate = LocalDate.of(1998, 6, 3))
            profiles.write(PersonalProfile(zone = zone), info, null)
            assertEquals(info, profiles.load().info)
            repo.save(Plan(name = "Prueba", dose = "Según receta", times = hours, start = day, zone = zone,
                reminders = setOf(0, 120)), emptySet())
            val box = repo.load()
            assertEquals("Sofía", box.displayName)
            assertEquals(hours, box.slots(box.active.single().id).map { it.time })
            assertEquals(4, written["reminders"]?.size)
            assertTrue(box.schedules.all { it.reminders == setOf(0, 120) })
            val first = box.day(day).first()
            repo.record(first, DoseStatus.Taken, first.at)
            val refreshed = repo.load().day(day)
            assertEquals(listOf(DoseStatus.Taken, DoseStatus.Pending), refreshed.map { it.status })
            repo.record(refreshed.first(), DoseStatus.Pending, null)
            repo.archive(box.active.single())
            assertTrue(runCatching { SupabasePatientRepository(client, "another").load() }.isFailure)
        } finally {
            client.close()
            engine.close()
        }
    }
}
