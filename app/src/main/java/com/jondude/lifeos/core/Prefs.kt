package com.jondude.lifeos.core

import android.content.Context
import android.content.SharedPreferences

/** Settings Jon types into Setup. Nothing personal ships in the app itself. */
object Prefs {
    /** Jon's tailnet addresses, the same ones built into ATLAS. Tailnet-only, so useless to anyone else. */
    const val DEFAULT_NEXUS = "100.65.202.81"
    const val DEFAULT_HA = "http://100.65.202.81:8123"

    lateinit var sp: SharedPreferences
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("lifeos", Context.MODE_PRIVATE)
    }

    private fun s(key: String, def: String = "") = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v.trim()).apply()

    /** Nexus on Tailscale. Defaults to the same tailnet address ATLAS already uses, so nothing has to be typed. */
    var nexusHost: String get() = s("nexusHost").ifBlank { DEFAULT_NEXUS }; set(v) = put("nexusHost", v)
    /** Home Assistant on the tailnet. A long-lived token is optional: normally Nexus holds the sign-in. */
    var haUrlRaw: String get() = s("haUrl").ifBlank { DEFAULT_HA }; set(v) = put("haUrl", v)
    var haToken: String get() = s("haToken"); set(v) = put("haToken", v)
    /** Whether Nexus holds a Home Assistant sign-in, so the house works with no token on the phone. */
    var haBridge: Boolean
        get() = sp.getBoolean("haBridge", false)
        set(v) = sp.edit().putBoolean("haBridge", v).apply()
    /** True once Jon typed a Nexus address himself; until then the app looks for Nexus on its own. */
    val nexusHostTyped: Boolean get() = s("nexusHost").isNotBlank()
    val haUrl: String get() = haUrlRaw.trimEnd('/')
    var atlasUrlOverride: String get() = s("atlasUrl"); set(v) = put("atlasUrl", v)
    var vaultUrlOverride: String get() = s("vaultUrl"); set(v) = put("vaultUrl", v)
    var token: String get() = s("token"); set(v) = put("token", v)
    /** Research jobs whose face Jon deleted, so a report from another device doesn't come back after he let it go. */
    var researchGone: String get() = s("researchGone"); set(v) = put("researchGone", v)
    var ollamaUrl: String get() = s("ollamaUrl").ifBlank { "http://100.65.202.81:11434" }; set(v) = put("ollamaUrl", v)
    var ollamaModel: String get() = s("ollamaModel", "qwen3:8b-ha"); set(v) = put("ollamaModel", v)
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
