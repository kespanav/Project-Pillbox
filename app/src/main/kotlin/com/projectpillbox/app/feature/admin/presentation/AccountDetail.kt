package com.projectpillbox.app.feature.admin.presentation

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import com.projectpillbox.app.feature.profile.presentation.ProfileAvatar
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import androidx.compose.foundation.text.selection.SelectionContainer
import com.projectpillbox.app.feature.profile.presentation.MyProfileLink
import androidx.compose.ui.text.style.TextAlign

internal fun Action.title() = when (this) {
    Action.Create -> "Crear usuario"
    Action.Edit -> "Editar perfil"
    Action.Reset -> "Restablecer contraseña"
    Action.Logout -> "Cerrar sesiones"
    Action.Block -> "Bloquear cuenta"
    Action.Unblock -> "Desbloquear cuenta"
    Action.Delete -> "Eliminar cuenta"
}

internal fun Action.icon() = when (this) {
    Action.Create -> R.drawable.ic_add_user
    Action.Edit -> R.drawable.ic_edit
    Action.Reset -> R.drawable.ic_key
    Action.Logout -> R.drawable.ic_phone
    Action.Block -> R.drawable.ic_lock
    Action.Unblock -> R.drawable.ic_unlock
    Action.Delete -> R.drawable.ic_trash
}

internal val Action.dangerous get() = this == Action.Delete || this == Action.Block

@Composable
private fun Identity(user: Account, self: Boolean) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val account = LocalAccountProfile.current
            if (self) ProfileAvatar(account.name.orEmpty().ifBlank { user.label }, account.photo, 68) else Avatar(user, 65)
            Spacer(Modifier.height(11.dp))
            if (self && !account.name.isNullOrBlank()) {
                SectionTitle(account.name)
                Spacer(Modifier.height(4.dp))
                Text(user.label, color = Slate, fontSize = 14.sp, textAlign = TextAlign.Center)
            } else Text(user.label, color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                textAlign = TextAlign.Center, lineHeight = 23.sp)
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(roleLabel(user.role),
                    color = Slate, fontSize = 14.sp)
                Status(user.blocked)
            }
            HorizontalDivider(Modifier.padding(vertical = 11.dp), color = DividerTint)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph(R.drawable.ic_clock, Slate, 17)
                Text(if (user.lastLogin == null) "Sin accesos registrados" else "Último acceso · ${lastAccess(user.lastLogin)}",
                    color = Slate, fontSize = 13.sp)
            }
            if (self) {
                Spacer(Modifier.height(14.dp))
                Text("ID de usuario", color = Slate, fontSize = 12.sp)
                SelectionContainer { Text(user.id, color = Ink, fontSize = 12.sp, textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
internal fun MyAccount(state: AdminState, send: Dispatch) {
    var confirm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Mi cuenta")
        Identity(state.me(), true)
        MyProfileLink(enabled = !state.busy)
        Panel(Modifier.clickable(enabled = !state.busy) { send(AdminEvent.OpenSettings) }) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconDisc(R.drawable.ic_settings)
                Column(Modifier.weight(1f)) {
                    Text("Configuración", fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("Logo, colores y apariencia de Pillbox", color = Slate, fontSize = 14.sp)
                }
                Glyph(R.drawable.ic_next, Slate, 17)
            }
        }
        Panel {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconDisc(R.drawable.ic_shield)
                Column {
                    Text("Acceso de administrador", fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.height(5.dp))
                    Text("Puedes gestionar cuentas de usuario. Los tratamientos y las tomas son privados.",
                        color = Slate, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
        ActionButton("Cerrar sesión", enabled = !state.busy) { confirm = true }
    }
    if (confirm) {
        AlertDialog(
            icon = { Glyph(R.drawable.ic_logout, Teal, 26) },
            onDismissRequest = { confirm = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Saldrás de Pillbox en este dispositivo.") },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
            confirmButton = {
                TextButton(onClick = { confirm = false; send(AdminEvent.SignOut) }) { Text("Cerrar sesión") }
            },
        )
    }
}

@Composable
internal fun AccountDetail(state: AdminState, user: Account, send: Dispatch) {
    val self = user.id == state.actorId
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Identity(user, self)
        if (!user.manageableBy(state.actorId)) {
            Text(when {
                self -> "Esta es tu cuenta. Puedes cerrar tu sesión desde Mi cuenta."
                user.role == "admin" -> "Las cuentas de administrador están protegidas."
                else -> "No se pudo verificar el rol o estado de esta cuenta."
            }, color = Slate, fontSize = 15.sp)
            if (self) ActionButton("Mi cuenta") { send(AdminEvent.Navigate(Tab.Account)) }
        } else {
            SectionTitle("Gestionar cuenta")
            Panel {
                val actions = listOf(Action.Edit, Action.Reset, Action.Logout,
                    if (user.blocked == true) Action.Unblock else Action.Block, Action.Delete)
                actions.forEachIndexed { index, action ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = DividerTint)
                    val available = allowed(action, user, state.actorId)
                    Row(Modifier.fillMaxWidth().clickable(enabled = available && !state.busy) {
                        send(AdminEvent.Begin(action))
                    }.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconDisc(action.icon(), if (action.dangerous) Coral else Teal,
                            if (action.dangerous) Rose else Mint, 38)
                        Column(Modifier.weight(1f)) {
                            Text(action.title(), color = when {
                                !available -> Slate
                                action == Action.Delete -> Coral
                                else -> Ink
                            }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (!available) Text(if (user.email == null) "Falta el correo" else "Desbloquea la cuenta primero",
                                fontSize = 12.sp, color = Slate)
                        }
                        if (available) Glyph(R.drawable.ic_next, Slate, 17)
                    }
                }
            }
            SelectionContainer {
                Text("ID · ${user.id}", color = Slate, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center)
            }
        }
    }
}
