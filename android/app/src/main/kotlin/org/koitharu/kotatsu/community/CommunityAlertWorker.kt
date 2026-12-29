package org.koitharu.kotatsu.community

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.checkNotificationPermission
import org.koitharu.kotatsu.settings.SettingsActivity

internal fun List<JSONObject>.unreadChats() = filter {
    it.optInt("unread") > 0 && it.str("state") in setOf("accepted", "request")
}

internal fun newAlertIds(previous: Set<String>, unread: Set<String>) = unread - previous

@Keep
class CommunityAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private const val WORK = "community_alerts_v1"
        private const val DM = "community_dm"
        private const val ACTIVITY = "community_activity"
        private fun prefs(context: Context) = context.getSharedPreferences(WORK, Context.MODE_PRIVATE)
        internal fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)

        internal fun enable(context: Context, enabled: Boolean) {
            val app = context.applicationContext
            val manager = WorkManager.getInstance(app)
            prefs(app).edit().putBoolean("enabled", enabled).apply()
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<CommunityAlertWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                manager.cancelUniqueWork(WORK)
                prefs(app).edit().clear().apply()
                val notifications = app.getSystemService(NotificationManager::class.java)
                notifications?.cancel(DM, 1)
                notifications?.cancel(ACTIVITY, 1)
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext
        if (!enabled(app) || !app.checkNotificationPermission(null)) return@withContext Result.success()
        val session = CommunityPrefs.loadSession(app) ?: return@withContext Result.success()
        val client = CommunityClient(session.server, session.token)
        try {
            val inbox = JSONObject(client.request("forum/profile/inbox")).rows().unreadChats()
            if (CommunityPrefs.loadSession(app) != session) return@withContext Result.success()
            val requests = inbox.all { it.str("state") == "request" }
            deliver(DM, inbox.map { it.optLong("latest").toString() }.toSet(), inbox.sumOf { it.optInt("unread") },
                if (requests) "Message requests" else "Direct messages", if (requests) "Requests" else "Messages")
            val alerts = JSONObject(client.request("forum/notifications")).rows().filter { it.optInt("seen") == 0 }
            if (CommunityPrefs.loadSession(app) != session) return@withContext Result.success()
            deliver(ACTIVITY, alerts.map { "${it.str("kind")}:${it.optLong("id")}:${it.str("event")}" }.toSet(),
                alerts.size, "Community activity", "Notifications")
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            // Leave the last successful snapshot intact. The next periodic check retries.
        }
        Result.success()
    }

    @SuppressLint("MissingPermission")
    private fun deliver(channel: String, ids: Set<String>, count: Int, title: String, page: String) {
        val app = applicationContext
        if (!enabled(app) || !app.checkNotificationPermission(channel)) return
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(channel, title, NotificationManager.IMPORTANCE_DEFAULT))
        val settings = prefs(app)
        val previous = settings.getStringSet(channel, emptySet()).orEmpty()
        if (ids.isEmpty()) manager.cancel(channel, 1)
        else if (newAlertIds(previous, ids).isNotEmpty()) {
            val intent = Intent(app, SettingsActivity::class.java).setAction(PROFILE_ACTION).putExtra("page", page)
            val tap = PendingIntent.getActivity(app, if (channel == DM) 9101 else 9102, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notice = NotificationCompat.Builder(app, channel)
                .setContentTitle(title).setContentText("$count unread").setNumber(count)
                .setSmallIcon(R.drawable.ic_notification).setContentIntent(tap).setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
            manager.notify(channel, 1, notice)
        }
        settings.edit().putStringSet(channel, ids).apply()
    }
}
