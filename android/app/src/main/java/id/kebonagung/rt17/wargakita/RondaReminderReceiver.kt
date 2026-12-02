package id.kebonagung.rt17.wargakita

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import org.json.JSONArray
import org.json.JSONObject

class RondaReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (intent?.action == ACTION_DISMISS_LIVE_NOTIF) {
            val notifId = intent.getIntExtra(EXTRA_DISMISS_NOTIF_ID, -1)
            if (notifId > 0) nm.cancel(notifId)
            return
        }

        val title = intent?.getStringExtra("title") ?: "Reminder Ronda RT 17"
        val body = intent?.getStringExtra("body") ?: "Malam ini jadwal ronda malam RT 17 Kebonagung."
        val reqCode = intent?.getIntExtra("req_code", 11001) ?: 11001

        ensureLiveChannel(context, nm)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_calendar", true)
        }
        val pi = PendingIntent.getActivity(
            context,
            reqCode,
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val dismissIntent = Intent(context, RondaReminderReceiver::class.java).apply {
            action = ACTION_DISMISS_LIVE_NOTIF
            putExtra(EXTRA_DISMISS_NOTIF_ID, reqCode)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            reqCode + 20000,
            dismissIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, LIVE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText("Ronda 22:30")
            .setContentIntent(pi)
            .addAction(0, "Tutup", dismissPi)

        try {
            val progressStyle = NotificationCompat.ProgressStyle().apply {
                setProgress(30)
                setProgressTrackerIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                setProgressSegments(
                    listOf(
                        NotificationCompat.ProgressStyle.Segment(30).setColor(Color.parseColor("#0284C7")),
                        NotificationCompat.ProgressStyle.Segment(70).setColor(Color.parseColor("#CBD5E1"))
                    )
                )
            }
            builder.setStyle(progressStyle)
        } catch (_: Exception) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        nm.notify(reqCode, builder.build())
    }

    companion object {
        const val ACTION_DISMISS_LIVE_NOTIF = "id.kebonagung.rt17.wargakita.ACTION_DISMISS_LIVE_NOTIF"
        private const val EXTRA_DISMISS_NOTIF_ID = "dismiss_notif_id"
        private const val LIVE_CHANNEL_ID = "wargakita_live_updates"
        private const val PREFS_NAME = "wk_ronda_reminders"
        private const val KEY_JSON = "ronda_json"
        private const val KEY_CODES = "ronda_req_codes"
        private const val KEY_KEY_TO_RC = "ronda_key_to_rc"
        private const val KEY_NEXT_RC = "ronda_next_rc"
        private const val RC_BASE = 11000
        private const val RC_MAX = 11999
        private val rcLock = Any()

        fun ensureLiveChannel(context: Context, nmArg: NotificationManager? = null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = nmArg ?: (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                val ch = NotificationChannel("wargakita_channel", "Notifikasi WargaKITA", NotificationManager.IMPORTANCE_HIGH)
                nm.createNotificationChannel(ch)
                val liveCh = NotificationChannel(LIVE_CHANNEL_ID, "Live Updates Ronda & Ekspor", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Notifikasi langsung jadwal ronda malam dan progres ekspor dokumen."
                }
                nm.createNotificationChannel(liveCh)
            }
        }

        fun showPromotedLiveNotification(
            context: Context,
            key: String,
            title: String,
            subtitle: String,
            progress: Int,
            badgeText: String
        ) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureLiveChannel(context, nm)
            val pct = progress.coerceIn(0, 100)
            val notifId = 15000 + (kotlin.math.abs(key.hashCode()) % 900)
            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                tapIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val dismissIntent = Intent(context, RondaReminderReceiver::class.java).apply {
                action = ACTION_DISMISS_LIVE_NOTIF
                putExtra(EXTRA_DISMISS_NOTIF_ID, notifId)
            }
            val dismissPi = PendingIntent.getBroadcast(
                context,
                notifId + 20000,
                dismissIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val doneSeg = pct.coerceIn(1, 99)
            val segments = when {
                pct <= 0 -> listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(Color.parseColor("#CBD5E1")))
                pct >= 100 -> listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(Color.parseColor("#16A34A")))
                else -> listOf(
                    NotificationCompat.ProgressStyle.Segment(doneSeg).setColor(Color.parseColor("#0284C7")),
                    NotificationCompat.ProgressStyle.Segment(100 - doneSeg).setColor(Color.parseColor("#CBD5E1"))
                )
            }

            val isCompleted = pct >= 100
            val builder = NotificationCompat.Builder(context, LIVE_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(!isCompleted)
                .setAutoCancel(isCompleted)
                .setOnlyAlertOnce(true)
                .setRequestPromotedOngoing(!isCompleted)
                .setShortCriticalText(badgeText.ifBlank { "$pct%" }.take(14))
                .setContentIntent(pi)
                .addAction(0, "Tutup", dismissPi)

            try {
                val style = NotificationCompat.ProgressStyle().apply {
                    setProgress(pct)
                    setProgressTrackerIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                    setProgressSegments(segments)
                }
                builder.setStyle(style)
            } catch (_: Exception) {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
            }

            nm.notify(notifId, builder.build())
        }

        private fun reqCodeForKey(context: Context, key: String): Int {
            synchronized(rcLock) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val mapObj = try {
                    JSONObject(prefs.getString(KEY_KEY_TO_RC, "{}") ?: "{}")
                } catch (_: Exception) {
                    JSONObject()
                }
                if (mapObj.has(key)) {
                    val existing = mapObj.optInt(key, -1)
                    if (existing in RC_BASE..RC_MAX) return existing
                }
                val used = HashSet<Int>()
                val keysIt = mapObj.keys()
                while (keysIt.hasNext()) {
                    used.add(mapObj.optInt(keysIt.next(), -1))
                }
                var candidate = prefs.getInt(KEY_NEXT_RC, RC_BASE)
                if (candidate !in RC_BASE..RC_MAX) candidate = RC_BASE
                var attempts = 0
                while (used.contains(candidate) && attempts < (RC_MAX - RC_BASE + 1)) {
                    candidate = if (candidate >= RC_MAX) RC_BASE else candidate + 1
                    attempts++
                }
                val nextVal = if (candidate >= RC_MAX) RC_BASE else candidate + 1
                mapObj.put(key, candidate)
                prefs.edit()
                    .putString(KEY_KEY_TO_RC, mapObj.toString())
                    .putInt(KEY_NEXT_RC, nextVal)
                    .apply()
                return candidate
            }
        }

        fun saveAndSchedule(context: Context, rondaJson: String) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val oldCodes = prefs.getStringSet(KEY_CODES, emptySet()) ?: emptySet()
                oldCodes.forEach { raw ->
                    val rc = raw.toIntOrNull() ?: return@forEach
                    val pi = PendingIntent.getBroadcast(
                        context,
                        rc,
                        Intent(context, RondaReminderReceiver::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
                    )
                    if (pi != null) {
                        am.cancel(pi)
                        pi.cancel()
                    }
                }

                val arr = JSONArray(rondaJson)
                val nowMs = System.currentTimeMillis()
                val kept = JSONArray()
                val newCodes = mutableSetOf<String>()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trigMs = obj.optLong("triggerMs", 0L)
                    if (trigMs <= nowMs) continue
                    val title = obj.optString("title", "Reminder Ronda RT 17")
                    val body = obj.optString("body", "")
                    val itemKey = obj.optString("key", "${trigMs}_${title}").trim().ifEmpty { "${trigMs}_${title}" }
                    val rc = reqCodeForKey(context, itemKey)
                    kept.put(obj)
                    newCodes.add(rc.toString())

                    val alarmIntent = Intent(context, RondaReminderReceiver::class.java).apply {
                        putExtra("title", title)
                        putExtra("body", body)
                        putExtra("req_code", rc)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        rc,
                        alarmIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigMs, pi)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigMs, pi)
                    } else {
                        am.setExact(AlarmManager.RTC_WAKEUP, trigMs, pi)
                    }
                }

                prefs.edit()
                    .putString(KEY_JSON, kept.toString())
                    .putStringSet(KEY_CODES, newCodes)
                    .apply()
            } catch (_: Exception) {}
        }

        fun rescheduleSaved(context: Context) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val saved = prefs.getString(KEY_JSON, null) ?: return
                if (saved.isNotBlank()) saveAndSchedule(context, saved)
            } catch (_: Exception) {}
        }
    }
}
