package id.kebonagung.rt17.wargakita

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

class EventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val key = intent?.getStringExtra("event_key") ?: return
        val title = intent.getStringExtra("title") ?: "Kegiatan Warga RT 17"
        val body = intent.getStringExtra("body") ?: "Acara akan dimulai dalam 60 menit."
        val startMs = intent.getLongExtra("start_ms", 0L)
        val remMins = intent.getIntExtra("reminder_minutes", 60)

        showEventNotification(context, key, title, body, remMins)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet())?.toMutableSet() ?: mutableSetOf()
        notified.add("${key}_${startMs}")
        prefs.edit().putStringSet(KEY_NOTIFIED, notified).apply()
    }

    companion object {
        private const val PREFS_NAME = "wk_event_reminders"
        private const val KEY_EVENTS_JSON = "events_json"
        private const val KEY_REQ_CODES = "scheduled_req_codes"
        private const val KEY_NOTIFIED = "notified_sigs"
        private const val KEY_KEY_TO_RC = "key_to_req_code"
        private const val KEY_NEXT_RC = "next_req_code"
        private const val RC_BASE = 12000
        private const val RC_MAX = 61999
        const val CHANNEL_ID = "wargakita_event_channel"
        private val rcLock = Any()

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val existing = nm.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "Pengingat Kegiatan Warga",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notifikasi pengingat otomatis 60 menit sebelum acara warga RT 17 dimulai."
                        enableVibration(true)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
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

        private fun showEventNotification(
            context: Context,
            key: String,
            title: String,
            body: String,
            remMins: Int
        ) {
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_calendar", true)
            }
            val reqCode = reqCodeForKey(context, key)
            val pi = PendingIntent.getActivity(
                context,
                reqCode,
                tapIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notifTitle = if (remMins == 60) {
                "Pengingat Acara (60 Menit Lagi): $title"
            } else {
                "Pengingat Acara ($remMins Menit Lagi): $title"
            }
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(notifTitle)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(reqCode, notif)
        }

        private fun cancelPreviousAlarms(context: Context, codes: Set<String>) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            codes.forEach { raw ->
                val rc = raw.toIntOrNull() ?: return@forEach
                val i = Intent(context, EventReminderReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    context,
                    rc,
                    i,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
                )
                if (pi != null) {
                    am.cancel(pi)
                    pi.cancel()
                }
            }
        }

        fun saveAndSchedule(context: Context, eventsJson: String) {
            try {
                ensureChannel(context)
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val oldCodes = prefs.getStringSet(KEY_REQ_CODES, emptySet()) ?: emptySet()
                cancelPreviousAlarms(context, oldCodes)

                val arr = JSONArray(eventsJson)
                val nowMs = System.currentTimeMillis()
                val seenKeys = HashSet<String>()
                val sortedItems = ArrayList<JSONObject>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("key", "").trim()
                    val startMs = obj.optLong("startMs", 0L)
                    val endMs = obj.optLong("endMs", startMs + 3600_000L)
                    if (key.isEmpty() || startMs <= 0L || endMs <= nowMs) continue
                    if (obj.optBoolean("skipSystemNotif", false)) continue
                    if (seenKeys.add(key)) {
                        sortedItems.add(obj)
                    }
                }
                sortedItems.sortWith(
                    compareBy<JSONObject>(
                        { it.optLong("startMs", 0L) },
                        { it.optString("title", "") }
                    )
                )

                val keptArr = JSONArray()
                val newCodes = mutableSetOf<String>()
                val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet())?.toMutableSet() ?: mutableSetOf()
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

                for (obj in sortedItems) {
                    val key = obj.optString("key", "").trim()
                    val title = obj.optString("title", "Kegiatan Warga RT 17").trim()
                    val location = obj.optString("location", "RT 17 Kebonagung").trim()
                    val description = obj.optString("description", "").trim()
                    val timeLabel = obj.optString("timeLabel", "").trim()
                    val startMs = obj.optLong("startMs", 0L)
                    val remMins = obj.optInt("reminderMinutes", 60).coerceAtLeast(1)

                    keptArr.put(obj)
                    val triggerMs = startMs - (remMins * 60_000L)
                    val sig = "${key}_${startMs}"
                    val bodyParts = mutableListOf<String>()
                    val timePart = if (timeLabel.isNotEmpty()) "Pukul $timeLabel" else "Segera dimulai"
                    bodyParts.add(if (location.isNotEmpty()) "$timePart • $location" else timePart)
                    if (description.isNotEmpty()) bodyParts.add(description)
                    val body = bodyParts.joinToString("\n")

                    if (triggerMs > nowMs) {
                        val rc = reqCodeForKey(context, key)
                        newCodes.add(rc.toString())
                        val alarmIntent = Intent(context, EventReminderReceiver::class.java).apply {
                            putExtra("event_key", key)
                            putExtra("title", title)
                            putExtra("body", body)
                            putExtra("start_ms", startMs)
                            putExtra("reminder_minutes", remMins)
                        }
                        val pi = PendingIntent.getBroadcast(
                            context,
                            rc,
                            alarmIntent,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        } else {
                            am.setExact(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        }
                    } else if (startMs > nowMs && (startMs - nowMs) <= remMins * 60_000L && !notified.contains(sig)) {
                        val minsLeft = maxOf(1, ((startMs - nowMs) / 60_000L).toInt())
                        showEventNotification(context, key, title, body, minsLeft)
                        notified.add(sig)
                    }
                }

                prefs.edit()
                    .putString(KEY_EVENTS_JSON, keptArr.toString())
                    .putStringSet(KEY_REQ_CODES, newCodes)
                    .putStringSet(KEY_NOTIFIED, notified)
                    .apply()
            } catch (_: Exception) {}
        }

        fun cancelAll(context: Context) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val oldCodes = prefs.getStringSet(KEY_REQ_CODES, emptySet()) ?: emptySet()
                cancelPreviousAlarms(context, oldCodes)
                prefs.edit()
                    .remove(KEY_EVENTS_JSON)
                    .remove(KEY_REQ_CODES)
                    .apply()
            } catch (_: Exception) {}
        }

        fun rescheduleSaved(context: Context) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val saved = prefs.getString(KEY_EVENTS_JSON, null) ?: return
                if (saved.isNotBlank()) {
                    saveAndSchedule(context, saved)
                }
            } catch (_: Exception) {}
        }
    }
}
