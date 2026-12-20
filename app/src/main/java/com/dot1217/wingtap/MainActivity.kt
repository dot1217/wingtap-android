package com.dot1217.wingtap

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var tvAccessibility: TextView
    private lateinit var tvOverlay: TextView
    private lateinit var tvNotificationAccess: TextView
    private lateinit var tvRuntimePermissions: TextView
    private lateinit var btnOverlayToggle: Button
    private lateinit var tvNotificationCount: TextView
    private lateinit var btnSummarize: Button
    private lateinit var tvSummary: TextView
    private lateinit var etReminder: EditText
    private lateinit var tvReminders: TextView
    private lateinit var scrollChat: ScrollView
    private lateinit var tvChat: TextView
    private lateinit var etChat: EditText
    private lateinit var btnSendChat: Button
    private lateinit var etApiKey: EditText
    private lateinit var tvKeyStatus: TextView

    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatus()
            refreshHandler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvAccessibility = findViewById(R.id.tvAccessibility)
        tvOverlay = findViewById(R.id.tvOverlay)
        tvNotificationAccess = findViewById(R.id.tvNotificationAccess)
        tvRuntimePermissions = findViewById(R.id.tvRuntimePermissions)
        btnOverlayToggle = findViewById(R.id.btnOverlayToggle)
        tvNotificationCount = findViewById(R.id.tvNotificationCount)
        btnSummarize = findViewById(R.id.btnSummarize)
        tvSummary = findViewById(R.id.tvSummary)
        etReminder = findViewById(R.id.etReminder)
        tvReminders = findViewById(R.id.tvReminders)
        scrollChat = findViewById(R.id.scrollChat)
        tvChat = findViewById(R.id.tvChat)
        etChat = findViewById(R.id.etChat)
        btnSendChat = findViewById(R.id.btnSendChat)
        etApiKey = findViewById(R.id.etApiKey)
        tvKeyStatus = findViewById(R.id.tvKeyStatus)

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnOverlayPermission).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnNotificationAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btnRuntimePermissions).setOnClickListener {
            requestRuntimePermissions()
        }
        btnOverlayToggle.setOnClickListener { toggleOverlay() }
        btnSummarize.setOnClickListener { summarizeNow() }
        findViewById<Button>(R.id.btnShowNotifications).setOnClickListener { showRawList() }
        findViewById<Button>(R.id.btnClearNotifications).setOnClickListener {
            NotificationStore.clear(this)
            tvSummary.text = "모아둔 알림을 비웠어요."
            toast("모아둔 알림을 비웠어요")
            refreshStatus()
        }
        findViewById<Button>(R.id.btnAddReminder).setOnClickListener { addReminderFromUi() }
        findViewById<Button>(R.id.btnExactAlarm).setOnClickListener { requestExactAlarm() }
        findViewById<Button>(R.id.btnClearReminders).setOnClickListener { clearAllReminders() }
        findViewById<Button>(R.id.btnSaveKey).setOnClickListener { saveKey() }
        btnSendChat.setOnClickListener { sendChat() }
        etChat.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                sendChat()
                true
            } else {
                false
            }
        }
        etReminder.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND) {
                addReminderFromUi()
                true
            } else {
                false
            }
        }

        etApiKey.setText(Prefs.getApiKey(this))
        ReminderScheduler.ensureChannel(this)
        refreshReminders()
    }

    override fun onResume() {
        super.onResume()
        refreshHandler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    // ------------------------------------------------------------------
    // 상태 표시
    // ------------------------------------------------------------------

    private fun refreshStatus() {
        val accOn = WingTapAccessibilityService.instance != null || isAccessibilityServiceEnabled()
        setState(tvAccessibility, accOn, "접근성 서비스", "화면 캡처 · 터치 · 뒤로 가기")
        setState(tvOverlay, Settings.canDrawOverlays(this), "다른 앱 위에 표시", "플로팅 조종 바 · 요약 카드")
        val notifOn = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        setState(tvNotificationAccess, notifOn, "알림 접근", "알림 모아서 요약")
        val audioOn = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notiPermOn = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        setState(tvRuntimePermissions, audioOn && notiPermOn, "마이크 · 알림 권한", "음성 명령과 예약 알림")

        btnOverlayToggle.text = if (OverlayService.isRunning()) "⏹ 플로팅 바 끄기" else "▶ 플로팅 바 켜기"

        val count = NotificationStore.snapshot(this).size
        tvNotificationCount.text = "모아둔 알림: ${count}개 · 최근 50개까지 보관"

        val key = Prefs.getApiKey(this)
        tvKeyStatus.text = if (key.isBlank()) {
            "저장된 키 없음 · 지금은 0원 기본 모드로 동작해요"
        } else {
            "✅ 키 저장됨 (${key.take(6)}…${key.takeLast(4)}) · 무료 Gemini AI 모드 사용 가능"
        }
        tvKeyStatus.setTextColor(ContextCompat.getColor(this, if (key.isBlank()) R.color.wing_warn else R.color.wing_ok))

        refreshReminders()
    }

    private fun setState(tv: TextView, on: Boolean, label: String, desc: String) {
        tv.text = if (on) "✅ $label: 켜짐 · $desc" else "⬜ $label: 꺼짐 · $desc"
        tv.setTextColor(ContextCompat.getColor(this, if (on) R.color.wing_ok else R.color.wing_warn))
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, WingTapAccessibilityService::class.java)
        return enabled.split(':').any { part ->
            ComponentName.unflattenFromString(part.trim()) == me
        }
    }

    private fun refreshReminders() {
        val list = ReminderStore.list(this)
        if (list.isEmpty()) {
            tvReminders.text = "예약된 알림이 없어요."
            return
        }
        val sb = StringBuilder("⏰ 예약된 알림 ${list.size}개\n")
        for (r in list) {
            sb.append(ChatAssistant.reminderLine(r)).append("\n")
        }
        tvReminders.text = sb.toString().trim()
    }

    // ------------------------------------------------------------------
    // 권한
    // ------------------------------------------------------------------

    private fun requestRuntimePermissions() {
        val list = ArrayList<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            list.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (list.isEmpty()) {
            toast("이미 모두 허용됐어요 ✅")
            return
        }
        ActivityCompat.requestPermissions(this, list.toTypedArray(), 100)
    }

    private fun requestExactAlarm() {
        if (Build.VERSION.SDK_INT >= 31) {
            val am = getSystemService(AlarmManager::class.java)
            if (am != null && !am.canScheduleExactAlarms()) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {
                    toast("설정 > 애플리케이션 > WingTap > 알람 및 리마인더에서 허용해 주세요")
                }
                return
            }
        }
        toast("정확한 알람이 이미 허용돼 있어요 ✅")
    }

    // ------------------------------------------------------------------
    // 플로팅 바
    // ------------------------------------------------------------------

    private fun toggleOverlay() {
        if (OverlayService.isRunning()) {
            stopService(Intent(this, OverlayService::class.java))
            toast("플로팅 바를 껐어요")
        } else {
            if (!Settings.canDrawOverlays(this)) {
                toast("'다른 앱 위에 표시' 권한을 먼저 켜 주세요")
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
                return
            }
            ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
            toast("플로팅 바를 켰어요! 다른 앱 위에도 떠 있어요")
        }
        refreshHandler.postDelayed({ refreshStatus() }, 400)
    }

    // ------------------------------------------------------------------
    // 알림 요약
    // ------------------------------------------------------------------

    private fun summarizeNow() {
        btnSummarize.isEnabled = false
        tvSummary.text = "🔔 알림을 정리하는 중…"
        lifecycleScope.launch {
            val text = NotificationSummarizer.summarize(this@MainActivity)
            btnSummarize.isEnabled = true
            tvSummary.text = text
            try {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("🔔 알림 요약")
                    .setMessage(text)
                    .setPositiveButton("닫기", null)
                    .show()
            } catch (_: Exception) {
            }
        }
    }

    private fun showRawList() {
        val list = NotificationStore.snapshot(this)
        if (list.isEmpty()) {
            toast("아직 모아둔 알림이 없어요. '알림 접근' 권한을 켜 주세요")
            return
        }
        val sb = StringBuilder()
        for (n in list) {
            sb.append("[").append(NotificationStore.formatTime(n.time)).append("] ")
                .append(n.appName).append(" · ").append(n.title).append("\n")
            if (n.text.isNotBlank()) sb.append("    ").append(n.text.replace("\n", " ")).append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("최근 알림 ${list.size}개")
            .setMessage(sb.toString())
            .setPositiveButton("닫기", null)
            .show()
    }

    // ------------------------------------------------------------------
    // 예약 알림
    // ------------------------------------------------------------------

    private fun addReminderFromUi() {
        val text = etReminder.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            toast("예약할 내용을 적어 주세요. 예) 10분 뒤에 물 마시라고 알려줘")
            return
        }
        val parsed = ReminderParser.parse(text)
        if (parsed == null) {
            toast("시간을 못 찾았어요. 예) 10분 뒤에 … / 오후 7시에 … / 내일 아침 8시에 …")
            return
        }
        val msg = ChatAssistant.tryReminder(this, text) ?: return
        etReminder.setText("")
        refreshReminders()
        AlertDialog.Builder(this)
            .setTitle("⏰ 예약 알림")
            .setMessage(msg)
            .setPositiveButton("확인", null)
            .show()
    }

    private fun clearAllReminders() {
        val list = ReminderStore.list(this)
        if (list.isEmpty()) {
            toast("지울 예약 알림이 없어요")
            return
        }
        for (r in list) ReminderScheduler.cancel(this, r.id)
        ReminderStore.clear(this)
        refreshReminders()
        toast("예약 알림을 모두 지웠어요")
    }

    // ------------------------------------------------------------------
    // Gemini 키
    // ------------------------------------------------------------------

    private fun saveKey() {
        val key = etApiKey.text?.toString()?.trim().orEmpty()
        Prefs.setApiKey(this, key)
        if (key.isNotBlank() && !key.startsWith("AIza")) {
            toast("저장했어요. 다만 Gemini 키는 보통 AIza로 시작해요 — 발급받은 키를 확인해 보세요")
        } else {
            toast(if (key.isBlank()) "키를 지웠어요. 0원 기본 모드로 동작해요" else "무료 Gemini API 키를 저장했어요 ✅")
        }
        refreshStatus()
    }

    // ------------------------------------------------------------------
    // AI 비서 채팅
    // ------------------------------------------------------------------

    private fun appendChat(line: String) {
        val cur = tvChat.text?.toString().orEmpty()
        tvChat.text = if (cur.isEmpty()) line else cur + "\n\n" + line
        scrollChat.post { scrollChat.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sendChat() {
        val text = etChat.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        etChat.setText("")
        appendChat("🧑 시온: $text")
        btnSendChat.isEnabled = false
        lifecycleScope.launch {
            val reply = try {
                ChatAssistant.reply(this@MainActivity, text)
            } catch (e: Exception) {
                "⚠️ 처리 중 문제가 생겼어요: ${e.message ?: e.javaClass.simpleName}"
            }
            appendChat("🪽 WingTap: $reply")
            btnSendChat.isEnabled = true
            refreshStatus()
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
