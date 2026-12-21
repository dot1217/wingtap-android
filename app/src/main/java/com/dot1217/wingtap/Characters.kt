package com.dot1217.wingtap

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList

/**
 * v2.0 마스코트 캐릭터 + 성향(persona).
 * PC 버전과 같은 `assets/characters/characters.json`(+ PNG 6종)을 그대로 읽는다.
 * JSON 항목을 늘리면 코드를 고치지 않아도 캐릭터가 새로 추가된다.
 */
data class CharacterFace(
    val eyeL: FloatArray = floatArrayOf(0.43f, 0.58f),
    val eyeR: FloatArray = floatArrayOf(0.57f, 0.58f),
    val mouth: FloatArray = floatArrayOf(0.5f, 0.665f),
    val eyeRad: Float = 0.038f
)

data class CharacterPersona(
    val tone: String,
    val style: String,
    val lines: Map<String, List<String>>,
    val bubbles: Map<String, String>
) {
    fun line(kind: String, rng: Random = Random()): String {
        val pool = lines[kind].orEmpty().ifEmpty {
            Characters.FALLBACK.persona.lines[kind].orEmpty().ifEmpty { listOf("해 볼게!") }
        }
        return pool[rng.nextInt(pool.size)]
    }

    fun bubble(action: String): String {
        val key = action.trim().lowercase()
        return bubbles[key] ?: bubbles["default"] ?: line("ack")
    }
}

data class WingCharacter(
    val id: String,
    val name: String,
    val glyph: String,
    val color: String,
    val deep: String,
    val light: String,
    val image: String,
    val face: CharacterFace,
    val persona: CharacterPersona
) {
    val colorInt: Int get() = Characters.parseColor(color, 0xFFFF8FB8.toInt())
    val deepInt: Int get() = Characters.parseColor(deep, 0xFFD95C8C.toInt())
    val lightInt: Int get() = Characters.parseColor(light, 0xFFFFD0E2.toInt())
}

object Characters {
    const val DEFAULT_ID = "cheese"
    private const val DIR = "characters"
    private const val JSON_NAME = "characters.json"
    val MOODS = listOf("greeting", "listening", "ack", "thinking", "working", "done", "error")

    private val rng = Random()
    private var cache: List<WingCharacter>? = null

    val FALLBACK: WingCharacter = WingCharacter(
        id = "cheese", name = "치즈", glyph = "ㅊ",
        color = "#FF8FB8", deep = "#D95C8C", light = "#FFD0E2", image = "cheese.png",
        face = CharacterFace(),
        persona = CharacterPersona(
            tone = "밝고 당차고 능동적 · 반말 · 가끔 농담", style = "반말",
            lines = mapOf(
                "greeting" to listOf("뭐 도와줄까? 바로 해 줄게!"),
                "listening" to listOf("응, 듣고 있어! 말해 봐!"),
                "ack" to listOf("오케이, 바로 간다!"),
                "thinking" to listOf("음… 잠깐만 생각해 볼게"),
                "working" to listOf("지금 하는 중이야, 조금만 기다려!"),
                "done" to listOf("짠! 다 했어 ㅋㅋ"),
                "error" to listOf("이건 좀 막혔어… 다시 해 볼까?")
            ),
            bubbles = mapOf(
                "default" to "바로 해 줄게!",
                "click" to "여기 눌러 볼게!",
                "type" to "여기에 써 볼게!",
                "scroll" to "화면 굴려 볼게!",
                "wait" to "잠깐만 기다려!"
            )
        )
    )

    fun parseColor(text: String, fallback: Int): Int = try {
        Color.parseColor(text.trim())
    } catch (_: Exception) {
        fallback
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        val br = Color.red(b); val bg = Color.green(b); val bb = Color.blue(b)
        return Color.rgb(
            (ar + (br - ar) * k).toInt().coerceIn(0, 255),
            (ag + (bg - ag) * k).toInt().coerceIn(0, 255),
            (ab + (bb - ab) * k).toInt().coerceIn(0, 255)
        )
    }

    /** 글자색 위에 얹을 때 또렷하게 보이는 밝은 포인트 색 (PC의 soft_accent와 같은 역할). */
    fun softAccent(color: Int): Int {
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
        val lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return if (lum >= 0.45) color else mix(color, 0xFFFFFFFF.toInt(), 0.45f)
    }

