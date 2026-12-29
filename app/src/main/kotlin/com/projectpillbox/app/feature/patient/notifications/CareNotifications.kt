package com.projectpillbox.app.feature.patient.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.projectpillbox.app.MainActivity
import com.projectpillbox.app.PillboxApplication
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.patient.FollowUpRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

internal object CareNotifications {
    private const val work = "pillbox-care-periodic"
    private const val channel = "pillbox_care_alerts"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("pillbox_care", Context.MODE_PRIVATE)
    fun owner(ctx: Context): String? = prefs(ctx).getString("owner", null)

    @Synchronized
    fun start(ctx: Context, owner: String) {
        if (owner.isBlank()) return
        if (this.owner(ctx) != owner) {
            stop(ctx)
            prefs(ctx).edit().putString("owner", owner).apply()
        }
        val request = PeriodicWorkRequestBuilder<CareFollowUpWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(work, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    @Synchronized
    fun stop(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        WorkManager.getInstance(ctx).cancelUniqueWork(work)
        ctx.getSystemService(NotificationManager::class.java).cancel(channel, 1)
    }

    suspend fun check(ctx: Context, client: SupabaseClient, owner: String): Boolean {
        if (this.owner(ctx) != owner || client.auth.currentUserOrNull()?.id != owner) return false
        val alerts = try { FollowUpRepository(client, owner).alerts() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { return false }
        synchronized(this) {
            if (this.owner(ctx) != owner || client.auth.currentUserOrNull()?.id != owner) return false
            val store = prefs(ctx)
            val manager = ctx.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel, "Avisos del cuidador", NotificationManager.IMPORTANCE_HIGH))
            if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE)
                return true
            val seen = store.getStringSet("seen", emptySet()).orEmpty()
            val ids = alerts.map { it.id }.toSet()
            if (ids.isEmpty()) manager.cancel(channel, 1)
            if ((ids - seen).isNotEmpty()) {
                val intent = PendingIntent.getActivity(ctx, 7001, Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val note = NotificationCompat.Builder(ctx, channel)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Aviso del cuidador")
                    .setContentText("Hay tomas que requieren seguimiento. Abre Historial → Cuidador.")
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setContentIntent(intent).setAutoCancel(true).build()
                try { manager.notify(channel, 1, note) }
                catch (_: SecurityException) { return true }
            }
            store.edit().putStringSet("seen", ids).apply()
        }
        return true
    }
}

class CareFollowUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val owner = CareNotifications.owner(applicationContext) ?: return Result.success()
        val client = (applicationContext as PillboxApplication).container.supabase ?: return Result.retry()
        repeat(10) {
            if (CareNotifications.owner(applicationContext) != owner) return Result.success()
            if (client.auth.currentUserOrNull()?.id == owner) {
                return if (CareNotifications.check(applicationContext, client, owner)) Result.success() else Result.retry()
            }
            delay(500)
        }
        return Result.retry()
    }
}
