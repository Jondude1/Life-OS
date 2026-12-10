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
    /**
     * Normally empty: Nexus lets in Jon's own devices on his tailnet with no token. A hub token typed under
     * Advanced in Systems is still sent, for a Nexus set up to want one.
     */
    private fun auth(): Map<String, String> =
        if (Prefs.token.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${Prefs.token}")
    fun headers() = auth()

    /** Where Nexus might answer on the tailnet: its address, then its MagicDNS names. */
    val CANDIDATES = listOf(Prefs.DEFAULT_NEXUS, "nexus", "obelisk")

    /**
     * Finds Nexus with nothing typed: tries each likely tailnet address and keeps the first that answers.
     * Leaves an address Jon typed himself alone. Returns whether one answered.
     */
    suspend fun discover(): Boolean {
        if (Prefs.nexusHostTyped || Prefs.atlasUrlOverride.isNotBlank()) return false
        for (h in CANDIDATES) {
            val ok = try { Http.getJson("http://$h:8765/atlas/status", auth(), 3_000); true } catch (_: Exception) { false }
            if (ok) { if (h != Prefs.DEFAULT_NEXUS) Prefs.nexusHost = h; return true }
        }
        return false
    }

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
                val r = Http.getJson("${Prefs.vaultUrl}/lifeos/search?q=${Http.enc(q)}&limit=$limit", auth(), 4_000)
                r.optJSONArray("results")?.let { a -> for (i in 0 until a.length()) out += a.optString(i) }
            } else if (atlasConfigured) {
                val r = Http.getJson("${Prefs.atlasUrl}/atlas/search?q=${Http.enc(q)}&limit=$limit", auth(), 4_000)
                r.optJSONArray("results")?.let { a -> for (i in 0 until a.length()) out += a.optString(i) }
            }
        } catch (_: Exception) {}
        return out
    }

    // --- The hub's other services (the ATLAS server). These want a hub token only if ATLAS was set up with one. ---

    /** Answers from what Jon's apps and systems have reported to the hub. */
    suspend fun askHub(question: String): String =
        Http.postJson("${Prefs.atlasUrl}/atlas/ask", JSONObject().put("question", question), auth(), 60_000).optString("answer")

    /** Answers strictly from the Obsidian vault. */
    suspend fun askVault(question: String): String {
        val r = Http.postJson("${Prefs.atlasUrl}/atlas/ask-vault", JSONObject().put("question", question), auth(), 60_000)
        return r.optString("answer").ifBlank { r.toString().take(600) }
    }

    suspend fun catchMeUp(): String =
        Http.getJson("${Prefs.atlasUrl}/atlas/catch-me-up?peek=true", auth(), 60_000).optString("summary")

    suspend fun openLoops(): List<String> {
        val a = Http.getJson("${Prefs.atlasUrl}/atlas/open-loops", auth(), 10_000).optJSONArray("open_loops") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).optString("text") }.filter { it.isNotBlank() }
    }

    /** Hands a job to Hermes on Nexus and waits for its answer (it may take minutes). */
    suspend fun delegate(task: String): String =
        Http.postJson("${Prefs.atlasUrl}/atlas/delegate", JSONObject().put("task", task), auth(), 10 * 60_000).optString("answer")

    /** True when the hub answers at all. */
    suspend fun ping(): Boolean = try { Http.getJson("${Prefs.atlasUrl}/atlas/status", auth(), 5_000); true } catch (e: Exception) { false }

    suspend fun putFile(path: String, content: String) {
        Http.request("PUT", "${Prefs.vaultUrl}/lifeos/file",
            JSONObject().put("path", path).put("content", content), auth(), 10_000)
    }

    suspend fun getFile(path: String): String =
        Http.getJson("${Prefs.vaultUrl}/lifeos/file?path=" + java.net.URLEncoder.encode(path, "UTF-8"), auth(), 30_000).optString("content")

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
            val m = e.message.orEmpty()
            lines += "Vault: can't reach ${Prefs.vaultUrl} (${m.take(60)})" +
                if (m.contains("401") || m.contains("403")) ". The vault service on Nexus may need updating so it knows this phone is yours" else ""
        }
        return lines
    }
}
