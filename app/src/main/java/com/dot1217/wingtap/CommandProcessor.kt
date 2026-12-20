package com.dot1217.wingtap

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object CommandProcessor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var currentJob: Job? = null

    @Volatile
    var statusListener: ((String) -> Unit)? = null

    @Volatile
    var summaryListener: ((String, String) -> Unit)? = null

    private fun status(msg: String) {
        statusListener?.invoke(msg)
    }

    private fun showSummary(title: String, body: String) {
        statusListener?.invoke("✅ $title 완료")
        summaryListener?.invoke(title, body)
    }

    fun stop() {
        currentJob?.cancel()
        currentJob = null
        status("⏹ 멈췄어요")
    }

    fun isBusy(): Boolean = currentJob?.isActive == true

    fun run(context: Context, rawCommand: String, geminiMode: Boolean) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        currentJob?.cancel()
        val ctx = context.applicationContext

        // 1) 알림 요약: 무료 (키 있으면 Gemini, 없으면 오프라인 정리)
        if (IntentDetector.isNotificationSummary(cmd)) {
            currentJob = scope.launch {
                status("🔔 알림을 정리하는 중…")
                val summary = NotificationSummarizer.summarize(ctx)
                showSummary("알림 요약", summary)
            }
            return
        }

        // 2) 예약 알림: "10분 뒤에 물 마시라고 알려줘"
        if (IntentDetector.isReminder(cmd)) {
            val msg = ChatAssistant.tryReminder(ctx, cmd)
            if (msg != null) {
                status(msg.replace("\n", " · "))
                summaryListener?.invoke("예약 알림", msg)
            }
            return
        }

        // 3) Gemini AI 모드가 켜져 있고 키가 있으면 화면을 보고 조종
        val key = Prefs.getApiKey(ctx)
        val useGemini = geminiMode && key.isNotBlank()
        if (!useGemini) {
            val basic = runBasic(ctx, cmd)
            if (basic != null) {
                status(basic)
                return
            }
            if (key.isBlank()) {
                status("❓ \"$cmd\" — 아직 모르는 명령이에요. AI 모드는 무료 Gemini 키를 넣으면 돼요")
                return
            }
            currentJob = scope.launch { runVision(ctx, key, cmd) }
            return
        }
        currentJob = scope.launch { runVision(ctx, key, cmd) }
    }

    private suspend fun runVision(ctx: Context, key: String, cmd: String) {
        val svc = WingTapAccessibilityService.instance
        if (svc == null) {
            status("⚠️ 접근성 서비스가 꺼져 있어요. WingTap 앱에서 켜 주세요")
            return
        }
        status("📸 화면을 보고 있어요…")
        val bmp = svc.captureScreenSuspend()
        if (bmp == null) {
            status("⚠️ 화면 캡처 실패 — 접근성 권한을 확인해 주세요")
            return
        }
        status("🤖 Gemini가 생각 중…")
        val result = withContext(Dispatchers.IO) { GeminiClient.visionCommand(key, cmd, bmp) }
        if (result.say.isNotBlank()) status("💬 ${result.say.replace("\n", " ").take(120)}")
        for (a in result.actions) {
            currentCoroutineContext().ensureActive()
            executeAction(svc, a)
            if (result.say.isNotBlank()) status("💬 ${result.say.replace("\n", " ").take(120)}")
            delay(delayAfter(a))
        }
    }

    private fun executeAction(svc: WingTapAccessibilityService, a: UiAction) {
        when (a) {
            is UiAction.Tap -> svc.performTap(a.x, a.y, a.label.ifBlank { "탭" }, a.longPress)
            is UiAction.Swipe -> svc.performSwipe(a.x1, a.y1, a.x2, a.y2, a.label.ifBlank { "스와이프" })
            is UiAction.Text -> svc.inputText(a.text)
            is UiAction.Global -> svc.performGlobalAction(
                when (a.action) {
                    "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                    "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                    else -> AccessibilityService.GLOBAL_ACTION_BACK
                }
            )
            is UiAction.Wait -> Unit
        }
    }

    private fun delayAfter(a: UiAction): Long = when (a) {
        is UiAction.Wait -> a.ms.coerceIn(100, 6000)
        is UiAction.Tap -> 400
        is UiAction.Swipe -> 550
        is UiAction.Text -> 300
        is UiAction.Global -> 700
    }

    // ---------------------------------------------------------------------
    // API 키 없이 동작하는 기본 명령 모드 (0원)
    // ---------------------------------------------------------------------

    private val verbStrip = Regex("(켜줘요|켜줘|켜|열어줘요|열어줘|열어|틀어줘|틀어|실행해줘|실행|열기|켜봐|launch|open|해줘|해|줘|좀|부탁해|앱)")

    private fun cleanAppName(squash: String): String = squash.replace(verbStrip, "").trim()

    private data class AppHint(val keys: List<String>, val pkg: String?, val labels: List<String>)

    private val hints = listOf(
        AppHint(listOf("유튜브", "youtube", "유튜"), "com.google.android.youtube", listOf("youtube")),
        AppHint(listOf("크롬", "chrome", "브라우저", "인터넷"), "com.android.chrome", listOf("chrome")),
        AppHint(listOf("카톡", "카카오톡", "kakao"), "com.kakao.talk", listOf("카카오톡")),
        AppHint(listOf("설정", "세팅", "settings"), "com.android.settings", listOf("설정")),
        AppHint(listOf("카메라", "사진찍"), null, listOf("카메라", "camera")),
        AppHint(listOf("갤러리", "사진첩"), null, listOf("갤러리", "gallery")),
        AppHint(listOf("시계", "알람시계"), "com.sec.android.app.clockpackage", listOf("시계", "clock")),
        AppHint(listOf("계산기", "계산"), "com.sec.android.app.popupcalculator", listOf("계산기", "calculator")),
        AppHint(listOf("캘린더", "달력", "일정"), "com.samsung.android.calendar", listOf("캘린더", "calendar")),
        AppHint(listOf("메시지", "문자"), "com.samsung.android.messaging", listOf("메시지", "문자")),
        AppHint(listOf("전화", "통화"), "com.samsung.android.dialer", listOf("전화", "phone")),
        AppHint(listOf("플레이스토어", "플레이", "앱스토어", "스토어"), "com.android.vending", listOf("play 스토어", "play store")),
        AppHint(listOf("지도", "맵", "네이버지도"), null, listOf("지도", "maps", "네이버 지도")),
        AppHint(listOf("인스타", "instagram"), "com.instagram.android", listOf("instagram")),
        AppHint(listOf("틱톡", "tiktok"), "com.zhiliaoapp.musically", listOf("tiktok")),
        AppHint(listOf("로블록스", "roblox"), "com.roblox.client", listOf("roblox")),
        AppHint(listOf("디스코드", "discord"), "com.discord", listOf("discord")),
        AppHint(listOf("넷플릭스", "netflix"), "com.netflix.mediaclient", listOf("netflix")),
        AppHint(listOf("스포티파이", "spotify"), "com.spotify.music", listOf("spotify")),
        AppHint(listOf("웨어러블", "워치"), null, listOf("galaxy wearable"))
    )

    private fun launcherMap(context: Context): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        try {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val ris = pm.queryIntentActivities(intent, 0)
            for (ri in ris) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (!map.containsKey(pkg)) map[pkg] = ri.loadLabel(pm).toString()
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun resolveApp(context: Context, nameRaw: String): String? {
        val name = nameRaw.trim().lowercase().replace(" ", "")
        if (name.isEmpty()) return null
        val apps = launcherMap(context)
        val pm = context.packageManager

        val hint = hints.firstOrNull { h -> h.keys.any { k -> name.contains(k) || (k.contains(name) && name.length >= 2) } }
        if (hint != null) {
            val pkg = hint.pkg
            if (pkg != null && (apps.containsKey(pkg) || pm.getLaunchIntentForPackage(pkg) != null)) return pkg
            val byLabel = apps.entries.firstOrNull { (_, label) ->
                val l = label.lowercase().replace(" ", "")
                hint.labels.any { lb -> l.contains(lb.replace(" ", "")) }
            }
            if (byLabel != null) return byLabel.key
        }
        val exact = apps.entries.firstOrNull { (_, label) -> label.lowercase().replace(" ", "") == name }
        if (exact != null) return exact.key
        if (name.length >= 2) {
            val partial = apps.entries.firstOrNull { (_, label) ->
                val l = label.lowercase().replace(" ", "")
                l.contains(name) || name.contains(l)
            }
            if (partial != null) return partial.key
        }
        return null
    }

    private fun appLabel(context: Context, pkg: String): String {
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun launchApp(context: Context, pkg: String): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** 실행하면 결과 메시지를, 기본 명령이 아니면 null을 돌려준다. */
    fun runBasic(context: Context, raw: String): String? {
        val svc = WingTapAccessibilityService.instance
        val squash = raw.trim().lowercase().replace(" ", "").trimEnd('.', '!', '?', '~')
        if (squash.isEmpty()) return null
        fun has(vararg keys: String) = keys.any { squash.contains(it) }

        // 내비게이션
        if (has("뒤로")) {
            svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            return "⬅️ 뒤로 갔어요"
        }
        if (squash == "홈" || squash == "홈으로" || squash == "홈화면" || squash == "홈화면으로" || squash == "home" || has("홈으로")) {
            svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return "🏠 홈으로 갔어요"
        }
        if (has("최근앱", "앱목록", "최근실행", "recents")) {
            svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            return "🗂 최근 앱을 열었어요"
        }
        if (has("화면꺼", "화면끄", "화면잠금", "잠가줘", "잠금해")) {
            svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            return "🌙 화면을 껐어요"
        }
        if (has("알림창", "알림패널", "알림내려", "알림열어")) {
            svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            return "🔔 알림창을 내렸어요"
        }
        if (has("위로올려", "위로올리", "위로스크롤", "스크롤업", "올려줘", "올려")) {
            svc?.scroll(true)
            return "⬆️ 위로 올렸어요"
        }
        if (has("아래로내려", "아래로내리", "아래로스크롤", "스크롤다운", "내려줘", "내려")) {
            svc?.scroll(false)
            return "⬇️ 아래로 내렸어요"
        }

        // 텍스트 입력: "입력 안녕"
        if (squash.startsWith("입력")) {
            val value = raw.trim().removePrefix("입력").trimStart(':', '：', ' ')
            if (value.isBlank()) return "⌨️ 입력할 글자를 같이 말해 주세요. 예) 입력 안녕"
            val ok = svc?.inputText(value) == true
            return if (ok) "⌨️ 입력했어요: $value" else "⚠️ 입력할 칸을 찾지 못했어요. 먼저 입력창을 눌러 주세요"
        }

        // 좌표 탭: "탭 500 300" (0~1000 기준)
        val tapMatch = Regex("(?:탭|터치|눌러)\\s*(\\d{1,3})\\s*[, ]\\s*(\\d{1,3})").find(squash)
        if (tapMatch != null) {
            val x = tapMatch.groupValues[1].toFloat()
            val y = tapMatch.groupValues[2].toFloat()
            svc?.performTap(x, y, "탭 ($x,$y)")
            return "👆 ($x, $y)를 눌렀어요"
        }

        // 앱 실행: "유튜브 켜", "크롬 열어"
        val launchVerb = has("켜", "열어", "틀어", "실행", "열기", "launch", "open")
        if (launchVerb) {
            val name = cleanAppName(squash)
            val pkg = resolveApp(context, name)
            if (pkg != null) {
                val ok = launchApp(context, pkg)
                return if (ok) "🚀 ${appLabel(context, pkg)}을(를) 켰어요" else "⚠️ ${appLabel(context, pkg)}을(를) 열지 못했어요"
            }
        }

        // 그냥 앱 이름만: "유튜브", "카톡"
        if (squash.length >= 2) {
            val pkg = resolveApp(context, squash)
            if (pkg != null) {
                val ok = launchApp(context, pkg)
                if (ok) return "🚀 ${appLabel(context, pkg)}을(를) 켰어요"
            }
        }
        return null
    }
}
