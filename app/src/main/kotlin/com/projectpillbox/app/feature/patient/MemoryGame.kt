package com.projectpillbox.app.feature.patient

import android.os.SystemClock
import androidx.compose.runtime.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.OffsetDateTime

internal data class MemoryRank(
    val position: Int,
    val alias: String,
    val millis: Long,
    val mine: Boolean,
    val achievedAt: Instant? = null,
)

internal class MemoryGameRepository(private val client: SupabaseClient, private val userId: String) {
    private fun checkSession() {
        check(userId.isNotBlank() && client.auth.currentUserOrNull()?.id == userId)
    }

    suspend fun rankings(): List<MemoryRank> {
        checkSession()
        val data = client.postgrest.rpc("pillbox_memory_rankings").data
        return Json.parseToJsonElement(data).jsonArray.map { entry ->
            val row = entry.jsonObject
            MemoryRank(
                row.getValue("position").jsonPrimitive.int,
                row.getValue("alias").jsonPrimitive.content,
                row.getValue("best_ms").jsonPrimitive.long,
                row.getValue("mine").jsonPrimitive.boolean,
                row["achieved_at"]?.jsonPrimitive?.contentOrNull?.let {
                    runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
                },
            )
        }
    }

    suspend fun submit(alias: String, millis: Long) {
        checkSession()
        client.postgrest.rpc("pillbox_memory_submit", buildJsonObject {
            put("p_alias", alias)
            put("p_elapsed_ms", millis)
        })
    }
}

internal enum class MemoryPhase { Idle, Preview, Playing, Finished }

internal class MemoryGameSession(
    private val repository: MemoryGameRepository,
    private val scope: CoroutineScope,
) {
    var alias by mutableStateOf("")
        private set
    var phase by mutableStateOf(MemoryPhase.Idle)
        private set
    var deck by mutableStateOf<List<Int>>(emptyList())
        private set
    var revealed by mutableStateOf<List<Int>>(emptyList())
        private set
    var matched by mutableStateOf<Set<Int>>(emptySet())
        private set
    var attempts by mutableIntStateOf(0)
        private set
    var previewEnds by mutableLongStateOf(0L)
        private set
    var started by mutableLongStateOf(0L)
        private set
    var result by mutableLongStateOf(0L)
        private set
    var saving by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set
    var saveError by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var rankingError by mutableStateOf(false)
        private set
    var ranks by mutableStateOf<List<MemoryRank>>(emptyList())
        private set
    private var playJob: Job? = null
    private var rankingJob: Job? = null
    private var roundAlias = ""
    val validAlias: Boolean get() = alias.trim().length in 2..24
    val active: Boolean get() = phase == MemoryPhase.Preview || phase == MemoryPhase.Playing
    val best: MemoryRank? get() = ranks.firstOrNull { it.mine }

    fun editAlias(value: String) {
        if (phase == MemoryPhase.Idle) alias = value.filterNot { it.isISOControl() }.take(24)
    }

    fun refresh() {
        if (loading || saving) return
        rankingJob = scope.launch {
            loading = true
            rankingError = false
            try {
                ranks = repository.rankings()
                if (alias.isBlank()) best?.let { alias = it.alias }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { rankingError = true }
            finally { loading = false }
        }
    }

    fun start() {
        if (!validAlias || saving || active) return
        playJob?.cancel()
        roundAlias = alias.trim()
        deck = ((0..5).toList() + (0..5).toList()).shuffled()
        revealed = emptyList()
        matched = emptySet()
        attempts = 0
        result = 0L
        saved = false
        saveError = false
        previewEnds = SystemClock.elapsedRealtime() + 8000L
        phase = MemoryPhase.Preview
        playJob = scope.launch {
            delay((previewEnds - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            started = SystemClock.elapsedRealtime()
            phase = MemoryPhase.Playing
        }
    }

    fun choose(index: Int) {
        if (phase != MemoryPhase.Playing || index !in deck.indices ||
            index in matched || index in revealed || revealed.size >= 2) return
        revealed = revealed + index
        if (revealed.size != 2) return
        attempts++
        val pair = revealed
        if (deck[pair[0]] == deck[pair[1]]) {
            matched = matched + pair
            revealed = emptyList()
            if (matched.size == deck.size) {
                result = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
                phase = MemoryPhase.Finished
                save()
            }
        } else {
            playJob = scope.launch {
                delay(750)
                revealed = emptyList()
            }
        }
    }

    fun abandon() {
        if (!active) return
        playJob?.cancel()
        revealed = emptyList()
        matched = emptySet()
        phase = MemoryPhase.Idle
    }

    fun newRound() {
        if (!saving && !active) phase = MemoryPhase.Idle
    }

    fun save() {
        if (phase != MemoryPhase.Finished || saving || saved) return
        saving = true
        saveError = false
        scope.launch {
            try {
                // Finish an in-flight read before submitting, then refresh the new rankings.
                rankingJob?.join()
                repository.submit(roundAlias, result)
                saved = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { saveError = true }
            finally { saving = false }
            if (saved) refresh()
        }
    }
}
