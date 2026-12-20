package com.dot1217.wingtap

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 로컬 명령 기억 (Prefs 저장).
 * 실행에 성공한 명령을 ~기기에 저장해 두고, 비슷한 명령·"다시 해줘"·AI 프롬프트 힌트에 재사용한다.
 * (네트워크 없이 0원으로 동작, 기기를 벗어나지 않는다)
 */
object CommandMemory {
    data class Entry(val command: String, val count: Int, val lastAt: Long)

    private const val MAX_ENTRIES = 40

    private fun norm(command: String): String =
        command.trim().lowercase().replace(Regex("\\s+"), " ").trimEnd('.', '!', '?', '~')

    private fun load(ctx: Context): MutableList<Entry> {
        val out = ArrayList<Entry>()
        try {
            val arr = JSONArray(Prefs.getString(ctx.applicationContext, Prefs.MEMORY_KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val c = o.optString("command").trim()
                if (c.isEmpty()) continue
                out.add(Entry(c, o.optInt("count", 1).coerceAtLeast(1), o.optLong("at", 0L)))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun save(ctx: Context, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().put("command", e.command).put("count", e.count).put("at", e.lastAt))
        }
        Prefs.putString(ctx.applicationContext, Prefs.MEMORY_KEY, arr.toString())
    }

    /** 실행에 성공한 명령을 기억한다. 같은 명령은 count를 올리고 최근 시각을 갱신한다. */
    fun remember(ctx: Context, command: String) {
        val c = command.trim()
        if (c.isEmpty() || c.length > 200) return
        val key = norm(c)
        val list = load(ctx)
        val idx = list.indexOfFirst { norm(it.command) == key }
        if (idx >= 0) {
            val e = list[idx]
            list[idx] = Entry(e.command, e.count + 1, System.currentTimeMillis())
        } else {
            list.add(Entry(c, 1, System.currentTimeMillis()))
        }
        // 오래된 것부터 정리해 최대 MAX_ENTRIES 개 유지
        val trimmed = list.sortedByDescending { it.lastAt }.take(MAX_ENTRIES)
        save(ctx, trimmed)
    }

    /** 자주 쓴 순(같으면 최근 순)으로 정렬된 기억 목록. */
    fun list(ctx: Context): List<Entry> =
        load(ctx).sortedWith(compareByDescending<Entry> { it.count }.thenByDescending { it.lastAt })

    /** 최근에 성공한 명령 n개. */
    fun recent(ctx: Context, n: Int = 5): List<Entry> =
        load(ctx).sortedByDescending { it.lastAt }.take(n)

    /** 가장 최근에 성공한 명령 하나. */
    fun last(ctx: Context): Entry? = load(ctx).maxByOrNull { it.lastAt }

    /** 기억 목록에서 명령 하나 삭제. 삭제됐으면 true. */
    fun remove(ctx: Context, command: String): Boolean {
        val key = norm(command)
        val list = load(ctx)
        val before = list.size
        list.removeAll { norm(it.command) == key }
        if (list.size == before) return false
        save(ctx, list)
        return true
    }

    fun clear(ctx: Context) {
        Prefs.putString(ctx.applicationContext, Prefs.MEMORY_KEY, "[]")
    }

    /** Gemini 프롬프트에 넣을 최근 성공 명령 힌트 문장. */
    fun promptHint(ctx: Context): String {
        val r = recent(ctx, 5)
        if (r.isEmpty()) return ""
        return "참고 — 최근에 성공했던 명령: " + r.joinToString(", ") { "\"${it.command.replace("\n", " ").take(60)}\"" }
    }

    /** 비슷한 명령 찾기: 정규화 후 완전히 같거나 한쪽이 다른 쪽을 포함하면 그 항목을 돌려준다. */
    fun findSimilar(ctx: Context, raw: String): Entry? {
        val key = norm(raw)
        if (key.isEmpty()) return null
        return list(ctx).firstOrNull { e ->
            val k = norm(e.command)
            k == key || (key.length >= 4 && k.contains(key)) || (k.length >= 4 && key.contains(k))
        } ?: list(ctx).firstOrNull { e ->
            // 단어 겹침이 절반 이상이면 비슷한 명령으로 본다.
            val words = key.split(" ").filter { it.length >= 2 }
            if (words.isEmpty()) return@firstOrNull false
            val target = norm(e.command)
            words.count { target.contains(it) } * 2 >= words.size
        }
    }

    /** "메모장 열어줘" 같은 짧은 명령에 대해 저장된 별칭/명령이 있으면 보여 준다. */
    fun suggestions(ctx: Context, limit: Int = 3): List<Entry> = list(ctx).take(limit)
}
