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

data class GeminiResult(val say: String, val actions: List<UiAction>, val done: Boolean = false)

object GeminiClient {
    private const val TAG = "WingTapGemini"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    private val MODELS = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash")

    /** Plain text request (chat / notification summary). Returns (success, textOrError). */
    fun generatePlain(apiKey: String, prompt: String): Pair<Boolean, String> {
        if (apiKey.isBlank()) return false to "API 키 없음"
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
        return callWithModels(apiKey, body)
    }

    /** Vision multi-step request: screenshot + overall goal + history -> say + actions + done. */
    fun visionCommand(
        apiKey: String,
        command: String,
        screen: Bitmap,
        history: List<String> = emptyList(),
        step: Int = 1,
        maxSteps: Int = 6,
        memoryHint: String = ""
    ): GeminiResult {
        if (apiKey.isBlank()) return GeminiResult("API 키가 없어요", emptyList())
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
        val parts = JSONArray()
        parts.put(JSONObject().put("text", prompt))
        parts.put(
            JSONObject().put(
                "inline_data",
                JSONObject().put("mime_type", "image/jpeg").put("data", bitmapToBase64Jpeg(screen))
            )
        )
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("temperature", 0.1).put("responseMimeType", "application/json")
            )
            .toString()
        val (ok, text) = callWithModels(apiKey, body)
        if (!ok) return GeminiResult("⚠️ Gemini 오류: ${text.take(160)}", emptyList())
        return parseResult(text)
            ?: GeminiResult("⚠️ 응답을 해석하지 못했어요: ${text.take(120)}", emptyList())
    }

    private fun callWithModels(apiKey: String, body: String): Pair<Boolean, String> {
        var lastError = "알 수 없는 오류"
        for (model in MODELS) {
            val url = BASE + model + ":generateContent"
            try {
                val (code, resp) = post(url, apiKey, body)
                if (code in 200..299) {
                    val text = extractText(resp)
                    if (text.isNotBlank()) return true to text
                    lastError = "빈 응답"
                    continue
                }
                lastError = "HTTP $code " + errorMessage(resp)
                Log.w(TAG, "$model -> $lastError")
                if (code == 404) continue
                if (code == 400 && lastError.contains("API key", true)) return false to lastError
                return false to lastError
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                Log.w(TAG, "$model failed", e)
            }
        }
        return false to lastError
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
            var t = text.trim()
            val start = t.indexOf('{')
            val end = t.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            t = t.substring(start, end + 1)
            val root = JSONObject(t)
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
}
