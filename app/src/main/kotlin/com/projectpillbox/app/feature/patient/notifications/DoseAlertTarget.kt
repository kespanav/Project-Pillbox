package com.projectpillbox.app.feature.patient.notifications

import android.content.Intent
import java.time.Instant

internal data class DoseAlertTarget(val owner: String, val scheduleId: String, val at: Instant) {
    companion object {
        const val action = "com.projectpillbox.app.CONFIRM_DOSE"
        fun from(intent: Intent?): DoseAlertTarget? {
            if (intent?.action != action) return null
            val owner = intent.getStringExtra("owner") ?: return null
            val schedule = intent.getStringExtra("schedule") ?: return null
            val millis = intent.getLongExtra("dose_at", -1)
            return if (millis > 0) DoseAlertTarget(owner, schedule, Instant.ofEpochMilli(millis)) else null
        }
    }
}
