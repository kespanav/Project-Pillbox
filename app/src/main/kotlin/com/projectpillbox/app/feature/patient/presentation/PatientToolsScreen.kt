package com.projectpillbox.app.feature.patient.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.feature.admin.presentation.ActionButton
import com.projectpillbox.app.feature.admin.presentation.AdminField
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.Glyph
import com.projectpillbox.app.feature.admin.presentation.IconDisc
import com.projectpillbox.app.feature.admin.presentation.Mint
import com.projectpillbox.app.feature.admin.presentation.Panel
import com.projectpillbox.app.feature.admin.presentation.ScreenTitle
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.R
import java.time.*

@Composable
internal fun Scanner(s: PatientState, phone: PhoneTools, send: Send) {
    var name by remember(phone.readout) { mutableStateOf(phone.readout.lineSequence().firstOrNull().orEmpty()) }
    Panel {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().height(134.dp).background(Brush.linearGradient(
                com.projectpillbox.app.core.preferences.BrandingRuntime.settings.glassGradient), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center) {
                if (phone.scanning) CircularProgressIndicator()
                else Glyph(R.drawable.ic_scan, Teal, 78)
            }
            SectionTitle("Lee la etiqueta")
            Text("Enfoca el nombre y la concentración del envase con buena luz. El texto se procesa en este teléfono.",
                color = Slate, textAlign = TextAlign.Center, lineHeight = 20.sp, fontSize = 14.sp)
            Button(onClick = phone.camera, enabled = !phone.scanning, shape = RoundedCornerShape(17.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Glyph(R.drawable.ic_camera, OnAccent, 21)
                Text("Tomar foto", Modifier.padding(start = 9.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = phone.gallery, modifier = Modifier.fillMaxWidth(), enabled = !phone.scanning) {
                Text("Elegir foto")
            }
        }
    }
    Text("Una foto no confirma la identidad de una pastilla ni si debes tomarla. Verifica siempre la etiqueta y la receta.",
        color = Ink, fontSize = 14.sp, lineHeight = 20.sp)
    phone.scanError?.let { Text(it, color = Coral) }
    if (phone.readout.isNotBlank()) {
        val matches = s.box.matches(phone.readout)
        SectionTitle("Posibles coincidencias")
        if (matches.isEmpty()) Text("No se encontró un nombre de tu botiquín en el texto.", color = Slate)
        matches.forEach { med ->
            Panel(Modifier.clickable { send(PatientEvent.Detail(med.id)) }) {
                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconDisc(R.drawable.ic_pill)
                    Text(med.title, Modifier.weight(1f).padding(horizontal = 10.dp), color = Ink)
                    Glyph(R.drawable.ic_next)
                }
            }
        }
        SectionTitle("Texto detectado")
        Text(phone.readout, color = Slate, fontSize = 14.sp)
        AdminField("Revisa el nombre", name, { name = it })
        ActionButton("Usar en nuevo medicamento", name.isNotBlank()) { send(PatientEvent.Edit(scanned = name.trim())) }
    }
}

