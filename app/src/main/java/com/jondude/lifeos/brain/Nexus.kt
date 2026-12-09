package com.jondude.lifeos.brain

import com.jondude.lifeos.core.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Jon's AI node (formerly Obelisk). Two services run there:
 *  - the ATLAS server (port 8765): Hermes answers on Jon's own credits, the vault daily log, vault search;
 *  - the Life OS vault service (port 8766, nexus/lifeos_server.py in this repo): reads and writes
 *    the "Life OS" folder of the Obsidian vault.
 */
object Nexus {
    private fun auth(): Map<String, String> =
        if (Prefs.token.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${Prefs.token}")

    val atlasConfigured get() = Prefs.atlasUrl.isNotBlank()
    val vaultConfigured get() = Prefs.vaultUrl.isNotBlank()

    /** OpenAI-shaped messages in, the reply text out. Answered by Hermes on Nexus. */
    suspend fun ask(messages: JSONArray): String {
        val r = Http.postJson("${Prefs.atlasUrl}/atlas/ask-claude", JSONObject().put("messages", messages), auth(), 95_000)
        return r.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty().trim()
    }

    /** Appends one line to today's daily note in the vault (Atlas/Daily/<date>.md). */
    suspend fun log(speaker: String, text: String) {
        if (!atlasConfigured) return
        try {
            Http.postJson("${Prefs.atlasUrl}/atlas/log",
                JSONObject().put("speaker", speaker).put("text", text).put("device", "lifeos"), auth(), 8_000)
        } catch (_: Exception) {}
    }

    /** Lines from anywhere in the vault that match the words in [q]. */
    suspend fun search(q: String, limit: Int = 6): List<String> {
        val out = mutableListOf<String>()
        try {
            if (vaultConfigured) {
                val r = Http.getJson("${Prefs.vaultUrl}/lifeos/search?q=${Http.enc(q)}&limit=$limit", auth(), 8_000)
                r.optJSONArray("results")?.let { a -> for (i in 0 until a.length()) out += a.optString(i) }
            } else if (atlasConfigured) {
                val r = Http.getJson("${Prefs.atlasUrl}/atlas/search?q=${Http.enc(q)}&limit=$limit", auth(), 8_000)
                r.optJSONArray("results")?.let { a -> for (i in 0 until a.length()) out += a.optString(i) }
            }
        } catch (_: Exception) {}
        return out
    }

    suspend fun putFile(path: String, content: String) {
        Http.request("PUT", "${Prefs.vaultUrl}/lifeos/file",
            JSONObject().put("path", path).put("content", content), auth(), 10_000)
    }

    suspend fun appendFile(path: String, text: String) {
        Http.postJson("${Prefs.vaultUrl}/lifeos/append",
            JSONObject().put("path", path).put("text", text), auth(), 10_000)
    }

    /** One line per service, for the Setup screen. */
    suspend fun status(): List<String> {
        val lines = mutableListOf<String>()
        if (!atlasConfigured) lines += "Brain: no Nexus address yet" else try {
            val r = Http.getJson("${Prefs.atlasUrl}/atlas/status", auth(), 6_000)
            lines += "Brain: Nexus answering" + if (r.optBoolean("vault_exists")) ", vault found" else ""
        } catch (e: Exception) {
            lines += "Brain: can't reach ${Prefs.atlasUrl} (${e.message?.take(60)})"
        }
        if (!vaultConfigured) lines += "Vault: no Nexus address yet" else try {
            val r = Http.getJson("${Prefs.vaultUrl}/lifeos/status", auth(), 6_000)
            lines += if (r.optBoolean("vault_exists")) "Vault: connected to ${r.optString("vault")}" else "Vault service is up but can't find the vault folder"
        } catch (e: Exception) {
            lines += "Vault: can't reach ${Prefs.vaultUrl} (${e.message?.take(60)})"
        }
        return lines
    }
}
