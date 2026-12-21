package com.dot1217.wingtap

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class UiAction {
    data class Tap(val x: Float, val y: Float, val label: String, val longPress: Boolean = false) : UiAction()
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val label: String) : UiAction()
    data class Text(val text: String) : UiAction()
    data class Global(val action: String) : UiAction()
    data class Wait(val ms: Long) : UiAction()
}

data class GeminiResult(
    val say: String,
    val actions: List<UiAction>,
    val done: Boolean = false,
    val errorKind: String? = null
)

object GeminiClient {
    private const val TAG = "WingTapGemini"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    const val DEFAULT_MODEL = "gemini-3.8-flash"
    // 2026년 12월 Google AI Studio 현역 안정(Stable) 모델 — 404(종료)면 이 순서로 자동 폴백
    val MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
    // 종료된 구세대 모델 — 저장돼 있으면 gemini-3.8-flash로 자동 마이그레이션
    val RETIRED_MODELS = setOf(
        "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro",
        "gemini-2.0-flash", "gemini-2.0-flash-lite",
        "gemini-1.5-flash", "gemini-1.5-flash-8b", "gemini-1.5-pro"
    )
    val ENGINE_OVERRIDES = listOf("auto", "Gemini", "Groq", "OpenRouter", "OpenAI")
    val ENGINE_LABELS = mapOf(
        "auto" to "자동 감지",
        "Gemini" to "Gemini",
        "Groq" to "Groq",
        "OpenRouter" to "OpenRouter",
        "OpenAI" to "OpenAI"
    )

    /** Groq (무료 키 gsk_... 로 시작) — OpenAI 호환 Chat Completions API */
    const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
    const val GROQ_VISION_MODEL = "qwen/qwen3.8-27b"
    const val GROQ_TEXT_MODEL = "openai/gpt-oss-120b"
    val GROQ_TEXT_MODELS = listOf(GROQ_TEXT_MODEL, "llama-3.3-70b-versatile")

    /** OpenRouter (sk-or-... 로 시작) — 비전·텍스트 모두 Gemini Flash, 무료 모델로 폴백 */
    const val OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions"
    val OPENROUTER_VISION_MODELS = listOf(
        "google/gemini-2.5-flash",
        "qwen/qwen3-vl-8b-instruct:free",
        "openai/gpt-4o-mini"
    )
    val OPENROUTER_TEXT_MODELS = listOf(
        "google/gemini-2.5-flash",
        "openai/gpt-4o-mini",
        "qwen/qwen3-vl-8b-instruct:free"
    )

    /** OpenAI (sk-... 로 시작, sk-or-·sk-ant- 제외) */
    const val OPENAI_URL = "https://api.openai.com/v1/chat/completions"
    const val OPENAI_VISION_MODEL = "gpt-4o-mini"
    const val OPENAI_TEXT_MODEL = "gpt-4o-mini"
    val OPENAI_TEXT_MODELS = listOf(OPENAI_TEXT_MODEL, "gpt-4.1-mini")

    private data class ChatConfig(
        val name: String,
        val url: String,
        val visionModels: List<String>,
        val textModels: List<String>,
        val jsonMode: Boolean,
        val extraHeaders: Map<String, String> = emptyMap()
    )

    /** gsk_ 로 시작하는 키는 Groq API 키로 자동 인식한다. */
    fun isGroqKey(apiKey: String): Boolean = apiKey.trim().startsWith("gsk_")

    /** sk-or- 로 시작하는 키는 OpenRouter API 키로 자동 인식한다. */
    fun isOpenRouterKey(apiKey: String): Boolean = apiKey.trim().startsWith("sk-or-")

    /** sk- 로 시작하는 키(OpenRouter sk-or- · Anthropic sk-ant- 제외)는 OpenAI API 키로 인식한다. */
    fun isOpenAIKey(apiKey: String): Boolean {
        val k = apiKey.trim()
        return k.startsWith("sk-") && !k.startsWith("sk-or-") && !k.startsWith("sk-ant-")
    }

