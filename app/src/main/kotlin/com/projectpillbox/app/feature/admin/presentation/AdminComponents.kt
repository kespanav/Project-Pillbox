package com.projectpillbox.app.feature.admin.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.projectpillbox.app.feature.profile.AvatarImage
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import com.projectpillbox.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.IsDark
import com.projectpillbox.app.feature.auth.presentation.AppSurfaceRaised
import com.projectpillbox.app.core.preferences.brandingPalettes
import androidx.annotation.DrawableRes
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Coral: Color get() = if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
    Color(0xFFFF8493) else Color(0xFFB13E4F)
internal val Mint: Color get() = com.projectpillbox.app.core.preferences.BrandingRuntime.settings.accentSoft
internal val Rose: Color get() = if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
    Color(0xFF3C242B) else Color(0xFFFFE9ED)
internal val SoftWhite: Color get() = if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
    Color(0xFF1A1D22) else Color.White.copy(.79f)
internal val DividerTint: Color get() = if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
    Color(0xFF30363D) else Color(0x1F3F7883)

@Composable
internal fun Glyph(@DrawableRes res: Int, color: Color = Teal, size: Int = 21, description: String? = null) {
    Icon(painterResource(res), description, Modifier.size(size.dp), tint = color)
}

@Composable
internal fun IconDisc(@DrawableRes icon: Int, tint: Color = Teal, fill: Color = Mint, size: Int = 40) {
    Box(Modifier.size(size.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Glyph(icon, tint, size / 2)
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
                listOf(Color(0xFF17191E), Color(0xFF101216)) else listOf(Color.White.copy(.95f), Color.White.copy(.69f))))
            .border(1.3.dp, if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
                Color(0xFF292D34) else Color.White, shape),
        content = content,
    )
}

private val avatarHttpClient by lazy { OkHttpClient.Builder().followRedirects(false).build() }

@Composable
internal fun Avatar(account: Account, diameter: Int = 42, own: Boolean = false) {
    val local = if (own) LocalAccountProfile.current.photo else null
    val photo = key(account.avatarUrl, account.id) {
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
            val url = account.avatarUrl?.toHttpUrlOrNull() ?: return@produceState
            val origin = BuildConfig.SUPABASE_URL.toHttpUrlOrNull() ?: return@produceState
            val path = "/storage/v1/object/sign/avatars/${account.id}/profile-"
            if (url.scheme != "https" || url.host != origin.host || url.port != origin.port ||
                !url.encodedPath.startsWith(path) || url.pathSegments.size != 7) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    avatarHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        check(response.isSuccessful)
                        val buffer = response.body.source()
                        check(!buffer.request(1_000_001))
                        AvatarImage.decode(buffer.readByteArray()).asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }.value
    val image = local ?: photo
    val palette = when (account.id.hashCode().ushr(1) % 4) {
        0 -> Color(0xFFEDE7FF) to Color(0xFF66509A)
        1 -> Color(0xFFFFEADD) to Color(0xFFA34F22)
        2 -> Color(0xFFDDEFFD) to Color(0xFF2F6392)
        else -> Mint to Teal
    }
    val admin = account.role == "admin"
    Box(
        Modifier.size(diameter.dp).background(if (admin) Mint else palette.first, CircleShape)
            .border(1.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) Image(image, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else Text(account.initials, color = if (admin) Teal else palette.second,
            fontSize = (diameter * .36f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
internal fun Status(blocked: Boolean?) {
    val tint = when (blocked) { true -> Coral; false -> Teal; null -> Slate }
    Row(
        Modifier.background(tint.copy(.09f), RoundedCornerShape(20.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(when (blocked) { true -> "Bloqueado"; false -> "Habilitado"; null -> "Sin estado" },
            color = tint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun PaletteOptions(selectedId: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        brandingPalettes.chunked(2).forEach { rowPalettes ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowPalettes.forEach { palette ->
                    val selected = selectedId == palette.id
                    val accent = if (IsDark) palette.darkPrimary else palette.primary
                    val soft = if (IsDark) palette.darkSoft else palette.soft
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                            .background(if (selected) soft else AppSurfaceRaised)
                            .border(if (selected) 1.5.dp else 1.dp,
                                if (selected) accent.copy(alpha = .75f) else if (IsDark) Color(0xFF343A42) else Color.White,
                                RoundedCornerShape(19.dp))
                            .clickable { onSelect(palette.id) }.padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(25.dp).background(accent, CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(25.dp).background(soft, CircleShape)
                                .border(1.dp, accent.copy(alpha = .3f), CircleShape))
                            Spacer(Modifier.weight(1f))
                            if (selected) Box(Modifier.size(25.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                                Glyph(R.drawable.ic_check, if (IsDark) Color(0xFF07110F) else Color.White, 16)
                            }
                        }
                        Text(palette.name, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(if (selected) "Aplicado" else "Vista previa", color = Slate, fontSize = 11.sp)
                    }
                }
                if (rowPalettes.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

internal fun lastAccess(instant: Instant?): String {
    if (instant == null) return "Sin accesos registrados"
    val local = instant.atZone(ZoneId.systemDefault())
    val time = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (local.toLocalDate()) {
        LocalDate.now() -> "Hoy, $time"
        LocalDate.now().minusDays(1) -> "Ayer, $time"
        else -> local.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es")))
    }
}

@Composable
internal fun UserRow(user: Account, showStatus: Boolean, own: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Avatar(user, own = own)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(user.label, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (showStatus) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(roleLabel(user.role),
                        modifier = Modifier.align(Alignment.CenterVertically), color = Slate, fontSize = 13.sp)
                    Status(user.blocked)
                }
            } else {
                Text(lastAccess(user.lastLogin), color = Slate, fontSize = 13.sp)
            }
        }
        Glyph(R.drawable.ic_next, Slate, 16)
    }
}

@Composable
internal fun ScreenTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontSize = 26.sp, lineHeight = 31.sp, letterSpacing = (-.7).sp,
        fontWeight = FontWeight.Bold, color = Ink)
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-.25).sp)
}

@Composable
internal fun ActionButton(
    label: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(17.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (danger) Coral else Teal)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
internal fun Message(text: String, problem: Boolean, dismiss: () -> Unit) {
    val tint = if (problem) Coral else Teal
    Row(
        Modifier.fillMaxWidth().background(if (problem) Rose else Mint, RoundedCornerShape(16.dp))
            .padding(start = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, modifier = Modifier.weight(1f).padding(vertical = 10.dp), color = tint,
            fontSize = 14.sp, lineHeight = 19.sp)
        IconButton(onClick = dismiss) { Glyph(R.drawable.ic_close, tint, 18, "Descartar aviso") }
    }
}

@Composable
internal fun AdminField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder, color = Slate) },
        singleLine = true, enabled = enabled, shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SoftWhite, unfocusedContainerColor = SoftWhite,
            unfocusedBorderColor = if (com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode)
                Color(0xFF40464F) else Color(0xFFBAD1D7), unfocusedLabelColor = Slate,
        ),
    )
}
