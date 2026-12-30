package com.projectpillbox.app.feature.patient.presentation

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.projectpillbox.app.R
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.feature.admin.presentation.*
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.MemoryGameSession
import com.projectpillbox.app.feature.patient.MemoryPhase
import kotlinx.coroutines.delay
import java.util.Locale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class MemoryPicture(val emoji: String, val label: String, val fallback: Int, val color: Color)

private val memoryPictures = listOf(
    MemoryPicture("💊", "Cápsula", R.drawable.ic_pill, Color(0xFFE9A8B0)),
    MemoryPicture("💉", "Jeringa", R.drawable.ic_plus, Color(0xFF78BBCB)),
    MemoryPicture("🌡️", "Termómetro", R.drawable.ic_clock, Color(0xFFE3A45E)),
    MemoryPicture("🩹", "Curita", R.drawable.ic_archive, Color(0xFFE8B983)),
    MemoryPicture("🩺", "Estetoscopio", R.drawable.ic_shield, Color(0xFFB49FE7)),
    MemoryPicture("🏥", "Hospital", R.drawable.ic_box, Color(0xFF91C9AE)),
)

private fun memoryTime(ms: Long): String =
    String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60_000, ms / 1000 % 60, ms % 1000)

private fun recordDate(instant: Instant?): String =
    instant?.atZone(ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm:ss", Locale.forLanguageTag("es")))
        ?: "Fecha no disponible"

@Composable
internal fun MemoryGameScreen(session: MemoryGameSession?) {
    ScreenTitle("Reto de memoria")
    if (session == null) {
        Text("El juego no está disponible en esta sesión.", color = Slate)
        return
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(session) { session.refresh() }
    DisposableEffect(session) { onDispose { session.abandon() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.abandon() }

    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(session.phase) {
        while (session.active) {
            now = SystemClock.elapsedRealtime()
            delay(50)
        }
    }
    val preview = ((session.previewEnds - now).coerceAtLeast(0) + 999) / 1000
    val elapsed = when (session.phase) {
        MemoryPhase.Playing -> (now - session.started).coerceAtLeast(0)
        MemoryPhase.Finished -> session.result
        else -> 0L
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(BrandingRuntime.settings.glassGradient))
            .border(1.dp, Teal.copy(alpha = .25f), shape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconDisc(R.drawable.ic_memory, size = 44)
            Column(Modifier.weight(1f)) {
                Text("Encuentra las parejas", color = Ink, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("6 parejas · 8 segundos para observar", color = Slate, fontSize = 12.sp)
            }
        }
        when (session.phase) {
            MemoryPhase.Idle -> {
                Text("Memoriza las posiciones y encuentra todas las parejas en el menor tiempo posible.", color = Ink, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    memoryPictures.take(3).forEach { picture ->
                        Box(Modifier.weight(1f).height(64.dp).background(AppSurface, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center) { MemoryArt(picture, 33) }
                    }
                }
                OutlinedTextField(
                    value = session.alias, onValueChange = session::editAlias,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Alias para la clasificación") },
                    placeholder = { Text("Ej. Estrella") },
                    shape = RoundedCornerShape(14.dp),
                    supportingText = { Text("Será visible para otros jugadores. No uses datos personales.") },
                )
                ActionButton("Empezar partida", enabled = session.validAlias && !session.saving) {
                    focus.clearFocus()
                    keyboard?.hide()
                    session.start()
                }
            }
            MemoryPhase.Preview, MemoryPhase.Playing -> {
                val isPreview = session.phase == MemoryPhase.Preview
                Text(if (isPreview) "¡Memoriza las cartas!" else "¡Encuentra las parejas!",
                    color = Teal, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameMetric(if (isPreview) "Se ocultan en" else "Cronómetro",
                        if (isPreview) "${preview.coerceIn(0, 8)} s" else memoryTime(elapsed).dropLast(2), Modifier.weight(1.5f))
                    GameMetric("Parejas", "${session.matched.size / 2}/6", Modifier.weight(1f))
                    GameMetric("Intentos", session.attempts.toString(), Modifier.weight(1f))
                }
                if (isPreview) {
                    LinearProgressIndicator(
                        progress = { ((session.previewEnds - now) / 8000f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        color = Teal, trackColor = Mint,
                    )
                }
                session.deck.indices.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { index ->
                            val matched = index in session.matched
                            val visible = isPreview || matched || index in session.revealed
                            MemoryCard(
                                picture = memoryPictures[session.deck[index]],
                                visible = visible, matched = matched, index = index,
                                enabled = !isPreview && !matched && session.revealed.size < 2 && index !in session.revealed,
                                modifier = Modifier.weight(1f),
                            ) { session.choose(index) }
                        }
                    }
                }
                TextButton(onClick = session::abandon, modifier = Modifier.align(Alignment.End)) { Text("Salir de la partida") }
            }
            MemoryPhase.Finished -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    IconDisc(R.drawable.ic_check, size = 58)
                }
                Text("¡Encontraste todas las parejas!", color = Ink, fontWeight = FontWeight.Bold,
                    fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(memoryTime(session.result), color = Teal, fontSize = 36.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text("${session.attempts} intentos · 6 parejas completadas", color = Slate,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (session.saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Guardando tu tiempo...", color = Slate)
                } else if (session.saveError) {
                    Text("No se pudo guardar tu tiempo. Puedes volver a intentarlo.", color = Coral)
                    OutlinedButton(onClick = session::save, modifier = Modifier.fillMaxWidth()) { Text("Reintentar guardar") }
                } else if (session.saved) {
                    Text("Resultado guardado en la clasificación.", color = Teal, fontWeight = FontWeight.Medium)
                }
                ActionButton("Nueva partida", enabled = !session.saving) { session.newRound() }
            }
        }
    }
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("Clasificación")
                    Text("Mejores tiempos de los pacientes", color = Slate, fontSize = 12.sp)
                }
                IconButton(onClick = session::refresh, enabled = !session.loading && !session.saving) {
                    Glyph(R.drawable.ic_refresh, Teal, 20, "Actualizar clasificación")
                }
            }
            session.best?.let {
                Row(Modifier.fillMaxWidth().background(Mint, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tu récord · #${it.position}", color = Teal, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(recordDate(it.achievedAt), color = Slate, fontSize = 11.sp)
                    }
                    Text(memoryTime(it.millis), color = Teal, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (session.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (session.rankingError) Text("No se pudo cargar la clasificación. Pulsa actualizar para reintentar.", color = Coral, fontSize = 13.sp)
            if (session.ranks.isEmpty() && !session.loading && !session.rankingError) {
                Text("Todavía no hay récords. ¡Sé el primero!", color = Slate, fontSize = 14.sp)
            }
            val rankingScroll = rememberScrollState()
            val scrollbarColor = Teal
            Column(
                Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    .drawWithContent {
                        drawContent()
                        val max = rankingScroll.maxValue
                        if (max in 1 until Int.MAX_VALUE) {
                            val width = 4.dp.toPx()
                            val thumb = (size.height * size.height / (size.height + max))
                                .coerceIn(minOf(24.dp.toPx(), size.height), size.height)
                            val x = size.width - width
                            drawRoundRect(scrollbarColor.copy(alpha = .15f),
                                topLeft = Offset(x, 0f), size = Size(width, size.height),
                                cornerRadius = CornerRadius(width / 2))
                            drawRoundRect(scrollbarColor.copy(alpha = .75f),
                                topLeft = Offset(x, (size.height - thumb) * rankingScroll.value / max),
                                size = Size(width, thumb), cornerRadius = CornerRadius(width / 2))
                        }
                    }
                    .verticalScroll(rankingScroll)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                session.ranks.forEach { rank ->
                    Row(Modifier.fillMaxWidth().background(if (rank.mine) Mint else Color.Transparent, RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(33.dp).background(if (rank.position == 1) Teal else Mint, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(rank.position.toString(), color = if (rank.position == 1) OnAccent else Teal,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(rank.alias, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(recordDate(rank.achievedAt), color = Slate, fontSize = 11.sp)
                            if (rank.mine) Text("Tú", color = Slate, fontSize = 11.sp)
                        }
                        Text(memoryTime(rank.millis), color = Teal, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    Text("Actividad recreativa de atención y memoria.", color = Slate, fontSize = 12.sp)
}

@Composable
private fun GameMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(AppSurface.copy(alpha = .9f), RoundedCornerShape(12.dp)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Slate, fontSize = 10.sp, maxLines = 1)
        Text(value, color = Teal, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun MemoryArt(picture: MemoryPicture, size: Int) {
    val supported = remember(picture.emoji) { Paint().hasGlyph(picture.emoji) }
    if (supported) Text(picture.emoji, fontSize = size.sp)
    else Glyph(picture.fallback, Teal, size, picture.label)
}

@Composable
private fun MemoryCard(
    picture: MemoryPicture, visible: Boolean, matched: Boolean,
    index: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val color by animateColorAsState(
        if (matched) Mint else if (visible) AppSurfaceRaised else Teal, label = "Carta"
    )
    Box(modifier.aspectRatio(.88f).clip(shape).background(color)
        .border(1.dp, if (matched) Teal else if (visible) picture.color else Teal, shape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = if (visible) "Carta ${index + 1}: ${picture.label}${if (matched) ", encontrada" else ""}" else "Carta ${index + 1}, oculta" },
        contentAlignment = Alignment.Center) {
        if (visible) {
            MemoryArt(picture, 30)
            if (matched) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp).background(Teal, CircleShape),
                contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_check, OnAccent, 10) }
        } else {
            Box(Modifier.size(35.dp).border(1.dp, OnAccent.copy(alpha = .55f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                Text("?", color = OnAccent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
