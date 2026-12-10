package com.jondude.lifeos.act

import com.jondude.lifeos.brain.Http
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Prefs
import org.json.JSONObject

/**
 * Home Assistant on the tailnet: plain-language commands through its conversation agent.
 * Normally it goes through Nexus, which holds the Home Assistant sign-in (Jon signs in once, from Systems),
 * so the phone has no token. A long-lived token typed under Advanced still works and goes direct.
 */
object Home {
    private val direct get() = Prefs.haUrl.isNotBlank() && Prefs.haToken.isNotBlank()
    val configured get() = direct || (Prefs.haBridge && Prefs.vaultUrl.isNotBlank())
    /** Where Home Assistant's /api lives for us: straight at it with a token, or through Nexus. */
    private val base get() = if (direct) Prefs.haUrl else "${Prefs.vaultUrl}/lifeos/ha"
    private fun auth() = if (direct) mapOf("Authorization" to "Bearer ${Prefs.haToken}") else Nexus.headers()

    /** Asks Nexus whether Home Assistant is signed in there, and remembers the answer. */
    suspend fun refresh(): Boolean {
        if (Prefs.vaultUrl.isBlank()) return false
        return try {
            val r = Http.getJson("${Prefs.vaultUrl}/lifeos/ha/status", Nexus.headers(), 5_000)
            r.optBoolean("connected").also { Prefs.haBridge = it }
        } catch (_: Exception) { Prefs.haBridge }
    }

    /** The page that starts the one-time Home Assistant sign-in, opened in the phone's browser. */
    fun connectUrl(): String = "${Prefs.vaultUrl}/lifeos/ha/connect?ha=${Http.enc(Prefs.haUrl)}"

    suspend fun disconnect() {
        try { Http.postJson("${Prefs.vaultUrl}/lifeos/ha/disconnect", JSONObject(), Nexus.headers(), 10_000) } catch (_: Exception) {}
        Prefs.haBridge = false
    }

    suspend fun command(text: String): String {
        if (!configured) return "Home Assistant isn't connected yet: open Systems and tap Connect to sign in once."
        return try {
            val r = Http.postJson("$base/api/conversation/process",
                JSONObject().put("text", text).put("language", "en"), auth(), 15_000)
            val speech = r.optJSONObject("response")?.optJSONObject("speech")?.optJSONObject("plain")?.optString("speech").orEmpty()
            val type = r.optJSONObject("response")?.optString("response_type").orEmpty()
            if (type == "error") "Home Assistant couldn't do that: $speech" else speech.ifBlank { "Done." }
        } catch (e: Exception) { "Couldn't reach Home Assistant (${e.message?.take(50)})." }
    }

    /** A short read of the house, written by a Home Assistant template. */
    suspend fun summary(): String {
        if (!configured) return "Home Assistant isn't connected yet."
        val tpl = """
{%- set on = states.light | selectattr('state','eq','on') | map(attribute='name') | list -%}
{%- set open = states.binary_sensor | selectattr('attributes.device_class','in',['door','window','garage_door']) | selectattr('state','eq','on') | map(attribute='name') | list -%}
{%- set unlocked = states.lock | selectattr('state','eq','unlocked') | map(attribute='name') | list -%}
{%- set home = states.person | selectattr('state','eq','home') | map(attribute='name') | list -%}
Home: {{ home | join(', ') if home else 'nobody' }}. Lights on: {{ on | join(', ') if on else 'none' }}. Open: {{ open | join(', ') if open else 'nothing' }}. Unlocked: {{ unlocked | join(', ') if unlocked else 'nothing' }}.
{%- for c in states.climate %} {{ c.name }} {{ c.attributes.current_temperature }} set to {{ c.attributes.temperature }}.{% endfor %}
""".trim()
        return try {
            Http.request("POST", "$base/api/template", JSONObject().put("template", tpl), auth(), 10_000).trim().take(700)
        } catch (e: Exception) { "Couldn't reach Home Assistant (${e.message?.take(50)})." }
    }

    suspend fun reachable(): Boolean = try {
        Http.request("GET", "$base/api/", null, auth(), 5_000); true
    } catch (e: Exception) { false }
}
