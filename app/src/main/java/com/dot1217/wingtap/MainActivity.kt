package com.dot1217.wingtap

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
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
    private lateinit var tabBtnAssistant: TextView
    private lateinit var tabBtnAlerts: TextView
    private lateinit var tabBtnSettings: TextView
    private lateinit var scrollMain: ScrollView
    private lateinit var tvMemory: TextView
    private lateinit var cbAiMode: CheckBox
    private lateinit var tvAiMode: TextView

    // v2.0 UI
    private lateinit var viewOrb: View
    private lateinit var tvEngineBadge: TextView
    private lateinit var tvStateLabel: TextView
    private lateinit var cardMascot: View
    private lateinit var mascotMain: MascotView
    private lateinit var mascotSettings: MascotView
    private lateinit var tvMascotName: TextView
    private lateinit var tvMascotTone: TextView
    private lateinit var tvMascotBubble: TextView
    private lateinit var btnMascotToggle: TextView
    private lateinit var btnToggleMascot2: TextView
    private lateinit var cardError: View
    private lateinit var tvErrorCard: TextView
    private lateinit var etGeminiModel: EditText
    private lateinit var charGrid: LinearLayout
    private lateinit var tvPersonaInfo: TextView

    private var currentTab = 0
    private var chatBusy = false
    private var currentMascotState = MascotBus.State.IDLE

    private val engineChips: List<Pair<Int, String>> by lazy {
        listOf(
            R.id.engAuto to "auto",
            R.id.engGemini to "Gemini",
            R.id.engGroq to "Groq",
            R.id.engOpenRouter to "OpenRouter",
            R.id.engOpenAI to "OpenAI"
        )
    }

    private val mascotListener: (MascotBus.Event) -> Unit = { ev ->
        runOnUiThread {
            if (!chatBusy) {
                val line = ev.text ?: Characters.current(this).persona.line(ev.mood)
                setMascotBubbleState(ev.state, line)
            }
        }
    }

    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatus()
            refreshHandler.postDelayed(this, 1500)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WingTapLog.init(this)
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

        viewOrb = findViewById(R.id.viewOrb)
        tvEngineBadge = findViewById(R.id.tvEngineBadge)
        tvStateLabel = findViewById(R.id.tvStateLabel)
        cardMascot = findViewById(R.id.cardMascot)
        mascotMain = findViewById(R.id.mascotMain)
        mascotSettings = findViewById(R.id.mascotSettings)
        tvMascotName = findViewById(R.id.tvMascotName)
        tvMascotTone = findViewById(R.id.tvMascotTone)
        tvMascotBubble = findViewById(R.id.tvMascotBubble)
        btnMascotToggle = findViewById(R.id.btnMascotToggle)
        btnToggleMascot2 = findViewById(R.id.btnToggleMascot2)
        cardError = findViewById(R.id.cardError)
        tvErrorCard = findViewById(R.id.tvErrorCard)
        etGeminiModel = findViewById(R.id.etGeminiModel)
        charGrid = findViewById(R.id.charGrid)
        tvPersonaInfo = findViewById(R.id.tvPersonaInfo)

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
        findViewById<Button>(R.id.btnShowLog).setOnClickListener { showLog() }
        findViewById<Button>(R.id.btnSaveModel).setOnClickListener { saveModelFromInput() }
        findViewById<View>(R.id.btnErrorClose).setOnClickListener { showErrorCard(null) }

        btnMascotToggle.setOnClickListener { toggleMascot() }
        btnToggleMascot2.setOnClickListener { toggleMascot() }

        for ((id, value) in engineChips) {
            findViewById<TextView>(id).setOnClickListener { setEngineOverride(value) }
        }

        val presets = listOf(
            R.id.modelPreset1 to "gemini-3.8-flash",
            R.id.modelPreset2 to "gemini-3.6-flash",
            R.id.modelPreset3 to "gemini-3.5-flash-lite"
        )
        for ((id, model) in presets) {
            findViewById<TextView>(id).setOnClickListener {
                etGeminiModel.setText(model)
                Prefs.setGeminiModel(this, model)
                toast("Gemini 모델: $model")
                refreshStatus()
            }
        }
        etGeminiModel.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND) {
                saveModelFromInput()
                true
            } else {
                false
            }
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
        etGeminiModel.setText(Prefs.getGeminiModel(this))
        ReminderScheduler.ensureChannel(this)
        tvChat.text = ChatAssistant.greeting(this)
        buildCharacterGrid()
        refreshCharacterUi()
        restyleEngineChips()
        refreshReminders()
        refreshMemory()
        selectTab(Prefs.getTab(this))
    }

    override fun onResume() {
        super.onResume()
        MascotBus.addListener(mascotListener)
        refreshHandler.post(refreshRunnable)
        refreshCharacterUi()
    }

    override fun onPause() {
        super.onPause()
        MascotBus.removeListener(mascotListener)
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    // ------------------------------------------------------------------
    // 탭 (💬 비서 / 🔔 알림·예약 / ⚙️ 설정) — 다크 글래스 알약 탭
    // ------------------------------------------------------------------

    private fun selectTab(tab: Int) {
        currentTab = tab.coerceIn(0, 2)
        Prefs.setTab(this, currentTab)
        panelAssistant.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
        panelAlerts.visibility = if (currentTab == 1) View.VISIBLE else View.GONE
        panelSettings.visibility = if (currentTab == 2) View.VISIBLE else View.GONE
        val ch = Characters.current(this)
        val accent = Characters.softAccent(ch.colorInt)
        val tabs = listOf(tabBtnAssistant, tabBtnAlerts, tabBtnSettings)
        for ((i, tv) in tabs.withIndex()) {
            val on = i == currentTab
            restyleChip(
                tv,
                fill = if (on) 0xFF1B2B47.toInt() else 0xFF0C1424.toInt(),
                stroke = if (on) accent else 0xFF24354F.toInt(),
                strokeDp = if (on) 1.5f else 1f,
                textColor = if (on) 0xFFEAF1FB.toInt() else 0xFF93A6C2.toInt()
            )
        }
        scrollMain.post { scrollMain.scrollTo(0, 0) }
    }

    // ------------------------------------------------------------------
    // 마스코트 캐릭터 · 성향
    // ------------------------------------------------------------------

    private fun buildCharacterGrid() {
        charGrid.removeAllViews()
        val chars = Characters.all(this)
        var row: LinearLayout? = null
        for ((idx, ch) in chars.withIndex()) {
            if (idx % 3 == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6) }
                }
                charGrid.addView(row)
            }
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % 3 != 2) rightMargin = dp(6)
                }
                tag = ch.id
                setOnClickListener { selectCharacter(ch.id) }
            }
            val img = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(loadAssetBitmap("characters/${ch.image}"))
            }
            val nameTv = TextView(this).apply {
                text = "${ch.name} ${ch.glyph}"
                textSize = 12f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(0xFFEAF1FB.toInt())
            }
            val toneTv = TextView(this).apply {
                text = ch.persona.style
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(0xFF93A6C2.toInt())
            }
            tile.addView(img)
            tile.addView(nameTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
            tile.addView(toneTv)
            row?.addView(tile)
        }
    }

    private fun restyleCharacterGrid() {
        val cur = Characters.current(this).id
        for (r in 0 until charGrid.childCount) {
            val row = charGrid.getChildAt(r) as? ViewGroup ?: continue
            for (i in 0 until row.childCount) {
                val tile = row.getChildAt(i) ?: continue
                val id = tile.tag as? String ?: continue
                val ch = Characters.byId(this, id)
                val selected = id == cur
                restyleTile(
                    tile,
                    fill = if (selected) 0xFF1B2B47.toInt() else 0xFF131F35.toInt(),
                    stroke = if (selected) ch.colorInt else 0xFF24354F.toInt(),
                    strokeDp = if (selected) 2f else 1f
                )
            }
        }
    }

    private fun restyleTile(v: View, fill: Int, stroke: Int, strokeDp: Float) {
        val l = v.paddingLeft
        val t = v.paddingTop
        val r = v.paddingRight
        val b = v.paddingBottom
        v.background = glassDrawable(fill, stroke, strokeDp, 16f)
        v.setPadding(l, t, r, b)
    }

    private fun loadAssetBitmap(path: String): android.graphics.Bitmap? {
        return try {
            assets.open(path).use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun refreshCharacterUi() {
        if (!::mascotMain.isInitialized) return
        val ch = Characters.current(this)
        val accent = Characters.softAccent(ch.colorInt)
        mascotMain.setCharacter(ch)
        mascotSettings.setCharacter(ch)
        tvMascotName.text = "${ch.name} ${ch.glyph}"
        tvMascotTone.text = ch.persona.tone
        if (currentMascotState == MascotBus.State.IDLE) {
            tvMascotBubble.text = Characters.line(this, "greeting")
        }
        tvPersonaInfo.text = "${ch.name} (${ch.glyph}) · ${ch.persona.style}\n${ch.persona.tone}\n\"${ch.persona.line("greeting")}\""
        val vis = Prefs.isMascotVisible(this)
        mascotMain.visibility = if (vis) View.VISIBLE else View.GONE
        btnMascotToggle.text = if (vis) "숨기기" else "보이기"
        btnToggleMascot2.text = if (vis) "캐릭터 숨기기" else "캐릭터 보이기"

        // 색: 캐릭터 대표색을 보내기 버튼 · 말풍선 · 마스코트 카드 테두리에 즉시 반영
        btnSendChat.backgroundTintList = ColorStateList.valueOf(ch.colorInt)
        btnSendChat.setTextColor(0xFF061325.toInt())
        tvMascotBubble.setTextColor(accent)
        val pad = listOf(cardMascot.paddingLeft, cardMascot.paddingTop, cardMascot.paddingRight, cardMascot.paddingBottom)
        cardMascot.background = glassDrawable(0xFF0C1424.toInt(), accent, 1.2f, 20f)
        cardMascot.setPadding(pad[0], pad[1], pad[2], pad[3])
        restyleCharacterGrid()
        if (::tabBtnAssistant.isInitialized) selectTab(currentTab)
    }

    private fun selectCharacter(id: String) {
        Prefs.setCharacterId(this, id)
        val ch = Characters.current(this)
        refreshCharacterUi()
        setMascotBubbleState(MascotBus.State.DONE, ch.persona.line("greeting"))
        toast("${ch.name} ${ch.glyph}로 바꿨어요 — 색·얼굴·말투가 바로 바뀌었어요")
        OverlayService.requestRefresh(this)
        refreshHandler.postDelayed({
            if (currentMascotState == MascotBus.State.DONE) setMascotBubbleState(MascotBus.State.IDLE, null)
        }, 1700)
    }

    private fun toggleMascot() {
        val next = !Prefs.isMascotVisible(this)
        Prefs.setMascotVisible(this, next)
        refreshCharacterUi()
        OverlayService.requestRefresh(this)
        toast(if (next) "캐릭터를 보여 줄게요" else "캐릭터를 숨겼어요 — 설정에서 다시 켤 수 있어요")
    }

    private fun setMascotBubbleState(state: MascotBus.State, line: String?) {
        currentMascotState = state
        mascotMain.setState(state)
        mascotSettings.setState(state)
        viewOrb.backgroundTintList = ColorStateList.valueOf(MascotBus.stateColor(state))
        tvStateLabel.text = when (state) {
            MascotBus.State.IDLE -> "대기"
            MascotBus.State.LISTENING -> "듣는 중"
            MascotBus.State.WORKING -> "일하는 중"
            MascotBus.State.DONE -> "완료"
            MascotBus.State.ERROR -> "오류"
        }
        tvStateLabel.setTextColor(
            if (state == MascotBus.State.ERROR) ContextCompat.getColor(this, R.color.wing_rose)
            else ContextCompat.getColor(this, R.color.wing_faint)
        )
        if (line != null) tvMascotBubble.text = line
    }

    private fun showErrorCard(msg: String?) {
        if (msg.isNullOrBlank()) {
            cardError.visibility = View.GONE
        } else {
            tvErrorCard.text = msg
            cardError.visibility = View.VISIBLE
        }
    }

    // ------------------------------------------------------------------
    // 다크 글래스 스타일 도우미
    // ------------------------------------------------------------------

    private fun glassDrawable(fill: Int, stroke: Int, strokeDp: Float, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            setStroke((strokeDp * resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }
    }

    private fun restyleChip(v: TextView, fill: Int, stroke: Int, strokeDp: Float, textColor: Int) {
        val l = v.paddingLeft
        val t = v.paddingTop
        val r = v.paddingRight
        val b = v.paddingBottom
        v.background = glassDrawable(fill, stroke, strokeDp, 16f)
        v.setPadding(l, t, r, b)
        v.setTextColor(textColor)
    }

    // ------------------------------------------------------------------
    // 연결 방식 · Gemini 모델
    // ------------------------------------------------------------------

    private fun restyleEngineChips() {
        val cur = Prefs.getEngineOverride(this)
        for ((id, value) in engineChips) {
            val tv = findViewById<TextView>(id)
            val on = cur == value
            restyleChip(
                tv,
                fill = if (on) 0xFF1B2B47.toInt() else 0xFF131F35.toInt(),
                stroke = if (on) 0xFF7DD3FC.toInt() else 0xFF24354F.toInt(),
                strokeDp = if (on) 1.5f else 1f,
                textColor = if (on) 0xFF7DD3FC.toInt() else 0xFF93A6C2.toInt()
            )
        }
    }

    private fun setEngineOverride(value: String) {
        Prefs.setEngineOverride(this, value)
        restyleEngineChips()
        refreshStatus()
        val label = GeminiClient.ENGINE_LABELS[GeminiClient.normalizeOverride(value)] ?: value
        toast("연결 방식: $label")
    }

    private fun saveModelFromInput() {
        val raw = etGeminiModel.text?.toString()?.trim().orEmpty()
        val migrated = GeminiClient.migrateModel(raw)
        Prefs.setGeminiModel(this, migrated)
        etGeminiModel.setText(migrated)
        hideKeyboard()
        val note = if (raw.isNotBlank() && raw != migrated) " (구모델이라 ${GeminiClient.DEFAULT_MODEL}로 바꿨어요)" else ""
        toast("Gemini 모델: $migrated$note")
        refreshStatus()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(etGeminiModel.windowToken, 0)
            etGeminiModel.clearFocus()
        } catch (_: Exception) {
        }
    }

    private fun showLog() {
        val text = "📄 상세 로그 (${WingTapLog.logPath(this)})\n\n" + WingTapLog.recent(this, 60)
        AlertDialog.Builder(this)
            .setTitle("상세 로그")
            .setMessage(text)
            .setPositiveButton("닫기", null)
            .show()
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
        val override = Prefs.getEngineOverride(this)
        val model = Prefs.getGeminiModel(this)
        val engine = GeminiClient.engineName(key, override)
        tvEngineBadge.text = if (key.isBlank()) "오프라인" else engine
        tvKeyStatus.text = if (key.isBlank()) {
            "저장된 키 없음 · 지금은 0원 기본 모드로 동작해요 (Gemini AIza…/AQ.… · Groq gsk_… · OpenRouter sk-or-… · OpenAI sk-…)"
        } else {
            val modelInfo = GeminiClient.modelInfo(key, override, model)
            val modeNote = if (override == "auto") "자동 감지" else "직접 선택"
            "✅ 키 저장됨 (${key.take(6)}…${key.takeLast(4)}) · 엔진: $engine ($modeNote) ($modelInfo) · AI 모드 사용 가능"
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
        setMascotBubbleState(MascotBus.State.WORKING, Characters.line(this, "working"))
        lifecycleScope.launch {
            val text = NotificationSummarizer.summarize(this@MainActivity)
            btnSummarize.isEnabled = true
            tvSummary.text = text
            if (text.startsWith("⚠")) {
                showErrorCard(ErrorCards.stripPrefix(text.lineSequence().firstOrNull().orEmpty()))
                setMascotBubbleState(MascotBus.State.ERROR, Characters.line(this@MainActivity, "error"))
            } else {
                showErrorCard(null)
                setMascotBubbleState(MascotBus.State.DONE, Characters.line(this@MainActivity, "done"))
            }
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
    // AI 키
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
        hideKeyboard()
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
        showErrorCard(null)
        appendChat("🧑 시온: $text")
        btnSendChat.isEnabled = false
        chatBusy = true
        setMascotBubbleState(MascotBus.State.WORKING, Characters.line(this, "thinking"))
        lifecycleScope.launch {
            val reply = try {
                ChatAssistant.reply(this@MainActivity, text)
            } catch (e: Exception) {
                WingTapLog.logException("chat", e)
                "⚠️ ${ErrorCards.of(ErrorCards.DEFAULT)}"
            }
            val ch = Characters.current(this@MainActivity)
            appendChat("${ch.name} ${ch.glyph}: $reply")
            btnSendChat.isEnabled = true
            chatBusy = false
            if (reply.startsWith("⚠")) {
                showErrorCard(ErrorCards.stripPrefix(reply.lineSequence().firstOrNull().orEmpty()))
                setMascotBubbleState(MascotBus.State.ERROR, ch.persona.line("error"))
            } else {
                setMascotBubbleState(MascotBus.State.DONE, ch.persona.line("done"))
                refreshHandler.postDelayed({
                    if (!chatBusy && currentMascotState == MascotBus.State.DONE) {
                        setMascotBubbleState(MascotBus.State.IDLE, Characters.line(this@MainActivity, "greeting"))
                    }
                }, 1800)
            }
            refreshStatus()
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