    @Synchronized
    fun all(ctx: Context): List<WingCharacter> {
        cache?.let { return it }
        val loaded = ArrayList<WingCharacter>()
        try {
            val text = ctx.applicationContext.assets.open("$DIR/$JSON_NAME").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val meta = JSONObject(text)
            val arr = meta.optJSONArray("characters") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                norm(o)?.let { loaded.add(it) }
            }
        } catch (_: Exception) {
            loaded.clear()
        }
        val list = if (loaded.isEmpty()) listOf(FALLBACK) else loaded
        cache = list
        return list
    }

    fun byId(ctx: Context, id: String?): WingCharacter {
        val list = all(ctx)
        val want = id?.trim().orEmpty()
        return list.firstOrNull { it.id == want } ?: list.firstOrNull { it.id == DEFAULT_ID } ?: list.first()
    }

    fun current(ctx: Context): WingCharacter = byId(ctx, Prefs.getCharacterId(ctx))

    fun line(ctx: Context, kind: String): String = current(ctx).persona.line(kind, rng)
    fun bubble(ctx: Context, action: String): String = current(ctx).persona.bubble(action)

    private fun norm(o: JSONObject): WingCharacter? {
        val id = o.optString("id").trim()
        if (id.isEmpty()) return null
        val personaObj = o.optJSONObject("persona") ?: JSONObject()
        val linesObj = personaObj.optJSONObject("lines")
        val lines = HashMap<String, List<String>>()
        for (k in MOODS) {
            val arr = personaObj.optJSONArray(k) ?: linesObj?.optJSONArray(k)
            val vals = ArrayList<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) vals.add(s)
                }
            } else {
                val single = (personaObj.opt(k) ?: linesObj?.opt(k))?.toString()?.trim().orEmpty()
                if (single.isNotEmpty() && single != "null") vals.add(single)
            }
            lines[k] = if (vals.isEmpty()) FALLBACK.persona.lines[k].orEmpty() else vals
        }
        val bubbles = HashMap<String, String>()
        val bObj = personaObj.optJSONObject("bubbles")
        if (bObj != null) {
            for (k in bObj.keys()) {
                val v = bObj.optString(k).trim()
                if (v.isNotEmpty()) bubbles[k] = v
            }
        }
        if (!bubbles.containsKey("default")) bubbles["default"] = lines["ack"]?.firstOrNull() ?: "해 볼게!"

        val fbFace = FALLBACK.face
        val faceObj = o.optJSONObject("face")
        fun pair(key: String, def: FloatArray): FloatArray {
            val a = faceObj?.optJSONArray(key) ?: return def
            if (a.length() < 2) return def
            return try {
                floatArrayOf(a.getDouble(0).toFloat(), a.getDouble(1).toFloat())
            } catch (_: Exception) {
                def
            }
        }
        val face = CharacterFace(
            eyeL = pair("eye_l", fbFace.eyeL),
            eyeR = pair("eye_r", fbFace.eyeR),
            mouth = pair("mouth", fbFace.mouth),
            eyeRad = (faceObj?.optDouble("eye_rad", fbFace.eyeRad.toDouble())?.toFloat() ?: fbFace.eyeRad).coerceIn(0.012f, 0.08f)
        )
        return WingCharacter(
            id = id,
            name = o.optString("name").trim().ifBlank { id },
            glyph = o.optString("glyph").trim().ifBlank { "ㅇ" },
            color = o.optString("color").trim().ifBlank { "#FF8FB8" },
            deep = o.optString("deep").trim().ifBlank { o.optString("color").trim().ifBlank { "#C0567F" } },
            light = o.optString("light").trim().ifBlank { "#FFE0EC" },
            image = o.optString("image").trim().ifBlank { "$id.png" },
            face = face,
            persona = CharacterPersona(
                tone = personaObj.optString("tone").trim(),
                style = personaObj.optString("style").trim().ifBlank { "반말" },
                lines = lines,
                bubbles = bubbles
            )
        )
    }
}

/**
 * 상태 버스 — 명령 실행 상태(대기·듣는중·일하는중·완료·오류)를 메인 화면과 플로팅 오버레이의
 * 오브·마스코트가 함께 받는다.
 */
object MascotBus {
    enum class State { IDLE, LISTENING, WORKING, DONE, ERROR }

    data class Event(val state: State, val mood: String, val text: String? = null)

    private val listeners = CopyOnWriteArrayList<(Event) -> Unit>()

    fun addListener(l: (Event) -> Unit) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: (Event) -> Unit) {
        listeners.remove(l)
    }

    fun moodOf(state: State): String = when (state) {
        State.IDLE -> "greeting"
        State.LISTENING -> "listening"
        State.WORKING -> "working"
        State.DONE -> "done"
        State.ERROR -> "error"
    }

    fun emit(state: State, mood: String = moodOf(state), text: String? = null) {
        val e = Event(state, mood, text)
        for (l in listeners) {
            try {
                l(e)
            } catch (_: Exception) {
            }
        }
    }

    /** CommandProcessor / OverlayService 의 상태 문구를 오브 상태로 바꾼다. */
    fun stateForStatus(msg: String): State {
        val s = msg.trim()
        return when {
            s.startsWith("🎤") && (s.contains("듣는") || s.contains("알아듣는")) -> State.LISTENING
            s.startsWith("⚠") || s.startsWith("❌") || s.contains("실패") || s.contains("막혔") || s.contains("오류") -> State.ERROR
            s.startsWith("✅") || s.startsWith("⏹") || s.contains("완료") -> State.DONE
            s.startsWith("📸") || s.startsWith("🤖") || s.startsWith("▶") ||
                s.startsWith("🔔") || s.contains("생각 중") || s.contains("하는 중") ||
                s.contains("정리하는 중") || s.startsWith("⚡ (") -> State.WORKING
            else -> State.IDLE
        }
    }

    fun stateColor(state: State): Int = when (state) {
        State.IDLE -> 0xFF7DD3FC.toInt()     // 하늘
        State.LISTENING -> 0xFF6EE7B7.toInt() // 초록
        State.WORKING -> 0xFFFCD34D.toInt()   // 노랑
        State.DONE -> 0xFF6EE7B7.toInt()      // 초록
        State.ERROR -> 0xFFFDA4AF.toInt()     // 장밋빛
    }
}
