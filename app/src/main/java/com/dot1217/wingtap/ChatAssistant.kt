package com.dot1217.wingtap

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NotesStore {
    fun list(ctx: Context): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        try {
            val arr = JSONArray(Prefs.getString(ctx.applicationContext, Prefs.NOTES_KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(o.optLong("time") to o.optString("text"))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun add(ctx: Context, text: String): Int {
        val l = list(ctx).toMutableList()
        l.add(System.currentTimeMillis() to text)
        val trimmed = l.takeLast(50)
        val arr = JSONArray()
        for ((t, s) in trimmed) {
            arr.put(JSONObject().put("time", t).put("text", s))
        }
        Prefs.putString(ctx.applicationContext, Prefs.NOTES_KEY, arr.toString())
        return trimmed.size
    }

    fun clear(ctx: Context) {
        Prefs.putString(ctx.applicationContext, Prefs.NOTES_KEY, "[]")
    }
}

object IntentDetector {
    fun isNotificationSummary(raw: String): Boolean {
        val s = raw.replace(" ", "").lowercase()
        if (s.contains("알림창") || s.contains("알림패널") || s.contains("알림내려")) return false
        if (!s.contains("알림") && !s.contains("noti")) return false
        return s.contains("요약") || s.contains("정리") || s.contains("보여") || s.contains("뭐") ||
            s.contains("확인") || s.contains("목록") || s == "알림"
    }

    fun isReminder(raw: String): Boolean {
        val s = raw.replace(" ", "")
        val cue = listOf("알려", "리마인", "깨워", "알람", "맞춰", "알림해", "알림줘", "시켜줘", "시켜").any { s.contains(it) }
        return cue && ReminderParser.parse(raw) != null
    }

    /** "다시 해줘" / "아까 그거" 처럼 마지막 성공 명령을 되풀이하는 말. */
    fun isRepeat(raw: String): Boolean {
        val s = raw.replace(" ", "").lowercase().trimEnd('.', '!', '?', '~')
        return s in setOf("다시해줘", "다시해", "또해줘", "다시한번", "아까그거", "아까그거다시", "방금그거", "방금그거다시", "이전명령", "마지막명령")
    }
}

object NotificationSummarizer {
    fun buildPrompt(list: List<AppNotification>): String {
        val sb = StringBuilder()
        sb.append("너는 스마트폰 알림을 깔끔하게 정리해 주는 한국어 비서다. 이모지를 적절히 섞어 보기 좋게 정리해라.\n")
        sb.append("아래는 최근 순으로 모은 스마트폰 알림 목록이다. 다음 형식으로 답해라:\n")
        sb.append("1) 맨 위에 '한 줄 요약' (지금 꼭 봐야 할 것 중심 1~2문장)\n")
        sb.append("2) '중요 / 확인 필요' 와 '그냥 알림'으로 나눠서 정리\n")
        sb.append("3) 앱별로 묶어 각 앱의 개수와 핵심 내용을 짧게 정리\n")
        sb.append("4) 같은 내용의 반복 알림은 하나로 합쳐라\n")
        sb.append("목록에 없는 내용은 지어내지 마라. 광고성 알림은 '(광고)'라고 표시해라. 전체 300단어 이내.\n\n")
        sb.append("알림 목록:\n")
        for (n in list.take(40)) {
            val t = SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date(n.time))
            sb.append("- [").append(t).append("] ").append(n.appName).append(" | ")
                .append(n.title.replace("\n", " ")).append(" | ")
                .append(n.text.replace("\n", " ")).append("\n")
        }
        return sb.toString()
    }

    suspend fun summarize(context: Context, preferAi: Boolean = true): String {
        val list = NotificationStore.snapshot(context)
        if (list.isEmpty()) return NotificationStore.offlineSummary(list)
        val key = Prefs.getApiKey(context)
        if (preferAi && key.isNotBlank()) {
            val engine = GeminiClient.engineName(key, Prefs.getEngineOverride(context))
            val (ok, body) = withContext(Dispatchers.IO) {
                GeminiClient.generatePlain(
                    key, buildPrompt(list),
                    engineOverride = Prefs.getEngineOverride(context),
                    geminiModel = Prefs.getGeminiModel(context)
                )
            }
            if (ok && body.isNotBlank()) return "🤖 $engine 알림 요약\n\n" + body.trim()
            // body는 이미 짧은 한국어 한 줄 오류 안내
            return "⚠️ ${ErrorCards.stripPrefix(ErrorCards.friendly(body))}\n0원 기본 요약으로 대신 정리했어요.\n\n" +
                NotificationStore.offlineSummary(list)
        }
        return NotificationStore.offlineSummary(list)
    }
}

object ChatAssistant {

    fun tryReminder(ctx: Context, raw: String): String? {
        val p = ReminderParser.parse(raw) ?: return null
        val r = ReminderStore.add(ctx, p.triggerAt, p.message)
        ReminderScheduler.ensureChannel(ctx)
        val ok = ReminderScheduler.schedule(ctx, r)
        val whenText = SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(Date(r.triggerAt))
        return if (ok) {
            "${Characters.line(ctx, "done")}\n⏰ 예약 알림을 등록했어요!\n· 시간: $whenText\n· 내용: ${r.message}\n시간이 되면 알림으로 알려줄게!"
        } else {
            "${Characters.line(ctx, "error")}\n⚠️ 예약 알림을 걸지 못했어요. 알림 권한을 확인해 주세요."
        }
    }

    fun reminderLine(r: Reminder): String {
        val whenText = SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(Date(r.triggerAt))
        return "· $whenText — ${r.message}"
    }

    fun helpText(ctx: Context): String =
        "🪽 WingTap 사용법\n" +
            "· 🔔 \"알림 요약해줘\" — 모아둔 알림을 정리해 줘\n" +
            "· ⏰ \"10분 뒤에 물 마시라고 알려줘\", \"오후 7시에 게임하라고 알려줘\" — 예약 알림\n" +
            "· 📝 \"메모해줘: 수학 숙제 12쪽\" / \"메모 보여줘\" — 메모 저장·확인\n" +
            "· 🚀 \"유튜브 켜\", \"크롬 켜\", \"카톡 켜\", \"설정 켜\" — 앱 실행\n" +
            "· ⬅️ \"뒤로 가\", \"홈으로\", \"위로 올려\", \"아래로 내려\", \"화면 꺼\" — 폰 조종\n" +
            "· 🤖 Gemini(AIza…/AQ.…), Groq(gsk_…), OpenRouter(sk-or-…), OpenAI(sk-…) 키를 넣으면 화면을 보고 버튼을 눌러 주는 AI 모드 + 대화가 돼!\n" +
            "· 🎭 설정에서 캐릭터를 바꾸면 말투와 색이 바뀌어 (지금은 ${Characters.current(ctx).name})."

    fun greeting(ctx: Context): String {
        val ch = Characters.current(ctx)
        return "${ch.name} ${ch.glyph}: ${Characters.line(ctx, "greeting")}\n\n\"알림 요약해줘\", \"10분 뒤에 물 마시라고 알려줘\", \"메모해줘: 수학 숙제 12쪽\" 처럼 말해 봐!"
    }

    private fun offlineFallback(ctx: Context): String {
        val ch = Characters.current(ctx)
        return "${Characters.line(ctx, "greeting")}\n" +
            "지금은 AI API 키가 없어서 오프라인으로 답하고 있어.\n" +
            "이런 건 바로 해줄 수 있어:\n" +
            "· 🔔 \"알림 요약해줘\" — 모아둔 알림 정리\n" +
            "· ⏰ \"10분 뒤에 물 마시라고 알려줘\" — 예약 알림\n" +
            "· 📝 \"메모해줘: 수학 숙제 12쪽\" — 메모 저장\n" +
            "· 📋 \"메모 보여줘\" — 메모 확인\n" +
            "· 🚀 \"유튜브 켜\", \"뒤로 가\", \"위로 올려\" — 폰 조종\n" +
            "더 똑똑한 대화를 원하면 WingTap 메인 화면에서 Gemini(AIza…/AQ.…), Groq(gsk_…), OpenRouter(sk-or-…), OpenAI(sk-…) API 키를 넣어 줘! (${ch.name}의 말투로 대화할게)"
    }

    private fun memoListText(ctx: Context): String {
        val notes = NotesStore.list(ctx)
        if (notes.isEmpty()) return "📝 저장된 메모가 없어요.\n\"메모해줘: 수학 숙제 12쪽\"처럼 말해 보세요!"
        val sb = StringBuilder("📝 내 메모 ${notes.size}개\n")
        val fmt = SimpleDateFormat("M/d HH:mm", Locale.KOREA)
        for ((t, s) in notes.reversed()) {
            sb.append("· [").append(fmt.format(Date(t))).append("] ").append(s).append("\n")
        }
        return sb.toString().trim()
    }

    private fun memoryText(ctx: Context): String {
        val list = CommandMemory.list(ctx)
        if (list.isEmpty()) return "🧠 아직 기억한 명령이 없어요. 명령이 성공하면 여기에 차곡차곡 기억해 둘게!"
        val sb = StringBuilder("🧠 기억한 명령 ${list.size}개\n")
        for (e in list.take(15)) sb.append("· ").append(e.command).append(" (").append(e.count).append("번)\n")
        sb.append("\n\"다시 해줘\"라고 하면 마지막 성공 명령을 다시 실행해!")
        return sb.toString().trim()
    }

    suspend fun reply(ctx: Context, userText: String): String {
        val text = userText.trim()
        if (text.isEmpty()) return ""
        val ch = Characters.current(ctx)
        val squash = text.replace(" ", "").lowercase()

        // 0) "다시 해줘" → 마지막 성공 명령을 로컬 기억에서 꺼내 다시 실행
        if (IntentDetector.isRepeat(text)) {
            val last = CommandMemory.last(ctx)
            if (last == null) return "🔁 아직 기억한 성공 명령이 없어요. 한 번 성공한 명령을 기억해 둘게!"
            val again = CommandProcessor.runBasic(ctx, last.command)
            return if (again != null) {
                if (!again.startsWith("⚠")) CommandMemory.remember(ctx, last.command)
                "🔁 기억한 명령을 다시 실행했어! (${last.command})\n$again"
            } else {
                "🔁 마지막 성공 명령은 \"${last.command}\" 이었어. 그대로 다시 말해 주면 실행할게!"
            }
        }

        // 0-b) 기억한 명령/기록 보여 주기
        if (squash.contains("기억한명령") || squash.contains("기억보여") || squash.contains("명령기록") || squash.contains("최근명령") || squash.contains("기억목록")) {
            return memoryText(ctx)
        }

        // 1) 예약 알림
        if (IntentDetector.isReminder(text)) {
            return tryReminder(ctx, text) ?: ""
        }

        // 2) 메모
        if (squash.startsWith("메모") || squash.contains("메모해") || squash.contains("기억해")) {
            if (squash.contains("지워") || squash.contains("삭제") || squash.contains("비워") || squash.contains("다지워")) {
                NotesStore.clear(ctx)
                return "🧹 메모를 모두 지웠어."
            }
            if (squash.contains("보여") || squash.contains("목록") || squash.contains("확인") || squash == "메모") {
                return memoListText(ctx)
            }
            val body = text
                .replace(Regex("^(메모해줘|메모해|메모해줘요|메모|기억해줘요|기억해줘|기억해)\\s*[:：]?\\s*"), "")
                .replace(Regex("\\s*(메모해줘요|메모해줘|메모해|기억해줘요|기억해줘|기억해)[.!~]*$"), "")
                .trim()
            if (body.isBlank()) return "📝 저장할 내용을 같이 적어 줘. 예) 메모해줘: 수학 숙제 12쪽"
            val count = NotesStore.add(ctx, body)
            return "${Characters.line(ctx, "done")}\n📝 메모 저장 완료! (지금 메모 ${count}개)\n\"$body\""
        }

        // 3) 알림 요약
        if (IntentDetector.isNotificationSummary(text)) {
            return NotificationSummarizer.summarize(ctx)
        }

        // 4) 간단한 오프라인 대화 (캐릭터 성향 반영)
        when {
            squash.contains("안녕") || squash == "하이" || squash == "hello" ->
                return "${ch.name} ${ch.glyph}: ${Characters.line(ctx, "greeting")}\n알림 요약, 예약 알림, 메모, 폰 조종 다 도와줄게. 뭐부터 해볼까?"
            squash.contains("몇시") || squash.contains("시간알려") ->
                return "🕐 지금은 " + SimpleDateFormat("a h시 mm분", Locale.KOREA).format(Date()) + " 이에요."
            squash.contains("오늘몇일") || squash.contains("무슨요일") || squash.contains("오늘이무슨") ->
                return "📅 오늘은 " + SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREA).format(Date()) + " 이에요."
            squash.contains("도움말") || squash == "help" || squash.contains("뭐할수있어") || squash.contains("뭐할줄") ->
                return helpText(ctx)
            squash.contains("고마워") || squash.contains("잘했") ->
                return "${Characters.line(ctx, "done")} 또 필요하면 불러 줘!"
        }

        // 5) 폰 조종 기본 명령 (앱 실행·뒤로·홈·스크롤·입력) — 복합 명령은 순서대로 실행
        val parts = CommandProcessor.splitCompound(text)
        if (parts.size > 1) {
            val lines = ArrayList<String>()
            for (p in parts) {
                lines.add(CommandProcessor.runBasic(ctx, p) ?: "❓ '$p' — 아직 모르는 명령이에요")
            }
            if (lines.none { it.contains("❓") || it.contains("⚠") }) CommandMemory.remember(ctx, text)
            return lines.joinToString("\n")
        }
        val basic = CommandProcessor.runBasic(ctx, text)
        if (basic != null) {
            if (!basic.startsWith("⚠")) CommandMemory.remember(ctx, text)
            return basic
        }

        // 6) AI 키가 있으면 캐릭터 성향대로 대화
        val key = Prefs.getApiKey(ctx)
        if (key.isNotBlank()) {
            val prompt = buildString {
                append("너는 초등학교 5학년 '시온'이의 안드로이드 비서 'WingTap'이야. ")
                append("지금은 마스코트 캐릭터 '${ch.name}'(${ch.glyph})로 말하는 중이야. ")
                append("캐릭터 성향: ${ch.persona.tone}. 말투: ${ch.persona.style}. ")
                if (ch.persona.style.contains("존댓말")) {
                    append("시온에게 정중한 존댓말로 짧고 차분하게 답해(2~4문장). ")
                } else {
                    append("시온에게 친구처럼 반말로 짧고 다정하게 답해(2~4문장). ")
                }
                append("이 대화는 시온이의 WingTap 앱 채팅창에서 온 거야. 이모지도 가끔 섞어. ")
                append("알림 요약, 예약 알림 등록, 메모 저장은 앱이 직접 처리하니 너는 일반 질문에 답하면 돼. ")
                append("지금 시각: ").append(SimpleDateFormat("yyyy년 M월 d일 (E) a h:mm", Locale.KOREA).format(Date())).append(". ")
                append("최근 모아둔 알림 수: ").append(NotificationStore.snapshot(ctx).size).append("개. ")
                val hint = CommandMemory.promptHint(ctx)
                if (hint.isNotBlank()) append(hint).append(" ")
                append("\n\n시온: ").append(text)
            }
            val engine = GeminiClient.engineName(key, Prefs.getEngineOverride(ctx))
            val (ok, answer) = withContext(Dispatchers.IO) {
                GeminiClient.generatePlain(
                    key, prompt,
                    engineOverride = Prefs.getEngineOverride(ctx),
                    geminiModel = Prefs.getGeminiModel(ctx)
                )
            }
            if (ok && answer.isNotBlank()) return "🤖 $answer"
            // answer는 이미 짧은 한국어 한 줄 오류 안내
            WingTapLog.log("chat", "reply fail ($engine): $answer")
            return "⚠️ ${ErrorCards.stripPrefix(ErrorCards.friendly(answer))}\n${Characters.line(ctx, "error")}\n오프라인으로 답할게.\n\n" + offlineFallback(ctx)
        }
        return offlineFallback(ctx)
    }
}
