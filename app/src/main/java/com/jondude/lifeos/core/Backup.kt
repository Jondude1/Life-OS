package com.jondude.lifeos.core


import org.json.JSONObject
import java.io.File

/**
 * A copy of everything the app keeps on the phone (conversation, notes, ideas, career log, goals, habits, journal, reviews,
 * people and what Atlas made), as one JSON file. Settings and tokens are left out on purpose.
 * The vault gets a copy each day, so a new phone or a reinstall can pick up where you left off.
 */
object Backup {
    const val VAULT_PATH = "Life OS/.backup/phone-backup.md"
    fun weeklyPath(week: String) = "Life OS/.backup/phone-backup-$week.md"
    private val DIRS = listOf("store", "made")
    private val TEXT = setOf("json", "md", "txt", "html", "csv", "obj")
    private const val MAX_FILE = 8L * 1024 * 1024

    fun snapshot(filesDir: File, appVersion: Int = 0, now: Long = System.currentTimeMillis()): JSONObject {
        val files = JSONObject()
        DIRS.forEach { d ->
            val root = File(filesDir, d)
            root.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") && it.length() <= MAX_FILE }.forEach { f ->
                val rel = f.relativeTo(filesDir).path.replace('\\', '/')
                files.put(rel, if (f.extension.lowercase() in TEXT) JSONObject().put("text", f.readText())
                    else JSONObject().put("b64", java.util.Base64.getEncoder().encodeToString(f.readBytes())))
            }
        }
        return JSONObject().put("kind", "lifeos-backup").put("version", 1).put("created", now).put("app", appVersion).put("files", files)
    }

    /** How many records a backup holds, per collection, for showing before a restore. */
    fun counts(b: JSONObject): Map<String, Int> {
        val files = b.optJSONObject("files") ?: return emptyMap()
        val out = linkedMapOf<String, Int>()
        files.keys().forEach { k ->
            if (k.startsWith("store/") && k.endsWith(".json")) {
                val n = try { org.json.JSONArray(files.getJSONObject(k).optString("text")).length() } catch (_: Exception) { 0 }
                out[k.removePrefix("store/").removeSuffix(".json")] = n
            }
        }
        return out
    }

    fun total(b: JSONObject) = counts(b).filterKeys { it != "actions" }.values.sum()

    fun summary(b: JSONObject): String {
        val c = counts(b)
        fun n(k: String) = c[k] ?: 0
        return listOf("${n("chat")} messages", "${n("notes")} notes", "${n("ideas")} ideas", "${n("goals")} goals",
            "${n("habits")} habits", "${n("journal")} journal days", "${n("people")} people", "${n("made")} made")
            .plus(listOfNotNull(n("records").takeIf { it > 0 }?.let { "$it records" }))
            .joinToString(", ")
    }

    /** Writes a backup's files over what's on the phone. Call Store.init afterwards to load them. */
    fun restore(filesDir: File, b: JSONObject) {
        require(b.optString("kind") == "lifeos-backup") { "That isn't a Life OS backup." }
        val files = b.getJSONObject("files")
        val base = filesDir.canonicalFile
        files.keys().forEach { rel ->
            if (DIRS.none { rel.startsWith("$it/") }) return@forEach
            val f = File(filesDir, rel).canonicalFile
            if (!f.path.startsWith(base.path + File.separator)) return@forEach
            f.parentFile?.mkdirs()
            val o = files.getJSONObject(rel)
            if (o.has("text")) f.writeText(o.getString("text")) else f.writeBytes(java.util.Base64.getDecoder().decode(o.optString("b64")))
        }
    }

    fun toMarkdown(b: JSONObject): String =
        "# Life OS phone backup\n\nWritten by the Life OS app on ${Logic.dayId(b.optLong("created"))}. " +
            "Restore it from the app's Systems tab. Holds: ${summary(b)}.\n\n```json\n" + b.toString() + "\n```\n"

    fun fromText(s: String): JSONObject {
        val t = s.trim()
        val body = if (t.startsWith("{")) t else t.substringAfter("```json", "").substringBeforeLast("```").trim()
        return JSONObject(body)
    }
}
