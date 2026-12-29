package com.projectpillbox.app.feature.profile.presentation

import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.presentation.*
import com.projectpillbox.app.feature.auth.presentation.GlassBackdrop
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.profile.*

internal data class AccountProfile(
    val name: String? = null,
    val photo: ImageBitmap? = null,
    val open: () -> Unit = {},
)

internal val LocalAccountProfile = compositionLocalOf { AccountProfile() }

@Composable
internal fun ProfileAvatar(name: String, photo: ImageBitmap?, size: Int) {
    val letters = name.substringBefore('@').split(' ', '.', '_', '-').filter { it.isNotBlank() }
        .take(2).joinToString("") { it.first().uppercase() }
    val ring = if (size >= 60) 3.dp else 1.5.dp
    Box(Modifier.size(size.dp).clip(CircleShape)
        .background(Brush.linearGradient(listOf(Color(0xFFE4FEF9), Color(0xFF9CE7E4))))
        .border(ring, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        when {
            photo != null -> Image(photo, "Foto de perfil", Modifier.fillMaxSize().padding(ring).clip(CircleShape),
                contentScale = ContentScale.Crop)
            letters.isNotBlank() -> Text(letters, fontWeight = FontWeight.Bold, fontSize = (size * .37f).sp,
                maxLines = 1, color = Teal)
            else -> Glyph(R.drawable.ic_user, Teal, size / 2)
        }
    }
}

@Composable
internal fun MyProfileLink(enabled: Boolean = true) {
    val account = LocalAccountProfile.current
    Panel(Modifier.clip(RoundedCornerShape(24.dp)).clickable(enabled = enabled, onClick = account.open)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconDisc(R.drawable.ic_edit)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Mi perfil", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Foto y datos personales", color = Slate, fontSize = 14.sp)
            }
            Glyph(R.drawable.ic_next, Teal, 17)
        }
    }
}