    /** OpenAI 호환 Chat Completions API(Groq · OpenRouter · OpenAI) 키인지 판단. */
    fun isOpenAiCompatKey(apiKey: String): Boolean =
        isGroqKey(apiKey) || isOpenRouterKey(apiKey) || isOpenAIKey(apiKey)

    /** 키 접두사로 어느 AI 엔진을 쓸지 정한다. (gsk_ → Groq, sk-or- → OpenRouter, sk- → OpenAI, 그 외 → Gemini) */
    fun apiEngine(apiKey: String): String = when {
        isGroqKey(apiKey) -> "Groq"
        isOpenRouterKey(apiKey) -> "OpenRouter"
        isOpenAIKey(apiKey) -> "OpenAI"
        else -> "Gemini"
    }

    /** 설정에서 직접 고른 연결 방식(override)을 "auto"|"Gemini"|"Groq"|"OpenRouter"|"OpenAI" 로 정리한다. */
    fun normalizeOverride(value: String?): String {
        val v = value?.trim().orEmpty()
        return ENGINE_OVERRIDES.firstOrNull { it.equals(v, ignoreCase = true) } ?: "auto"
    }

    /** 자동이면 키 접두사로, 수동으로 골랐으면 그 엔진을 쓴다. */
    fun engineFor(apiKey: String, override: String = "auto"): String {
        val ov = normalizeOverride(override)
        if (ov != "auto") return ov
        return apiEngine(apiKey)
    }

    /** 키와 수동 선택을 함께 반영한 엔진 이름. */
    fun engineName(apiKey: String, override: String = "auto"): String = engineFor(apiKey, override)

    /** 종료된 구모델(gemini-2.5-flash·gemini-2.0-flash 등)인지 판단. */
    fun isRetiredModel(model: String?): Boolean {
        val m = model?.trim()?.lowercase().orEmpty()
        if (m.isEmpty()) return true
        if (MODELS.contains(m)) return false
        if (RETIRED_MODELS.contains(m)) return true
        return Regex("^gemini-[12](?:[.\\-]|\$)").containsMatchIn(m)
    }

    /** 저장된 모델이 구모델이거나 비어 있으면 최신 기본 모델(gemini-3.8-flash)로 바꾼다. */
    fun migrateModel(model: String?): String {
        val m = model?.trim().orEmpty()
        return if (isRetiredModel(m)) DEFAULT_MODEL else m
    }

    /** 요청 모델 → 404(종료·없음)면 gemini-3.8-flash → 3.6-flash → 3.5-flash-lite 순으로 폴백. */
    fun modelCandidates(model: String?): List<String> {
        val m = migrateModel(model)
        val idx = MODELS.indexOf(m)
        return if (idx >= 0) MODELS.drop(idx) else listOf(m) + MODELS.filter { it != m }
    }

    /** UI 상태에 표시할 엔진별 모델 안내. */
    fun modelInfo(apiKey: String, override: String = "auto", geminiModel: String = DEFAULT_MODEL): String {
        return when (engineFor(apiKey, override)) {
            "Groq" -> "비전 $GROQ_VISION_MODEL · 텍스트 $GROQ_TEXT_MODEL"
            "OpenRouter" -> "${OPENROUTER_VISION_MODELS[0]} → 무료 qwen3-vl-8b:free 폴백"
            "OpenAI" -> OPENAI_TEXT_MODEL
            else -> {
                val c = modelCandidates(geminiModel)
                if (c.size > 1) "${c[0]} (폴백 ${c.drop(1).joinToString(" → ")})" else c[0]
            }
        }
    }

