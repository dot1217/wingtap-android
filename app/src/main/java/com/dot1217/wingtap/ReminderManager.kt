package com.dot1217.wingtap

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Reminder(
    val id: Int,
    val triggerAt: Long,
    val message: String,
    val createdAt: Long
)

object ReminderParser {
    data class Parsed(val triggerAt: Long, val message: String)

    private val relativeRegex = Regex("(\\d+)\\s*(초|분|시간)\\s*(뒤에|뒤|후에|후|이따가|이따|있다가)")
    private val ampmRegex = Regex("(오전|아침에|아침|오후|점심에|점심|저녁에|저녁|밤에|밤)")
    private val hourMinRegex = Regex("(\\d{1,2})\\s*시\\s*(\\d{1,2})\\s*분")
    private val hourHalfRegex = Regex("(\\d{1,2})\\s*시\\s*반")
    private val hourOnlyRegex = Regex("(\\d{1,2})\\s*시")
    private val colonRegex = Regex("(\\d{1,2})\\s*:\\s*(\\d{2})")

    fun parse(raw: String, now: Long = System.currentTimeMillis()): Parsed? {
        var text = raw.trim()
        if (text.isEmpty()) return null
        // 한국어 숫자 표현 보정: "한 시간 뒤", "두시간 후"
        text = text.replace("한시간", "1시간").replace("한 시간", "1시간")
            .replace("두시간", "2시간").replace("두 시간", "2시간")
            .replace("세시간", "3시간").replace("세 시간", "3시간")
            .replace("반시간", "30분").replace("반 시간", "30분")

        // 1) 상대 시간: "10분 뒤에", "2시간 후에", "30초 뒤"
        val rel = relativeRegex.find(text)
        if (rel != null) {
            val num = rel.groupValues[1].toLongOrNull() ?: return null
            val unit = rel.groupValues[2]
            val ms = when (unit) {
                "초" -> num * 1000L
                "분" -> num * 60_000L
                else -> num * 3_600_000L
            }
            if (ms <= 0) return null
            val remaining = text.replace(rel.value, " ")
            return Parsed(now + ms, cleanMessage(remaining))
        }

        // 2) 시각: "오후 7시", "내일 아침 8시", "19:30", "7시 반"
        var remaining = text
        var dayShift = 0
        if (remaining.contains("모레")) {
            dayShift = 2
            remaining = remaining.replace("모레", " ")
        } else if (remaining.contains("내일")) {
            dayShift = 1
            remaining = remaining.replace("내일", " ")
        }

        var ampm: Int? = null
        val ampmMatch = ampmRegex.find(remaining)
        if (ampmMatch != null) {
            val k = ampmMatch.value
            ampm = if (k.startsWith("오전") || k.startsWith("아침")) Calendar.AM else Calendar.PM
            remaining = remaining.replace(ampmMatch.value, " ")
        }

        var hour = -1
        var minute = 0
        val hm = hourMinRegex.find(remaining)
        val hh = hourHalfRegex.find(remaining)
        val co = colonRegex.find(remaining)
        val ho = hourOnlyRegex.find(remaining)
        val used: MatchResult?
        when {
            hm != null -> {
                hour = hm.groupValues[1].toInt()
                minute = hm.groupValues[2].toInt()
                used = hm
            }
            hh != null -> {
                hour = hh.groupValues[1].toInt()
                minute = 30
                used = hh
            }
            co != null -> {
                hour = co.groupValues[1].toInt()
                minute = co.groupValues[2].toInt()
                used = co
            }
            ho != null -> {
                hour = ho.groupValues[1].toInt()
                minute = 0
                used = ho
            }
            else -> used = null
        }
        if (used == null) return null
        if (minute !in 0..59) return null
        if (hour == 24) {
            hour = 0
            dayShift += 1
        }
        if (hour !in 0..23) return null
        remaining = remaining.replace(used.value, " ")

        if (ampm == Calendar.PM && hour < 12) hour += 12
        if (ampm == Calendar.AM && hour == 12) hour = 0

        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, dayShift)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (dayShift == 0 && cal.timeInMillis <= now) {
            // 오전/오후를 안 말했고 오늘 시각이 이미 지났다면, 오후 시각으로 한 번 더 확인
            if (ampm == null && hour in 1..11) {
                val pm = Calendar.getInstance().apply {
                    timeInMillis = now
                    set(Calendar.HOUR_OF_DAY, hour + 12)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (pm.timeInMillis > now) return Parsed(pm.timeInMillis, cleanMessage(remaining))
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return Parsed(cal.timeInMillis, cleanMessage(remaining))
    }

    private fun cleanMessage(input: String): String {
        var m = input.replace(Regex("\\s+"), " ").trim()
        m = m.replace(Regex("^(에|에는|쯤|때|까지)\\s*"), "")
        val tail = Regex("\\s*(알려줘요|알려줘|알려\\s*줘|알려주세요|알림|리마인더|리마인드|깨워줘|깨워\\s*줘|해줘|해\\s*줘|줘|주세요|부탁해|시켜줘|시켜\\s*줘|알람)[\\s!.~]*$")
        var prev: String
        do {
            prev = m
            m = m.replace(tail, "").trim()
        } while (m != prev && m.isNotEmpty())
        m = m.replace(Regex("^[에\\s,.:：-]+"), "").trim()
        if (m.isBlank()) m = "예약 알림"
        return m
    }
}

object ReminderStore {
    private val items = ArrayList<Reminder>()
    private var loaded = false

    @Synchronized
    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val arr = JSONArray(Prefs.getString(ctx.applicationContext, Prefs.REMINDERS_KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                items.add(
                    Reminder(
                        o.optInt("id"),
                        o.optLong("at"),
                        o.optString("msg"),
                        o.optLong("created")
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun add(ctx: Context, triggerAt: Long, message: String): Reminder {
        ensureLoaded(ctx)
        val id = (items.maxOfOrNull { it.id } ?: 100) + 1
        val r = Reminder(id, triggerAt, message, System.currentTimeMillis())
        items.add(r)
        save(ctx)
        return r
    }

    @Synchronized
    fun list(ctx: Context): List<Reminder> {
        ensureLoaded(ctx)
        val now = System.currentTimeMillis()
        val removed = items.removeAll { it.triggerAt < now - 120_000L }
        if (removed) save(ctx)
        return items.sortedBy { it.triggerAt }.toList()
    }

    @Synchronized
    fun find(ctx: Context, id: Int): Reminder? {
        ensureLoaded(ctx)
        return items.firstOrNull { it.id == id }
    }

    @Synchronized
    fun remove(ctx: Context, id: Int) {
        ensureLoaded(ctx)
        if (items.removeAll { it.id == id }) save(ctx)
    }

    @Synchronized
    fun clear(ctx: Context) {
        ensureLoaded(ctx)
        items.clear()
        save(ctx)
    }

    @Synchronized
    private fun save(ctx: Context) {
        try {
            val arr = JSONArray()
            for (r in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", r.id)
                        put("at", r.triggerAt)
                        put("msg", r.message)
                        put("created", r.createdAt)
                    }
                )
            }
            Prefs.putString(ctx.applicationContext, Prefs.REMINDERS_KEY, arr.toString())
        } catch (_: Exception) {
        }
    }
}

object ReminderScheduler {
    const val CHANNEL_ID = "wingtap_reminders"
    const val ACTION_REMINDER = "com.dot1217.wingtap.action.REMINDER"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "WingTap 예약 알림", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "예약한 시간에 울리는 WingTap 리마인더"
            ch.enableVibration(true)
            nm.createNotificationChannel(ch)
        }
    }

    fun schedule(ctx: Context, r: Reminder): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        val pi = pendingIntent(ctx, r.id)
        return try {
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi)
            }
            true
        } catch (_: Exception) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun cancel(ctx: Context, id: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        try {
            am.cancel(pendingIntent(ctx, id))
        } catch (_: Exception) {
        }
    }

    private fun pendingIntent(ctx: Context, id: Int): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra("id", id)
        }
        return PendingIntent.getBroadcast(
            ctx, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val message = intent.getStringExtra("message").orEmpty().ifBlank {
            ReminderStore.find(context, id)?.message ?: "예약 알림"
        }
        ReminderStore.remove(context, id)
        ReminderScheduler.ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏰ WingTap 예약 알림")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()
        try {
            nm.notify(7000 + id, notif)
        } catch (_: SecurityException) {
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val now = System.currentTimeMillis()
        for (r in ReminderStore.list(context)) {
            if (r.triggerAt > now) ReminderScheduler.schedule(context, r)
        }
    }
}
