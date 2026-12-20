package com.dot1217.wingtap

import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppNotification(
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long
)

object NotificationStore {
    private const val MAX = 50
    private val items = ArrayList<AppNotification>()
    private var loaded = false

    @Synchronized
    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val arr = JSONArray(Prefs.getString(ctx.applicationContext, Prefs.NOTIFS_KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                items.add(
                    AppNotification(
                        o.optString("pkg"),
                        o.optString("app"),
                        o.optString("title"),
                        o.optString("text"),
                        o.optLong("time")
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun add(ctx: Context, n: AppNotification) {
        ensureLoaded(ctx)
        items.add(0, n)
        while (items.size > MAX) items.removeAt(items.size - 1)
        save(ctx)
    }

    @Synchronized
    fun clear(ctx: Context) {
        ensureLoaded(ctx)
        items.clear()
        save(ctx)
    }

    @Synchronized
    fun snapshot(ctx: Context): List<AppNotification> {
        ensureLoaded(ctx)
        return ArrayList(items)
    }

    @Synchronized
    private fun save(ctx: Context) {
        try {
            val arr = JSONArray()
            for (n in items) {
                arr.put(
                    JSONObject().apply {
                        put("pkg", n.packageName)
                        put("app", n.appName)
                        put("title", n.title)
                        put("text", n.text)
                        put("time", n.time)
                    }
                )
            }
            Prefs.putString(ctx.applicationContext, Prefs.NOTIFS_KEY, arr.toString())
        } catch (_: Exception) {
        }
    }

    fun formatTime(t: Long): String =
        SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date(t))

    fun preview(n: AppNotification, max: Int = 80): String {
        val t = listOf(n.title, n.text).filter { it.isNotBlank() }.distinct().joinToString(" — ")
        val one = t.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        return if (one.length > max) one.substring(0, max) + "…" else one
    }

    fun offlineSummary(list: List<AppNotification>): String {
        if (list.isEmpty()) {
            return "아직 모아둔 알림이 없어요.\n\n메인 화면에서 '알림 접근' 권한을 켜면 새로 오는 알림이 여기에 모여요. (최근 50개)"
        }
        val sb = StringBuilder()
        sb.append("🔔 최근 알림 ").append(list.size).append("개를 앱별로 정리했어요\n")
        val grouped = list.groupBy { it.appName.ifBlank { it.packageName } }
            .entries.sortedByDescending { entry -> entry.value.maxOf { it.time } }
        for ((app, arr) in grouped) {
            sb.append("\n■ ").append(app).append(" · ").append(arr.size).append("개")
            val latest = arr.first()
            sb.append("\n   최신: ").append(preview(latest, 90))
            if (arr.size > 1) {
                sb.append("\n   그 전: ").append(preview(arr[1], 70))
            }
        }
        sb.append("\n\n※ AI API 키(Gemini · Groq · OpenRouter · OpenAI)를 넣으면 AI가 중요도별로 더 똑똑하게 요약해 줘요.")
        return sb.toString()
    }
}

class WingTapNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName == packageName) return
        val notif = n.notification ?: return
        if (notif.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        var text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        if (text.isBlank()) {
            text = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        }
        if (title.isBlank() && text.isBlank()) return
        val appName = try {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(n.packageName, 0)).toString()
        } catch (_: Exception) {
            n.packageName
        }
        val time = if (n.postTime > 0) n.postTime else System.currentTimeMillis()
        NotificationStore.add(
            applicationContext,
            AppNotification(n.packageName, appName, title, text, time)
        )
    }
}
