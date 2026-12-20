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

    const val NOTIFS_KEY = KEY_NOTIFS
    const val REMINDERS_KEY = KEY_REMINDERS
    const val NOTES_KEY = KEY_NOTES
    const val MEMORY_KEY = KEY_MEMORY
}
