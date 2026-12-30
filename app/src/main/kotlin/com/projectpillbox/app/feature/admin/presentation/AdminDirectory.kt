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
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.IsDark
import com.projectpillbox.app.feature.auth.presentation.AppSurfaceRaised
import com.projectpillbox.app.feature.auth.presentation.OnAccent
import com.projectpillbox.app.core.preferences.BrandingRuntime
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup

@Composable
internal fun Overview(state: AdminState, send: Dispatch) {
    val recent = remember(state.users) {
        state.users.filter { it.lastLogin != null }.sortedByDescending { it.lastLogin }.take(3)
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.ic_shield, Teal, 16)
            Text("ADMINISTRACIÓN", Modifier.padding(start = 5.dp), color = Teal,
                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        }
        Spacer(Modifier.height(5.dp))
        ScreenTitle("Panel de control")
        Spacer(Modifier.height(17.dp))
        Summary(state)
        Spacer(Modifier.height(15.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Shortcut("Crear usuario", R.drawable.ic_add_user, true, Modifier.weight(1f)) {
                send(AdminEvent.Begin(Action.Create))
            }
            Shortcut("Bloqueados", R.drawable.ic_lock, false, Modifier.weight(1f)) {
                send(AdminEvent.Navigate(Tab.Users, UserFilter.Blocked))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween) {
            SectionTitle("Últimos accesos")
            TextButton(onClick = { send(AdminEvent.Navigate(Tab.Users)) }) {
                Text("Ver todos", fontWeight = FontWeight.SemiBold)
                Glyph(R.drawable.ic_next, size = 16)
            }
        }
        Spacer(Modifier.height(3.dp))
        Panel {
            if (recent.isEmpty()) {
                Text("Todavía no hay accesos registrados.", Modifier.padding(20.dp), color = Slate)
            }
            recent.forEachIndexed { index, user ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = DividerTint)
                UserRow(user, false, own = user.id == state.actorId) { send(AdminEvent.Select(user.id)) }
            }
        }
        if (state.nextPage != null) MoreUsers(send)
    }
}

@Composable
private fun Summary(state: AdminState) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(BrandingRuntime.settings.glassGradient))
            .border(1.5.dp, if (IsDark) Color(0xFF2B3037) else Color.White, shape),
    ) {
        AdminShield(Modifier.width(136.dp).height(142.dp).align(Alignment.TopEnd).padding(end = 9.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.fillMaxWidth(.61f).padding(start = 4.dp, top = 3.dp)) {
                Text(if (state.nextPage == null) "Total de usuarios" else "Cuentas cargadas",
                    color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(state.users.size.toString(), fontSize = 50.sp, color = Teal, fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.6).sp, lineHeight = 57.sp)
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().background(if (IsDark) AppSurfaceRaised else BrandingRuntime.settings.palette.soft.copy(alpha = .78f), RoundedCornerShape(16.dp))
                    .border(1.dp, SoftWhite, RoundedCornerShape(16.dp)).padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Metric("Habilitados", state.users.count { it.blocked == false }, Teal)
                VerticalDivider(Modifier.height(22.dp), color = Color(0x33257981))
                Metric("Bloqueados", state.users.count { it.blocked == true }, Coral)
            }
            if (state.users.any { it.blocked == null }) {
                Text("Sin estado: ${state.users.count { it.blocked == null }}", Modifier.padding(top = 8.dp),
                    color = Slate, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun RowScope.Metric(name: String, value: Int, tone: Color) {
    Row(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(tone, CircleShape))
        Text(value.toString(), Modifier.padding(horizontal = 6.dp), fontSize = 17.sp,
            color = Ink, fontWeight = FontWeight.Bold)
        Text(name, color = Ink, fontSize = 12.sp)
    }
}

@Composable
private fun Shortcut(label: String, icon: Int, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val background = if (primary) Brush.linearGradient(listOf(Teal, Teal.copy(alpha = .8f)))
        else Brush.linearGradient(if (IsDark) listOf(AppSurfaceRaised, AppSurfaceRaised) else listOf(Color.White, SoftWhite))
    Row(modifier.heightIn(min = 58.dp).clip(shape).background(background)
        .border(1.dp, SoftWhite, shape).clickable(onClick = onClick).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Glyph(icon, if (primary) OnAccent else Teal, 20)
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 14.sp, color = if (primary) OnAccent else Ink, fontWeight = FontWeight.SemiBold)
    }
}

internal fun LazyListScope.directory(state: AdminState, send: Dispatch) {
    val rows = state.filtered
    item(key = "search") {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Usuarios", Modifier.weight(1f))
                Button(
                    onClick = { send(AdminEvent.Begin(Action.Create)) },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Glyph(R.drawable.ic_plus, OnAccent, 18)
                    Spacer(Modifier.width(5.dp))
                    Text("Nuevo", fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedTextField(
                state.query, { send(AdminEvent.Search(it)) }, Modifier.fillMaxWidth(),
                singleLine = true, shape = RoundedCornerShape(18.dp),
                leadingIcon = { Glyph(R.drawable.ic_search, Slate) },
                placeholder = { Text("Buscar por correo o ID", color = Slate, fontSize = 15.sp) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) IconButton(onClick = { send(AdminEvent.Search("")) }) {
                        Glyph(R.drawable.ic_close, Slate, 18, "Limpiar búsqueda")
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = SoftWhite, focusedContainerColor = AppSurfaceRaised,
                    unfocusedBorderColor = if (IsDark) Color(0xFF343A42) else Color.White,
                ),
            )
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                UserFilter.entries.forEach { filter ->
                    val selected = state.filter == filter
                    val label = when (filter) {
                        UserFilter.All -> "Todos"
                        UserFilter.Enabled -> "Habilitados"
                        UserFilter.Blocked -> "Bloqueados"
                    }
                    Box(Modifier.clip(RoundedCornerShape(30.dp)).background(if (selected) Teal else SoftWhite)
                        .selectable(selected) { send(AdminEvent.Filter(filter)) }
                        .padding(horizontal = 11.dp, vertical = 11.dp)) {
                        Text(label, color = if (selected) OnAccent else Slate,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text("Filtrar por rol", color = Slate, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RoleFilter.entries.forEach { role ->
                    val selected = state.roleFilter == role
                    Box(Modifier.clip(RoundedCornerShape(30.dp)).background(if (selected) Teal else SoftWhite)
                        .selectable(selected) { send(AdminEvent.FilterRole(role)) }
                        .padding(horizontal = 11.dp, vertical = 11.dp)) {
                        Text(role.label, color = if (selected) OnAccent else Slate,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val count = if (rows.size == 1) "1 cuenta" else "${rows.size} cuentas"
            Text(if (state.nextPage != null) "$count entre las cargadas" else count,
                color = Slate, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
    if (rows.isEmpty()) {
        item {
            Panel {
                Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconDisc(R.drawable.ic_people)
                    Spacer(Modifier.height(10.dp))
                    Text("Sin coincidencias", color = Ink, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { send(AdminEvent.Navigate(Tab.Users)) }) { Text("Limpiar filtros") }
                }
            }
        }
    }
    items(rows, key = { it.id }) { user ->
        Panel { UserRow(user, true, own = user.id == state.actorId) { send(AdminEvent.Select(user.id)) } }
    }
    if (state.nextPage != null) item { MoreUsers(send) }
}

@Composable
private fun MoreUsers(send: Dispatch) {
    TextButton(onClick = { send(AdminEvent.LoadMore) }, modifier = Modifier.fillMaxWidth()) {
        Text("Cargar más usuarios")
    }
}
