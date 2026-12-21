package com.dot1217.wingtap

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val NAME = "wingtap_prefs"
    private const val KEY_GEMINI = "gemini_api_key"
    private const val KEY_MODE = "mode_gemini"
    private const val KEY_NOTIFS = "notifications_json"
    private const val KEY_REMINDERS = "reminders_json"
    private const val KEY_NOTES = "notes_json"
    private const val KEY_MEMORY = "command_memory_json"
    private const val KEY_TAB = "main_tab"
    // v2.0
    private const val KEY_ENGINE = "engine_override"
    private const val KEY_MODEL = "gemini_model"
    private const val KEY_CHARACTER = "character_id"
    private const val KEY_MASCOT_VISIBLE = "mascot_visible"
    private const val KEY_MASCOT_X = "mascot_x"
    private const val KEY_MASCOT_Y = "mascot_y"

    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun getApiKey(ctx: Context): String = sp(ctx).getString(KEY_GEMINI, "")?.trim().orEmpty()
    fun setApiKey(ctx: Context, key: String) {
        sp(ctx).edit().putString(KEY_GEMINI, key.trim()).apply()
    }

    fun isGeminiMode(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_MODE, false)
    fun setGeminiMode(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(KEY_MODE, on).apply()
    }

    fun getString(ctx: Context, key: String, def: String = ""): String =
        sp(ctx).getString(key, def) ?: def

    fun putString(ctx: Context, key: String, value: String) {
        sp(ctx).edit().putString(key, value).apply()
    }

    fun getTab(ctx: Context): Int = sp(ctx).getInt(KEY_TAB, 0)
    fun setTab(ctx: Context, tab: Int) {
        sp(ctx).edit().putInt(KEY_TAB, tab).apply()
    }

    // ------------------------------------------------------------------
    // v2.0 — 연결 방식(자동/수동) · Gemini 모델 · 캐릭터 · 마스코트
    // ------------------------------------------------------------------

    /** "auto" | "Gemini" | "Groq" | "OpenRouter" | "OpenAI" */
    fun getEngineOverride(ctx: Context): String = sp(ctx).getString(KEY_ENGINE, "auto")?.trim().orEmpty().ifBlank { "auto" }
    fun setEngineOverride(ctx: Context, value: String) {
        val v = GeminiClient.normalizeOverride(value)
        sp(ctx).edit().putString(KEY_ENGINE, v).apply()
    }

    /** 저장된 Gemini 모델. 종료된 구모델(예: gemini-2.5-flash)이면 gemini-3.8-flash로 자동 마이그레이션해 저장한다. */
    fun getGeminiModel(ctx: Context): String {
        val raw = sp(ctx).getString(KEY_MODEL, GeminiClient.DEFAULT_MODEL).orEmpty()
        val migrated = GeminiClient.migrateModel(raw)
        if (migrated != raw) {
            sp(ctx).edit().putString(KEY_MODEL, migrated).apply()
        }
        return migrated
    }

    fun setGeminiModel(ctx: Context, model: String) {
        val m = GeminiClient.migrateModel(model)
        sp(ctx).edit().putString(KEY_MODEL, m).apply()
    }

    fun getCharacterId(ctx: Context): String =
        sp(ctx).getString(KEY_CHARACTER, Characters.DEFAULT_ID)?.trim().orEmpty().ifBlank { Characters.DEFAULT_ID }

    fun setCharacterId(ctx: Context, id: String) {
        sp(ctx).edit().putString(KEY_CHARACTER, id.trim()).apply()
    }

    fun isMascotVisible(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_MASCOT_VISIBLE, true)
    fun setMascotVisible(ctx: Context, visible: Boolean) {
        sp(ctx).edit().putBoolean(KEY_MASCOT_VISIBLE, visible).apply()
    }

    /** 저장된 플로팅 마스코트 위치. 없으면 null. */
    fun getMascotPos(ctx: Context): Pair<Int, Int>? {
        val x = sp(ctx).getInt(KEY_MASCOT_X, Int.MIN_VALUE)
        val y = sp(ctx).getInt(KEY_MASCOT_Y, Int.MIN_VALUE)
        if (x == Int.MIN_VALUE || y == Int.MIN_VALUE) return null
        return x to y
    }

    fun setMascotPos(ctx: Context, x: Int, y: Int) {
        sp(ctx).edit().putInt(KEY_MASCOT_X, x).putInt(KEY_MASCOT_Y, y).apply()
    }

    const val NOTIFS_KEY = KEY_NOTIFS
    const val REMINDERS_KEY = KEY_REMINDERS
    const val NOTES_KEY = KEY_NOTES
    const val MEMORY_KEY = KEY_MEMORY
}
