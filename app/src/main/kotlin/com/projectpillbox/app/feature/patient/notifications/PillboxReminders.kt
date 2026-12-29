package com.projectpillbox.app.feature.patient.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.projectpillbox.app.MainActivity
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.patient.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.*

@Serializable
internal data class ScheduledAlert(
    val id: String,
    val sound: Boolean,
    val time: String,
    val days: Set<Int>,
    val zone: String,
    val start: String,
    val end: String?,
    val minutes: Int,
    val completedDays: Set<Long>,
    val nextDose: Long? = null,
) {
    val trigger get() = nextDose?.minus(minutes * 60_000L)

    fun reschedule(after: Long): ScheduledAlert {
        val rule = ReminderTime(LocalTime.parse(time), days, ZoneId.of(zone), LocalDate.parse(start),
            end?.let(LocalDate::parse), minutes)
        return copy(nextDose = rule.next(Instant.ofEpochMilli(after),
            completedDays.map(LocalDate::ofEpochDay).toSet())?.toEpochMilli())
    }

    fun canDeliver(now: Long): Boolean {
        val at = nextDose ?: return false
        return now >= requireNotNull(trigger) && now <= if (minutes > 0) at else at + 3_600_000L
    }
}

@Serializable
private data class AlertSchedule(val owner: String, val alerts: List<ScheduledAlert>)

internal object PillboxReminders {
    private const val channel = "pillbox_doses"
    const val alarmChannel = "pillbox_sound_alarms"
    private const val scheduleKey = "alarm_schedule"
    internal const val fire = "com.projectpillbox.app.DOSE_ALERT"

    private fun store(context: Context) = context.getSharedPreferences("pillbox_alerts", Context.MODE_PRIVATE)
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun load(context: Context): AlertSchedule? = store(context).getString(scheduleKey, null)?.let {
        runCatching { Json.decodeFromString<AlertSchedule>(it) }.getOrNull()
    }

    fun exact(context: Context) = Build.VERSION.SDK_INT < 31 || alarms(context).canScheduleExactAlarms()

