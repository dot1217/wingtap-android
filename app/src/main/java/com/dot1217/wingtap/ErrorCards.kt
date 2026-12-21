package com.dot1217.wingtap

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 상세한 원인(영문 HTTP 오류·예외)은 파일(files/wingtap.log)에만 남기고,
 * 화면에는 PC v2.0과 같은 짧은 한국어 한 줄 오류 카드만 띄운다.
 */
object WingTapLog {
    private const val TAG = "WingTap"
    private const val FILE_NAME = "wingtap.log"
    private const val MAX_BYTES = 512 * 1024L
    private const val KEEP_CHARS = 200_000

    @Volatile
    private var appCtx: Context? = null

    fun init(ctx: Context) {
        if (appCtx == null) appCtx = ctx.applicationContext
    }

    @Synchronized
    fun log(kind: String, detail: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA).format(Date())
        val line = "[$stamp] [$kind] ${detail.replace("\n", " ").take(2000)}"
        try {
            Log.w(TAG, line)
        } catch (_: Exception) {
        }
        val ctx = appCtx ?: return
        try {
            val file = File(ctx.filesDir, FILE_NAME)
            file.appendText(line + "\n", Charsets.UTF_8)
            if (file.length() > MAX_BYTES) {
                val tail = file.readText(Charsets.UTF_8).takeLast(KEEP_CHARS)
                file.writeText(tail, Charsets.UTF_8)
            }
        } catch (_: Exception) {
        }
    }

    fun logException(kind: String, e: Throwable) {
        log(kind, "${e.javaClass.simpleName}: ${e.message ?: ""}\n${e.stackTrace.take(6).joinToString("\n") { "  at $it" }}")
    }

    fun recent(ctx: Context, maxLines: Int = 60): String {
        return try {
            val file = File(ctx.applicationContext.filesDir, FILE_NAME)
            if (!file.exists()) "아직 기록된 로그가 없어요." else {
                val lines = file.readLines(Charsets.UTF_8)
                lines.takeLast(maxLines).joinToString("\n").ifBlank { "아직 기록된 로그가 없어요." }
            }
        } catch (_: Exception) {
            "로그를 읽지 못했어요."
        }
    }

    fun logPath(ctx: Context): String {
        return try {
            File(ctx.applicationContext.filesDir, FILE_NAME).absolutePath
        } catch (_: Exception) {
            "wingtap.log"
        }
    }
}

object ErrorCards {
    const val NO_KEY = "no_key"
    const val AUTH = "auth"
    const val QUOTA = "quota"
    const val CREDIT = "credit"
    const val MODEL = "model"
    const val NETWORK = "network"
    const val PARSE = "parse"
    const val EMPTY = "empty"
    const val SERVER = "server"
    const val MAX_STEPS = "max_steps"
    const val UNKNOWN = "unknown"
    const val MIC = "mic"
    const val MIC_FAIL = "mic_fail"
    const val PERMISSION = "permission"
    const val STOPPED = "stopped"
    const val DEFAULT = "default"

    private val MESSAGES: Map<String, String> = mapOf(
        NO_KEY to "AI 키가 아직 없어요 — 설정에서 키를 넣어 주세요",
        AUTH to "키가 만료됐거나 잘못됐어요 — 설정에서 다시 넣어 주세요",
        QUOTA to "무료 한도를 잠깐 넘었어요 — 1분 뒤에 다시 해 볼까요?",
        CREDIT to "크레딧이 부족해요 — 다른 모델이나 키로 바꿔 볼까요?",
        MODEL to "AI 모델을 찾지 못했어요 — 설정에서 모델을 바꿔 주세요",
        NETWORK to "인터넷에 연결하지 못했어요 — 연결을 확인해 주세요",
        PARSE to "AI 답을 알아듣기 어려웠어요 — 한 번 더 해 볼까요?",
        EMPTY to "AI가 빈 답을 보냈어요 — 한 번 더 해 볼까요?",
        SERVER to "AI 서버가 잠깐 삐걱거려요 — 조금 뒤에 다시 해 볼까요?",
        MAX_STEPS to "6단계까지 했는데 아직 안 끝났어요 — 더 쉽게 말해 줄까요?",
        UNKNOWN to "아직 이 명령은 몰라요 — 다른 말로 해 볼까요?",
        MIC to "마이크를 쓸 수 없어요 — 글로 입력해도 똑같이 돼요",
        MIC_FAIL to "잘 못 들었어요 — 다시 한 번 말해 줄래요?",
        PERMISSION to "화면을 볼 수 없어요 — 접근성 권한을 켜 주세요",
        STOPPED to "멈췄어요. 다시 말해 주면 이어서 할게요.",
        DEFAULT to "잠깐 문제가 생겼어요 — 다시 해 볼까요?"
    )

    fun of(kind: String): String = MESSAGES[kind] ?: MESSAGES[DEFAULT]!!

    fun isKnownKind(s: String): Boolean = MESSAGES.containsKey(s.trim())

    /** 예외·원문 문자열을 오류 종류로 분류한다 (PC v2.0 classify_error와 같은 규칙). */
    fun kindOf(err: String?): String {
        val raw = err?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT
        if (MESSAGES.containsKey(raw)) return raw
        // 이미 바꾼 한 줄 안내 문구를 다시 분류해도 그대로 유지되게 한다
        MESSAGES.entries.firstOrNull { it.value == raw }?.let { return it.key }
        val text = raw.lowercase()
        if (listOf("402", "credit", "크레딧", "payment required", "insufficient").any { text.contains(it) }) return CREDIT
        if (listOf("429", "한도", "rate limit", "rate_limit", "quota", "too many requests").any { text.contains(it) }) return QUOTA
        if (listOf("404", "모델", "model_not_found", "not found", "does not exist", "not supported", "decommissioned", "no longer").any { text.contains(it) }) return MODEL
        if (listOf("401", "403", "api key", "api 키", "invalid_api_key", "unauthorized", "unauthenticated", "access_token_type", "권한").any { text.contains(it) }) return AUTH
        if (listOf("urlerror", "인터넷", "연결", "timed out", "timeout", "getaddrinfo", "connection", "network", "name or service", "unknownhost", "socket", "unable to resolve host", "connectexception").any { text.contains(it) }) return NETWORK
        if (listOf("json", "읽지 못", "형식이 예상", "알아듣", "해석").any { text.contains(it) }) return PARSE
        if (listOf("빈 답", "finish_reason", "finishreason", "empty").any { text.contains(it) }) return EMPTY
        if (listOf("키가 없", "키가 필요", "no_key").any { text.contains(it) }) return NO_KEY
        if (listOf("500", "502", "503", "서버 오류").any { text.contains(it) }) return SERVER
        return DEFAULT
    }

    /** 화면·말풍선에는 항상 짧고 다정한 한국어 한 줄만. */
    fun friendly(err: String?): String = of(kindOf(err))

    /** "⚠️" 없이 한 줄 카드 문구만 돌려준다. */
    fun stripPrefix(msg: String?): String =
        msg.orEmpty().trim().removePrefix("⚠️").removePrefix("⚠").trim()
}
