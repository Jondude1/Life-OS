package com.jondude.lifeos.act

import com.jondude.lifeos.brain.Http
import com.jondude.lifeos.core.Prefs
import org.json.JSONObject

/** Home Assistant on the tailnet: plain-language commands through its conversation agent. */
object Home {
    val configured get() = Prefs.haUrl.isNotBlank() && Prefs.haToken.isNotBlank()
    private fun auth() = mapOf("Authorization" to "Bearer ${Prefs.haToken}")

    suspend fun command(text: String): String {
        if (!configured) return "Home Assistant isn't connected yet (add its token in the Systems tab)."
        return try {
            val r = Http.postJson("${Prefs.haUrl}/api/conversation/process",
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
            Http.request("POST", "${Prefs.haUrl}/api/template", JSONObject().put("template", tpl), auth(), 10_000).trim().take(700)
        } catch (e: Exception) { "Couldn't reach Home Assistant (${e.message?.take(50)})." }
    }

    suspend fun reachable(): Boolean = try {
        Http.request("GET", "${Prefs.haUrl}/api/", null, auth(), 5_000); true
    } catch (e: Exception) { false }
}
