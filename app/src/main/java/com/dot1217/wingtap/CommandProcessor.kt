package com.dot1217.wingtap

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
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

    /** AI(멀티스텝) 최대 단계 */
    const val MAX_AI_STEPS = 6

    @Volatile
    var statusListener: ((String) -> Unit)? = null

    @Volatile
    var summaryListener: ((String, String) -> Unit)? = null

    /** 짧은 한국어 한 줄 오류 카드 (오버레이·메인의 다크 글래스 오류 카드) */
    @Volatile
    var errorListener: ((String) -> Unit)? = null

    private fun status(msg: String) {
        statusListener?.invoke(msg)
    }

    /** 상세 원인은 로그로 남기고 화면에는 한 줄 오류 카드만 띄운다. */
    private fun fail(kind: String, detail: String? = null) {
        if (!detail.isNullOrBlank()) WingTapLog.log("command", "$kind: $detail")
        val line = ErrorCards.of(kind)
        status("⚠️ $line")
        errorListener?.invoke(line)
        MascotBus.emit(MascotBus.State.ERROR, "error")
    }

    private fun showSummary(title: String, body: String) {
        status("✅ $title 완료")
        MascotBus.emit(MascotBus.State.DONE, "done")
        summaryListener?.invoke(title, body)
    }

    fun stop() {
        currentJob?.cancel()
        currentJob = null
        status("⏹ 멈췄어요")
        MascotBus.emit(MascotBus.State.IDLE, "ack")
    }

    fun isBusy(): Boolean = currentJob?.isActive == true

    fun run(context: Context, rawCommand: String, geminiMode: Boolean) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        currentJob?.cancel()
        val ctx = context.applicationContext
        MascotBus.emit(MascotBus.State.WORKING, "ack")

        // 0) "다시 해줘" / "아까 그거" → 마지막으로 성공한 명령(로컬 기억)을 재실행
        if (IntentDetector.isRepeat(cmd)) {
            val last = CommandMemory.last(ctx)
            if (last == null) {
                status("🔁 아직 기억한 성공 명령이 없어요. 한 번 성공한 명령부터 기억해요")
                return
            }
            status("🔁 기억한 명령을 다시 실행: ${last.command}")
            run(context, last.command, geminiMode)
            return
        }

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
                MascotBus.emit(MascotBus.State.DONE, "done")
                summaryListener?.invoke("예약 알림", msg)
            }
            return
        }

        // 3) AI 모드가 켜져 있고 키가 있으면 화면을 보고 멀티스텝으로 조종
        val key = Prefs.getApiKey(ctx)
        val useGemini = geminiMode && key.isNotBlank()
        if (!useGemini) {
            // 3-a) 기본 오프라인 모드: 복합 명령이면 순서대로 실행
            val parts = splitCompound(cmd)
            if (parts.size > 1) {
                currentJob = scope.launch { runCompoundBasic(ctx, parts) }
                return
            }
            val basic = runBasic(ctx, cmd)
            if (basic != null) {
                if (isSuccess(basic)) CommandMemory.remember(ctx, cmd)
                status(basic)
                MascotBus.emit(if (isSuccess(basic)) MascotBus.State.DONE else MascotBus.State.ERROR, if (isSuccess(basic)) "done" else "error")
                return
            }
            // 기억해 둔 비슷한 성공 명령이 있으면 힌트로 남긴다 (상세 로그)
            val similar = CommandMemory.findSimilar(ctx, cmd)
            if (similar != null && similar.command != cmd) {
                fail(ErrorCards.UNKNOWN, "\"$cmd\" (비슷한 기억: \"${similar.command}\")")
                return
            }
            if (key.isBlank()) {
                fail(ErrorCards.UNKNOWN, "\"$cmd\" (키 없음 · 오프라인 기본 명령 아님)")
                return
            }
            currentJob = scope.launch { runVision(ctx, key, cmd) }
            return
        }
        currentJob = scope.launch { runVision(ctx, key, cmd) }
    }

    private fun isSuccess(msg: String): Boolean =
        !msg.startsWith("⚠") && !msg.startsWith("❓") && !msg.contains("찾지 못했어요") && !msg.contains("못 했어요")

    // ---------------------------------------------------------------------
    // 복합 명령 분리 ("유튜브 켜서 / 들어가서 / 틀어줘", "하고, 다음에, 그리고, ,")
    // ---------------------------------------------------------------------

    private val softConnector = Regex(
        "\\s*(?:,|，|그\\s*리고|그\\s*다음(?:에)?|다음\\s*에|이어서|한\\s*다음(?:에)?|한\\s*뒤(?:에)?|후에|그\\s*후(?:에)?)\\s*"
    )

    // "켜서", "들어가서", "검색하고", "눌러서" 처럼 동작이 이어지는 어미 뒤에서 나눈다. (뒤에 공백이 있을 때만)
    private val verbConnector = Regex(
        "(?:들어가서|들어가고|검색해서|검색하고|입력해서|입력하고|실행해서|실행하고|열어서|열고|틀어서|틀고|켜서|켜고|눌러서|누르고|찾아서|찾고|가서|가고|보고|놓고|해서|하고)(?=\\s)"
    )

    /** "유튜브 켜서 어떤 채널 들어가서 최근 영상 틀어줘" 같은 복합 명령을 순서대로 나눈다. 나눌 게 없으면 [원문]. */
    fun splitCompound(raw: String): List<String> {
        val t = raw.trim().trimEnd('.', '!', '?', '~')
        if (t.isEmpty()) return emptyList()
        var marked = softConnector.replace(t, "‖")
        marked = verbConnector.replace(marked) { it.value + "‖" }
        val out = ArrayList<String>()
        for (p in marked.split("‖")) {
            val c = p.trim().trim(',', '.', '!', '?', '~', ' ')
            if (c.isNotEmpty()) out.add(c)
        }
        return out.take(8).ifEmpty { listOf(t) }
    }

    private suspend fun runCompoundBasic(ctx: Context, parts: List<String>) {
        val results = ArrayList<String>()
        for ((i, part) in parts.withIndex()) {
            currentCoroutineContext().ensureActive()
            status("⚡ (${i + 1}/${parts.size}) $part")
            val r = runBasic(ctx, part) ?: "❓ '$part' — 아직 모르는 명령이에요"
            results.add("${i + 1}. $part → $r")
            delay(650)
        }
        val allOk = results.none { it.contains("❓") || it.contains("⚠") }
        status(if (allOk) "✅ 연속 명령 완료 (${parts.size}단계)" else "⚠ 일부 단계는 실행하지 못했어요")
        MascotBus.emit(if (allOk) MascotBus.State.DONE else MascotBus.State.ERROR, if (allOk) "done" else "error")
        summaryListener?.invoke("연속 명령", results.joinToString("\n"))
    }

    // ---------------------------------------------------------------------
    // Gemini AI 멀티스텝 루프 (최대 6단계)
    // ---------------------------------------------------------------------

    private suspend fun runVision(ctx: Context, key: String, cmd: String) {
        val svc = WingTapAccessibilityService.instance
        if (svc == null) {
            fail(ErrorCards.PERMISSION, "접근성 서비스가 꺼져 있음")
            return
        }
        val history = ArrayList<String>()
        val maxSteps = MAX_AI_STEPS
        val hint = CommandMemory.promptHint(ctx)
        val override = Prefs.getEngineOverride(ctx)
        val model = Prefs.getGeminiModel(ctx)
        var lastSay = ""
        try {
            for (step in 1..maxSteps) {
                currentCoroutineContext().ensureActive()
                status("📸 화면을 보고 있어요… ($step/$maxSteps)")
                val bmp = svc.captureScreenSuspend()
                if (bmp == null) {
                    fail(ErrorCards.PERMISSION, "captureScreen 실패 (step $step)")
                    return
                }
                MascotBus.emit(MascotBus.State.WORKING, "thinking")
                status("🤖 ${GeminiClient.engineName(key, override)}가 생각 중… ($step/$maxSteps)")
                val result = withContext(Dispatchers.IO) {
                    GeminiClient.visionCommand(key, cmd, bmp, history, step, maxSteps, hint, override, model)
                }
                if (result.errorKind != null) {
                    // result.say는 이미 짧은 한국어 한 줄 오류 안내
                    WingTapLog.log("vision", "step $step error(${result.errorKind}): ${result.say}")
                    status("⚠️ ${result.say}")
                    errorListener?.invoke(ErrorCards.stripPrefix(result.say))
                    MascotBus.emit(MascotBus.State.ERROR, "error")
                    return
                }
                if (result.say.isNotBlank()) {
                    lastSay = result.say
                    status("💬 ${result.say.replace("\n", " ").take(120)}")
                }
                if (result.done || (result.actions.isEmpty() && result.say.isNotBlank())) {
                    val msg = result.say.ifBlank { lastSay.ifBlank { "다 했어요!" } }
                    CommandMemory.remember(ctx, cmd)
                    val body = buildString {
                        append("✅ ").append(msg)
                        if (history.isNotEmpty()) {
                            append("\n\n")
                            append(history.joinToString("\n"))
                        }
                    }
                    showSummary("명령 완료", body)
                    return
                }
                if (result.actions.isEmpty()) {
                    fail(ErrorCards.PARSE, "빈 actions: ${result.say.take(120)}")
                    return
                }
                for (a in result.actions) {
                    currentCoroutineContext().ensureActive()
                    executeAction(ctx, svc, a)
                    if (result.say.isNotBlank()) status("💬 ${result.say.replace("\n", " ").take(120)}")
                    delay(delayAfter(a))
                }
                history.add("$step. ${result.say.ifBlank { describeActions(result.actions) }}")
                MascotBus.emit(MascotBus.State.WORKING, "working")
                delay(550)
            }
            // 최대 단계까지 실행했지만 done이 오지 않은 경우
            val body = buildString {
                append("⏱ ${maxSteps}단계까지 실행했어요.")
                if (lastSay.isNotBlank()) append(" ").append(lastSay)
                if (history.isNotEmpty()) append("\n\n").append(history.joinToString("\n"))
            }
            showSummary("명령 완료", body)
            val line = ErrorCards.of(ErrorCards.MAX_STEPS)
            WingTapLog.log("vision", "max_steps 도달: $cmd")
            status("⚠️ $line")
            errorListener?.invoke(line)
            MascotBus.emit(MascotBus.State.ERROR, "error")
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 사용자가 ■ 중지 → stop()에서 상태를 바꾼다
            throw e
        } catch (e: Exception) {
            WingTapLog.logException("vision", e)
            fail(ErrorCards.DEFAULT)
        }
    }

    private fun describeActions(actions: List<UiAction>): String = actions.joinToString(", ") { a ->
        when (a) {
            is UiAction.Tap -> if (a.longPress) "길게 누르기 ${a.label}" else "탭 ${a.label}"
            is UiAction.Swipe -> "스와이프 ${a.label}"
            is UiAction.Text -> "입력 '${a.text.take(20)}'"
            is UiAction.Global -> "전역 ${a.action}"
            is UiAction.Wait -> "대기 ${a.ms}ms"
        }
    }

    private fun executeAction(ctx: Context, svc: WingTapAccessibilityService, a: UiAction) {
        when (a) {
            is UiAction.Tap -> svc.performTap(a.x, a.y, a.label.ifBlank { Characters.bubble(ctx, "click") }, a.longPress)
            is UiAction.Swipe -> svc.performSwipe(a.x1, a.y1, a.x2, a.y2, a.label.ifBlank { Characters.bubble(ctx, "scroll") })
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
        is UiAction.Tap -> 450
        is UiAction.Swipe -> 600
        is UiAction.Text -> 350
        is UiAction.Global -> 750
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

    private fun openUrl(context: Context, url: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun searchQuery(raw: String): String {
        var q = raw
        q = Regex("^(유튜브|youtube|구글|google|네이버|naver)(에서|으로|로|에)?\\s*").replace(q, "")
        q = Regex("\\s*(검색해\\s*줘|검색해|검색|찾아\\s*줘|찾아|틀어\\s*줘|틀어|들려\\s*줘|들려|보여\\s*줘|보여|재생해\\s*줘|재생|켜\\s*줘|켜|열어\\s*줘|열어)\\s*$").replace(q, "")
        q = q.trim().trim('"', '\'', '“', '”', '‘', '’', ' ', ',')
        return q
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

        // 검색: "유튜브에서 로블록스 검색해줘" / "구글에 날씨 검색" / "네이버에 ..."
        val wantsSearch = has("검색", "찾아", "틀어", "재생", "들려")
        if (wantsSearch) {
            val q = searchQuery(raw.trim())
            if (has("유튜브", "youtube", "유튜")) {
                if (q.isBlank()) {
                    launchApp(context, "com.google.android.youtube")
                    return "🚀 유튜브를 켰어요"
                }
                val url = "https://www.youtube.com/results?search_query=" + Uri.encode(q)
                return if (openUrl(context, url)) "🔎 유튜브에서 '$q' 검색을 열었어요" else "⚠️ 유튜브를 열지 못했어요"
            }
            if (has("구글", "google") && q.isNotBlank()) {
                val url = "https://www.google.com/search?q=" + Uri.encode(q)
                return if (openUrl(context, url)) "🔎 구글에서 '$q' 검색을 열었어요" else "⚠️ 브라우저를 열지 못했어요"
            }
            if (has("네이버", "naver") && q.isNotBlank()) {
                val url = "https://search.naver.com/search.naver?query=" + Uri.encode(q)
                return if (openUrl(context, url)) "🔎 네이버에서 '$q' 검색을 열었어요" else "⚠️ 브라우저를 열지 못했어요"
            }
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