    private fun chatConfig(apiKey: String, override: String = "auto"): ChatConfig? = when (engineFor(apiKey, override)) {
        "Groq" -> ChatConfig(
            "Groq", GROQ_URL, listOf(GROQ_VISION_MODEL), GROQ_TEXT_MODELS, jsonMode = true
        )
        "OpenRouter" -> ChatConfig(
            "OpenRouter", OPENROUTER_URL, OPENROUTER_VISION_MODELS, OPENROUTER_TEXT_MODELS,
            jsonMode = false,
            extraHeaders = mapOf(
                "HTTP-Referer" to "https://dot1217.github.io/wingtap/",
                "X-Title" to "WingTap"
            )
        )
        "OpenAI" -> ChatConfig(
            "OpenAI", OPENAI_URL, listOf(OPENAI_VISION_MODEL), OPENAI_TEXT_MODELS, jsonMode = true
        )
        else -> null
    }

    /** Plain text request (chat / notification summary). Returns (success, textOrFriendlyError). */
    fun generatePlain(
        apiKey: String,
        prompt: String,
        engineOverride: String = "auto",
        geminiModel: String = DEFAULT_MODEL
    ): Pair<Boolean, String> {
        val key = apiKey.trim()
        if (key.isBlank()) return false to ErrorCards.of(ErrorCards.NO_KEY)
        val chat = chatConfig(key, engineOverride)
        if (chat != null) {
            val body = JSONObject()
                .put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
                )
                .put("temperature", 0.3)
                .put("max_completion_tokens", 1200)
            val (ok, text) = callOpenAiCompat(key, chat, body, chat.textModels)
            if (ok) return true to text
            WingTapLog.log("ai", "generatePlain ${chat.name}: $text")
            return false to ErrorCards.friendly(text)
        }
        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", 1200))
            .toString()
        val (ok, text) = callWithModels(key, body, geminiModel)
        if (ok) return true to text
        WingTapLog.log("ai", "generatePlain Gemini: $text")
        return false to ErrorCards.friendly(text)
    }

    /** Vision multi-step request: screenshot + overall goal + history -> say + actions + done. */
    fun visionCommand(
        apiKey: String,
        command: String,
        screen: Bitmap,
        history: List<String> = emptyList(),
        step: Int = 1,
        maxSteps: Int = 6,
        memoryHint: String = "",
        engineOverride: String = "auto",
        geminiModel: String = DEFAULT_MODEL
    ): GeminiResult {
        val key = apiKey.trim()
        if (key.isBlank()) return GeminiResult(ErrorCards.of(ErrorCards.NO_KEY), emptyList(), errorKind = ErrorCards.NO_KEY)
        val prompt = buildString {
            append("너는 안드로이드 스마트폰을 대신 조종하는 비서 'WingTap'이다.\n")
            append("첨부된 이미지는 지금 폰 화면 스크린샷이다. 사용자의 목표를 끝까지 이루기 위해 '이번 단계'에서 할 동작을 JSON 하나로만 답해라. 설명 문장 없이 JSON만 출력해라.\n")
            append("전체 목표: ").append(command).append("\n")
            append("현재 단계: ").append(step).append(" / ").append(maxSteps).append("\n")
            if (history.isEmpty()) {
                append("지금까지 한 동작: (아직 없음)\n")
            } else {
                append("지금까지 한 동작:\n")
                for (h in history.takeLast(8)) append("- ").append(h).append("\n")
            }
            if (memoryHint.isNotBlank()) append(memoryHint).append("\n")
            append("좌표는 화면 전체 기준 0~1000 정수로 정규화한다. (0,0)=왼쪽 위, (1000,1000)=오른쪽 아래.\n")
            append("출력 형식: {\"say\":\"사용자에게 할 짧은 한국어 한마디\",\"actions\":[...]}\n")
            append("가능한 action:\n")
            append("{\"type\":\"tap\",\"x\":500,\"y\":300,\"label\":\"누르는 대상\"}\n")
            append("{\"type\":\"longpress\",\"x\":500,\"y\":300,\"label\":\"대상\"}\n")
            append("{\"type\":\"swipe\",\"x1\":500,\"y1\":800,\"x2\":500,\"y2\":200,\"label\":\"위로 스크롤\"}\n")
            append("{\"type\":\"text\",\"text\":\"입력할 글자\"}  (이미 입력창을 눌러 커서가 있는 상태에서 글자를 넣는다)\n")
            append("{\"type\":\"back\"} {\"type\":\"home\"} {\"type\":\"recents\"}\n")
            append("{\"type\":\"wait\",\"ms\":1000}\n")
            append("규칙:\n")
            append("- 전체 목표를 다 끝냈으면 {\"say\":\"다 했어요!\",\"done\":true,\"actions\":[]} 로 답해라. 아직 할 일이 남았으면 \"done\":false.\n")
            append("- actions는 이번 단계에서 실행할 동작 1~5개.\n")
            append("- 앱을 여는 등 화면이 바뀔 동작 뒤에는 {\"type\":\"wait\",\"ms\":1500}을 넣는다.\n")
            append("- 글자를 입력해야 하면 먼저 입력창을 tap하고 wait를 넣은 다음 text를 넣는다.\n")
            append("- 화면에서 확실히 보이지 않는 것은 누르지 마라. 못 찾았으면 say로 설명만 해라.\n")
            append("- 같은 동작을 반복하지 마라. 지금까지 한 동작을 보고 다음 단계로 나아가라.\n")
            append("- 답은 반드시 위 JSON 형식 하나만. 마크다운 코드블록 금지.\n")
            append("예시: {\"say\":\"유튜브를 열게요\",\"done\":false,\"actions\":[{\"type\":\"tap\",\"x\":...},{\"type\":\"wait\",\"ms\":1500}]}\n")
        }
        val imageBase64 = bitmapToBase64Jpeg(screen)
        val chat = chatConfig(key, engineOverride)
        if (chat != null) {
            // OpenAI 호환 비전(Groq · OpenRouter · OpenAI): image_url 에 data:image/jpeg;base64,... 전달
            val content = JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")
                    )
                )
            val chatBody = JSONObject()
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
                .put("temperature", 0.1)
                .put("max_completion_tokens", 2048)
            if (chat.jsonMode) chatBody.put("response_format", JSONObject().put("type", "json_object"))
            val (ok, text) = callOpenAiCompat(key, chat, chatBody, chat.visionModels)
            if (!ok) {
                WingTapLog.log("ai", "vision ${chat.name}: $text")
                return GeminiResult(ErrorCards.friendly(text), emptyList(), errorKind = ErrorCards.kindOf(text))
            }
            return parseResult(text)
                ?: run {
                    WingTapLog.log("ai", "vision ${chat.name} parse fail: ${text.take(400)}")
                    GeminiResult(ErrorCards.of(ErrorCards.PARSE), emptyList(), errorKind = ErrorCards.PARSE)
                }
        }
        val parts = JSONArray()
        parts.put(JSONObject().put("text", prompt))
        parts.put(
            JSONObject().put(
                "inline_data",
                JSONObject().put("mime_type", "image/jpeg").put("data", imageBase64)
            )
        )
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("temperature", 0.1).put("responseMimeType", "application/json")
            )
            .toString()
        val (ok, text) = callWithModels(key, body, geminiModel)
        if (!ok) {
            WingTapLog.log("ai", "vision Gemini: $text")
            return GeminiResult(ErrorCards.friendly(text), emptyList(), errorKind = ErrorCards.kindOf(text))
        }
        return parseResult(text)
            ?: run {
                WingTapLog.log("ai", "vision Gemini parse fail: ${text.take(400)}")
                GeminiResult(ErrorCards.of(ErrorCards.PARSE), emptyList(), errorKind = ErrorCards.PARSE)
            }
    }

    /** OpenAI 호환 Chat Completions 호출(Groq · OpenRouter · OpenAI). 모델을 순서대로 시도하고 (success, textOrRawError)를 돌려준다. */
    private fun callOpenAiCompat(
        apiKey: String,
        chat: ChatConfig,
        body: JSONObject,
        models: List<String>
    ): Pair<Boolean, String> {
        var lastError = "알 수 없는 오류"
        for (model in models) {
            try {
                val payload = JSONObject(body.toString()).put("model", model).toString()
                val (code, resp) = postChat(chat.url, apiKey, payload, chat.extraHeaders)
                if (code in 200..299) {
                    val text = extractChatText(resp)
                    if (text.isNotBlank()) return true to text
                    lastError = "빈 답 (empty response)"
                    continue
                }
                lastError = "HTTP $code " + errorMessage(resp)
                Log.w(TAG, "${chat.name} $model -> $lastError")
                val low = lastError.lowercase()
                val modelMissing = (code == 400 || code == 404) &&
                    (low.contains("model_not_found") || low.contains("does not exist") || low.contains("not found") ||
                        low.contains("decommissioned") || low.contains("no longer supported") ||
                        low.contains("not a valid model"))
                if (modelMissing) continue
                // 크레딧 부족(402)·모델 없음(404)이면 다음 모델(무료 모델 포함)로 폴백
                if (code == 402 || code == 404) continue
                return false to lastError
            } catch (e: Exception) {
                lastError = (e.message ?: e.javaClass.simpleName) + " (" + e.javaClass.simpleName + ")"
                Log.w(TAG, "${chat.name} $model failed", e)
            }
        }
        return false to lastError
    }

    private fun postChat(
        url: String,
        apiKey: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            for ((k, v) in extraHeaders) setRequestProperty(k, v)
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to resp
        } finally {
            conn.disconnect()
        }
    }

    private fun extractChatText(resp: String): String {
        return try {
            val root = JSONObject(resp)
            val choices = root.optJSONArray("choices") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until choices.length()) {
                val msg = choices.optJSONObject(i)?.optJSONObject("message") ?: continue
                when (val content = msg.opt("content")) {
                    is String -> sb.append(content)
                    is JSONArray -> {
                        for (j in 0 until content.length()) {
                            val part = content.optJSONObject(j) ?: continue
                            sb.append(part.optString("text"))
                        }
                    }
                }
            }
            sb.toString().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun callWithModels(apiKey: String, body: String, geminiModel: String = DEFAULT_MODEL): Pair<Boolean, String> {
        var lastError = "알 수 없는 오류"
        for (model in modelCandidates(geminiModel)) {
            val url = BASE + model + ":generateContent"
            try {
                val (code, resp) = post(url, apiKey, body)
                if (code in 200..299) {
                    val text = extractText(resp)
                    if (text.isNotBlank()) return true to text
                    lastError = "빈 답 (empty response)"
                    continue
                }
                lastError = "HTTP $code " + errorMessage(resp)
                Log.w(TAG, "$model -> $lastError")
                if (code == 400 && lastError.contains("API key", true)) return false to lastError
                // 404(모델 없음·종료) 또는 400의 모델 관련 오류면 다음 현역 모델로 폴백
                if (isModelMissing(code, lastError)) continue
                return false to lastError
            } catch (e: Exception) {
                lastError = (e.message ?: e.javaClass.simpleName) + " (" + e.javaClass.simpleName + ")"
                Log.w(TAG, "$model failed", e)
            }
        }
        return false to lastError
    }

    /** Gemini 가 모델을 찾지 못했거나(404) 종료되어 더 이상 지원하지 않는 응답인지 판단한다. */
    internal fun isModelMissing(code: Int, message: String): Boolean {
        if (code == 404) return true
        if (code != 400) return false
        val low = message.lowercase()
        return low.contains("not found") || low.contains("not supported") || low.contains("decommissioned") ||
            low.contains("no longer") || low.contains("deprecated") || low.contains("invalid model")
    }

    private fun post(url: String, apiKey: String, body: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to resp
        } finally {
            conn.disconnect()
        }
    }

    private fun extractText(resp: String): String {
        return try {
            val root = JSONObject(resp)
            val cands = root.optJSONArray("candidates") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until cands.length()) {
                val content = cands.optJSONObject(i)?.optJSONObject("content") ?: continue
                val parts = content.optJSONArray("parts") ?: continue
                for (j in 0 until parts.length()) {
                    sb.append(parts.optJSONObject(j)?.optString("text").orEmpty())
                }
            }
            sb.toString().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun errorMessage(resp: String): String {
        return try {
            JSONObject(resp).optJSONObject("error")?.optString("message")?.take(200) ?: resp.take(200)
        } catch (_: Exception) {
            resp.take(200)
        }
    }

    private fun bitmapToBase64Jpeg(src: Bitmap): String {
        var bmp = src
        if (bmp.width > 1080) {
            val h = (bmp.height * 1080f / bmp.width).toInt().coerceAtLeast(1)
            bmp = Bitmap.createScaledBitmap(bmp, 1080, h, true)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun parseResult(text: String): GeminiResult? {
        return try {
            val root = extractJsonObject(text) ?: return null
            val say = root.optString("say").trim()
            val done = root.optBoolean("done", false) || root.optString("action").equals("done", true)
            val arr = root.optJSONArray("actions")
            val actions = ArrayList<UiAction>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val type = o.optString("type").lowercase()
                    val label = o.optString("label")
                    when (type) {
                        "tap" -> actions.add(UiAction.Tap(o.optDouble("x", 500.0).toFloat(), o.optDouble("y", 500.0).toFloat(), label))
                        "longpress", "long_press", "long" -> actions.add(
                            UiAction.Tap(o.optDouble("x", 500.0).toFloat(), o.optDouble("y", 500.0).toFloat(), label, longPress = true)
                        )
                        "swipe" -> actions.add(
                            UiAction.Swipe(
                                o.optDouble("x1", 500.0).toFloat(), o.optDouble("y1", 800.0).toFloat(),
                                o.optDouble("x2", 500.0).toFloat(), o.optDouble("y2", 200.0).toFloat(), label
                            )
                        )
                        "text", "input", "type" -> actions.add(UiAction.Text(o.optString("text")))
                        "back" -> actions.add(UiAction.Global("back"))
                        "home" -> actions.add(UiAction.Global("home"))
                        "recents" -> actions.add(UiAction.Global("recents"))
                        "wait", "sleep" -> actions.add(UiAction.Wait(o.optLong("ms", 1000L)))
                    }
                }
            }
            GeminiResult(say.ifBlank { if (done) "다 했어요!" else "" }, actions, done)
        } catch (_: Exception) {
            null
        }
    }

    /** 코드블록(```json … ```)·앞뒤 설명이 섞여도 파싱되는 JSON 객체를 꺼낸다. */
    internal fun extractJsonObject(text: String): JSONObject? {
        val s = text.trim()
        if (s.isEmpty()) return null
        val candidates = ArrayList<String>()
        val fence = Regex("```(?:json|JSON)?\\s*(.*?)```", RegexOption.DOT_MATCHES_ALL)
        for (m in fence.findAll(s)) {
            val block = m.groupValues[1].trim()
            if (block.isNotEmpty()) candidates.add(block)
        }
        var from = 0
        while (true) {
            val start = s.indexOf('{', from)
            if (start < 0) break
            val end = findBalancedEnd(s, start)
            if (end < 0) {
                from = start + 1
            } else {
                candidates.add(s.substring(start, end + 1))
                from = end + 1
            }
        }
        candidates.add(s)
        for (c in candidates) {
            try {
                return JSONObject(c)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun findBalancedEnd(s: String, start: Int): Int {
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until s.length) {
            val ch = s[i]
            if (inStr) {
                if (esc) esc = false
                else if (ch == '\\') esc = true
                else if (ch == '"') inStr = false
                continue
            }
            when (ch) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }
}