    fun permitted(context: Context, sound: Boolean = false): Boolean =
        manager(context).areNotificationsEnabled() &&
            manager(context).getNotificationChannel(if (sound) alarmChannel else channel)?.importance !=
                NotificationManager.IMPORTANCE_NONE &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED)

    fun soundEnabled(context: Context): Boolean =
        permitted(context, true) && (manager(context).getNotificationChannel(alarmChannel)?.let { it.sound != null } ?: true)

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, DoseAlarmReceiver::class.java).setAction(fire),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun clearOtherAccount(context: Context, owner: String) {
        if (load(context)?.owner?.let { it != owner } == true) clear(context)
        if (CareNotifications.owner(context)?.let { it != owner } == true) CareNotifications.stop(context)
    }

    fun clear(context: Context) {
        CareNotifications.stop(context)
        val prefs = store(context)
        val oldBatch = prefs.getString("batch", null)
        prefs.edit { remove(scheduleKey); remove("batch") }
        alarms(context).cancel(pending(context))
        if (oldBatch != null) WorkManager.getInstance(context).cancelAllWorkByTag(oldBatch)
        manager(context).cancelAll()
    }

    fun sync(context: Context, userId: String, box: Pillbox) {
        if (userId.isBlank()) return
        clearOtherAccount(context, userId)
        val prior = load(context)?.alerts.orEmpty().associateBy { it.id }
        store(context).getString("batch", null)?.let { batch ->
            WorkManager.getInstance(context).cancelAllWorkByTag(batch)
            store(context).edit { remove("batch") }
        }
        ensureChannels(context)
        val now = System.currentTimeMillis()
        val active = box.active.map { it.id }.toSet()
        val bySchedule = box.logs.filter { it.status != DoseStatus.Pending }.groupBy { it.scheduleId }
        val alerts = box.schedules.filter { it.medicineId in active }.flatMap { slot ->
            val today = Instant.ofEpochMilli(now).atZone(slot.zone).toLocalDate()
            val completed = bySchedule[slot.id].orEmpty().map { it.at.atZone(slot.zone).toLocalDate() }
                .filter { it >= today.minusDays(1) }.map(LocalDate::toEpochDay).toSet()
            fun rule(minutes: Int, sound: Boolean): ScheduledAlert {
                val item = ScheduledAlert("${slot.id}:$minutes:$sound", sound, slot.time.toString(),
                    slot.days, slot.zone.id, slot.start.toString(), slot.end?.toString(), minutes, completed)
                val saved = prior[item.id]
                return if (saved != null && saved.copy(nextDose = null) == item &&
                    (saved.trigger?.let { it > now } == true || saved.canDeliver(now))) saved
                else item.reschedule(now)
            }
            slot.reminders.map { rule(it, false) } + listOfNotNull(if (slot.soundAlarm) rule(0, true) else null)
        }
        // Se conservan las reglas aunque falte algún permiso. El usuario puede otorgarlo después.
        save(context, AlertSchedule(userId, alerts))
        arm(context, alerts, now)
    }

    private fun save(context: Context, schedule: AlertSchedule) {
        store(context).edit { putString(scheduleKey, Json.encodeToString(schedule)) }
    }

    private fun arm(context: Context, alerts: List<ScheduledAlert>, now: Long) {
        val intent = pending(context)
        val next = alerts.mapNotNull { it.trigger }.minOrNull()
        if (next == null) {
            alarms(context).cancel(intent)
            return
        }
        val at = maxOf(next, now + 100)
        if (exact(context)) {
            try {
                alarms(context).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
                return
            } catch (_: SecurityException) {
                // El permiso puede cambiar mientras se programa el aviso.
            }
        }
        alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    fun restore(context: Context, clockChanged: Boolean) {
        val schedule = load(context) ?: return
        val now = System.currentTimeMillis()
        val alerts = schedule.alerts.map { alert ->
            if (clockChanged || (alert.trigger?.let { it <= now } == true && !alert.canDeliver(now))) alert.reschedule(now)
            else alert
        }
        save(context, schedule.copy(alerts = alerts))
        arm(context, alerts, now)
    }

    fun deliver(context: Context) {
        val schedule = load(context) ?: return
        val now = System.currentTimeMillis()
        val due = schedule.alerts.filter { it.trigger?.let { at -> at <= now } == true }
        val dueIds = due.mapTo(hashSetOf()) { it.id }
        val next = schedule.alerts.map { if (it.id in dueIds) it.reschedule(now) else it }
        save(context, schedule.copy(alerts = next))
        arm(context, next, now)
        ensureChannels(context)
        val deliverable = due.filter { it.canDeliver(now) && permitted(context, it.sound) }
        // Una toma puede tener ambos avisos. A su hora, una sola notificación con el canal de alarma.
        val sounding = deliverable.filter { it.sound }.map { it.id.substringBefore(':') to it.nextDose }.toSet()
        deliverable.filter { it.sound || (it.id.substringBefore(':') to it.nextDose) !in sounding }
            .forEach { notify(context, schedule.owner, it) }
    }

    private fun ensureChannels(context: Context) {
        val reminders = NotificationChannel(channel, "Recordatorios de tomas", NotificationManager.IMPORTANCE_HIGH)
        val sound = NotificationChannel(alarmChannel, "Alarmas de medicación", NotificationManager.IMPORTANCE_HIGH).apply {
            val tone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            setSound(tone, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
        }
        manager(context).createNotificationChannels(listOf(reminders, sound))
    }

    private fun notify(context: Context, owner: String, alert: ScheduledAlert) {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (alert.minutes == 0) {
            intent.setAction(DoseAlertTarget.action)
                .putExtra("owner", owner).putExtra("schedule", alert.id.substringBefore(':'))
                .putExtra("dose_at", requireNotNull(alert.nextDose))
        }
        val open = PendingIntent.getActivity(context, (owner + alert.id + alert.nextDose).hashCode(),
            intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val date = Instant.ofEpochMilli(requireNotNull(alert.nextDose)).atZone(ZoneId.systemDefault())
        val whenText = if (date.toLocalDate() == LocalDate.now()) "hoy" else date.toLocalDate().label()
        val title = when {
            alert.sound -> "Alarma de medicación"
            alert.minutes > 0 -> "Próxima toma"
            else -> "Recordatorio de Pillbox"
        }
        val note = NotificationCompat.Builder(context, if (alert.sound) alarmChannel else channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(if (alert.minutes == 0) "¿Ya tomaste tu medicamento? Registra tu respuesta."
                else "Toma programada $whenText a las ${date.toLocalTime().clock()}. Revisa tu agenda.")
            .setCategory(if (alert.sound) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open).setAutoCancel(true)
            .apply { if (alert.minutes == 0) addAction(R.drawable.ic_check, "Responder", open) }.build()
        try {
            manager(context).notify(alert.id, 0, note)
        } catch (_: SecurityException) {
            // Android pudo revocar el permiso desde la última comprobación.
        }
    }
}

class DoseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PillboxReminders.fire -> PillboxReminders.deliver(context)
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> PillboxReminders.restore(context, true)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> PillboxReminders.restore(context, false)
        }
    }
}

// Las tareas guardadas por una versión anterior se retiran sin volver a programarse.
class DoseReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
