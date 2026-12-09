package com.jondude.lifeos.core

import android.content.Context
import android.content.SharedPreferences

/** Settings Jon types into Setup. Nothing personal ships in the app itself. */
object Prefs {
    lateinit var sp: SharedPreferences
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("lifeos", Context.MODE_PRIVATE)
    }

    private fun s(key: String, def: String = "") = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v.trim()).apply()

    /** Nexus on Tailscale, e.g. "nexus" or "100.x.y.z". The two service URLs default from it. */
    var nexusHost: String get() = s("nexusHost"); set(v) = put("nexusHost", v)
    var atlasUrlOverride: String get() = s("atlasUrl"); set(v) = put("atlasUrl", v)
    var vaultUrlOverride: String get() = s("vaultUrl"); set(v) = put("vaultUrl", v)
    var token: String get() = s("token"); set(v) = put("token", v)
    var ollamaUrl: String get() = s("ollamaUrl"); set(v) = put("ollamaUrl", v)
    var ollamaModel: String get() = s("ollamaModel", "llama3.1:8b"); set(v) = put("ollamaModel", v)
    var claudeKey: String get() = s("claudeKey"); set(v) = put("claudeKey", v)
    var claudeModel: String get() = s("claudeModel", "claude-sonnet-5-5"); set(v) = put("claudeModel", v)

    var speakReplies: Boolean
        get() = sp.getBoolean("speak", true)
        set(v) = sp.edit().putBoolean("speak", v).apply()
    var wakeWord: Boolean
        get() = sp.getBoolean("wake", false)
        set(v) = sp.edit().putBoolean("wake", v).apply()
    var briefHour: Int
        get() = sp.getInt("briefHour", 7)
        set(v) = sp.edit().putInt("briefHour", v.coerceIn(0, 23)).apply()
    var checkInHour: Int
        get() = sp.getInt("checkInHour", 19)
        set(v) = sp.edit().putInt("checkInHour", v.coerceIn(0, 23)).apply()
    var googleTasks: Boolean
        get() = sp.getBoolean("gtasks", false)
        set(v) = sp.edit().putBoolean("gtasks", v).apply()

    fun lastDay(key: String): String = s("last_$key")
    fun markDay(key: String, day: String) = put("last_$key", day)

    val atlasUrl: String
        get() = atlasUrlOverride.ifBlank { if (nexusHost.isBlank()) "" else "http://${nexusHost}:8765" }.trimEnd('/')
    val vaultUrl: String
        get() = vaultUrlOverride.ifBlank { if (nexusHost.isBlank()) "" else "http://${nexusHost}:8766" }.trimEnd('/')
}
