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
import android.widget.CheckBox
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

    private lateinit var panelAssistant: View
    private lateinit var panelAlerts: View
    private lateinit var panelSettings: View
    private lateinit var tabBtnAssistant: Button
    private lateinit var tabBtnAlerts: Button
    private lateinit var tabBtnSettings: Button
    private lateinit var scrollMain: ScrollView
    private lateinit var tvMemory: TextView
    private lateinit var cbAiMode: CheckBox
    private lateinit var tvAiMode: TextView

    private var currentTab = 0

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

        panelAssistant = findViewById(R.id.panelAssistant)
        panelAlerts = findViewById(R.id.panelAlerts)
        panelSettings = findViewById(R.id.panelSettings)
        tabBtnAssistant = findViewById(R.id.tabBtnAssistant)
        tabBtnAlerts = findViewById(R.id.tabBtnAlerts)
        tabBtnSettings = findViewById(R.id.tabBtnSettings)
        scrollMain = findViewById(R.id.scrollMain)
        tvMemory = findViewById(R.id.tvMemory)
        cbAiMode = findViewById(R.id.cbAiMode)
        tvAiMode = findViewById(R.id.tvAiMode)

        tabBtnAssistant.setOnClickListener { selectTab(0) }
        tabBtnAlerts.setOnClickListener { selectTab(1) }
        tabBtnSettings.setOnClickListener { selectTab(2) }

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
        findViewById<Button>(R.id.btnClearMemory).setOnClickListener {
            CommandMemory.clear(this)
            refreshMemory()
            toast("기억한 명령을 모두 지웠어요")
        }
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

        // 빠른 예시 칩 → 입력창에 채우고 바로 보내기
        val chips = listOf(
            R.id.chip1 to "유튜브 켜서 영상 틀어줘",
            R.id.chip2 to "알림 요약해줘",
            R.id.chip3 to "10분 뒤에 물 마시라고 알려줘",
            R.id.chip4 to "메모해줘: 수학 숙제 12쪽"
        )
        for ((id, text) in chips) {
            findViewById<Button>(id).setOnClickListener {
                etChat.setText(text)
                sendChat()
            }
        }

        cbAiMode.isChecked = Prefs.isGeminiMode(this)
        cbAiMode.setOnCheckedChangeListener { _, checked ->
            if (checked && Prefs.getApiKey(this).isBlank()) {
                cbAiMode.isChecked = false
                toast("Gemini · Groq · OpenRouter · OpenAI API 키를 먼저 넣어 주세요")
                selectTab(2)
            } else {
                Prefs.setGeminiMode(this, checked)
                refreshStatus()
            }
        }

        etApiKey.setText(Prefs.getApiKey(this))
        ReminderScheduler.ensureChannel(this)
        refreshReminders()
        refreshMemory()
        selectTab(Prefs.getTab(this))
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
    // 탭 (💬 비서 / 🔔 알림·예약 / ⚙️ 설정)
    // ------------------------------------------------------------------

    private fun selectTab(tab: Int) {
        currentTab = tab.coerceIn(0, 2)
        Prefs.setTab(this, currentTab)
        panelAssistant.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
        panelAlerts.visibility = if (currentTab == 1) View.VISIBLE else View.GONE
        panelSettings.visibility = if (currentTab == 2) View.VISIBLE else View.GONE
        tabBtnAssistant.alpha = if (currentTab == 0) 1.0f else 0.5f
        tabBtnAlerts.alpha = if (currentTab == 1) 1.0f else 0.5f
        tabBtnSettings.alpha = if (currentTab == 2) 1.0f else 0.5f
        scrollMain.post { scrollMain.scrollTo(0, 0) }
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
        val engine = GeminiClient.engineName(key)
        tvKeyStatus.text = if (key.isBlank()) {
            "저장된 키 없음 · 지금은 0원 기본 모드로 동작해요 (Gemini AIza…/AQ.… · Groq gsk_… · OpenRouter sk-or-… · OpenAI sk-…)"
        } else {
            val modelInfo = GeminiClient.modelInfo(key)
            "✅ 키 저장됨 (${key.take(6)}…${key.takeLast(4)}) · 엔진: $engine ($modelInfo) · AI 모드 사용 가능"
        }
        tvKeyStatus.setTextColor(ContextCompat.getColor(this, if (key.isBlank()) R.color.wing_warn else R.color.wing_ok))

        val aiOn = Prefs.isGeminiMode(this) && key.isNotBlank()
        tvAiMode.text = if (aiOn) {
            "지금 모드: 🤖 AI 모드 ($engine) — 명령하면 화면을 보고 최대 ${CommandProcessor.MAX_AI_STEPS}단계까지 이어서 조종해요"
        } else {
            "지금 모드: ⚡ 기본(오프라인) 모드 — 말로 하면 앱 실행·검색·폰 조종을 0원으로 해요"
        }
        try {
            if (cbAiMode.isChecked != Prefs.isGeminiMode(this)) cbAiMode.isChecked = Prefs.isGeminiMode(this)
        } catch (_: Exception) {
        }

        refreshReminders()
        refreshMemory()
    }

    private fun refreshMemory() {
        val list = CommandMemory.list(this)
        if (list.isEmpty()) {
            tvMemory.text = "아직 기억한 명령이 없어요. 명령이 성공하면 여기에 저절로 쌓여요."
            return
        }
        val sb = StringBuilder("🧠 기억한 명령 ${list.size}개\n")
        for (e in list.take(15)) {
            sb.append("· ").append(e.command).append(" (").append(e.count).append("번)\n")
        }
        sb.append("\n💬 비서 탭에서 \"다시 해줘\"라고 하면 마지막 성공 명령을 다시 실행해요.")
        tvMemory.text = sb.toString().trim()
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
                selectTab(2)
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
        val isGemini = key.startsWith("AIza") || key.startsWith("AQ.")
        val isGroq = GeminiClient.isGroqKey(key)
        val isOpenRouter = GeminiClient.isOpenRouterKey(key)
        val isOpenAI = GeminiClient.isOpenAIKey(key)
        val known = isGemini || isGroq || isOpenRouter || isOpenAI
        if (key.isNotBlank() && !known) {
            toast("저장했어요. 다만 키는 Gemini(AIza…/AQ.…), Groq(gsk_…), OpenRouter(sk-or-…), OpenAI(sk-…) 로 시작해요 — 발급받은 키를 확인해 보세요")
        } else {
            toast(
                when {
                    key.isBlank() -> "키를 지웠어요. 0원 기본 모드로 동작해요"
                    isGroq -> "Groq API 키를 저장했어요 ✅"
                    isOpenRouter -> "OpenRouter API 키를 저장했어요 ✅"
                    isOpenAI -> "OpenAI API 키를 저장했어요 ✅"
                    else -> "Gemini API 키를 저장했어요 ✅"
                }
            )
        }
        if (key.isBlank() && cbAiMode.isChecked) {
            cbAiMode.isChecked = false
            Prefs.setGeminiMode(this, false)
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
