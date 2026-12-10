package com.jondude.lifeos.brain

import android.content.Context
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Atlas's long memory of the conversation. Atlas only sees the last few messages word for word, so older
 * ones are folded, a batch at a time, into short running notes that ride along with every turn.
 * The notes are kept on the phone and mirrored to "Life OS/Atlas conversation notes.md" in the vault.
 */
object Memory {
    /** Messages Atlas sees word for word each turn. */
    const val WINDOW = 16
    /** How many older messages pile up before they're folded into the notes. */
    const val BATCH = 16
    const val MAX_CHARS = 2400

    val notes = MutableStateFlow("")
    private var file: File? = null

    fun init(ctx: Context) {
        val f = File(File(ctx.filesDir, "store").apply { mkdirs() }, "conversation-notes.md")
        file = f
        notes.value = if (f.exists()) f.readText() else ""
    }

    private var foldedUpTo: Long
        get() = Prefs.sp.getLong("memFoldedUpTo", 0L)
        set(v) = Prefs.sp.edit().putLong("memFoldedUpTo", v).apply()

    /** Messages that have left the word-for-word window but aren't in the notes yet. */
    fun unfolded(chat: List<Msg>): List<Msg> {
        val real = chat.filter { !it.failed }
        if (real.size <= WINDOW) return emptyList()
        return real.dropLast(WINDOW).filter { it.ts > foldedUpTo }
    }

    fun context(): String {
        val n = notes.value.trim()
        return if (n.isEmpty()) "" else "\nYour notes on earlier conversations with Jon (older than the messages below):\n$n\n"
    }

    fun prompt(old: String, batch: List<Msg>): String = buildString {
        append("You keep short running notes on your conversations with Jon so you remember them later. ")
        append("Here are your notes so far and the next stretch of conversation. Rewrite the notes to include what matters from it: ")
        append("decisions, plans, things he told you about himself, his preferences, how things turned out, and threads still open. ")
        append("Drop small talk and anything already done and no longer relevant. Plain lines starting with \"- \", dated where it helps, ")
        append("newest last, under $MAX_CHARS characters. Reply with the notes only, no preamble and no ACTION lines.\n\n")
        append("NOTES SO FAR:\n").append(old.ifBlank { "(none yet)" }).append("\n\nCONVERSATION:\n")
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
        batch.forEach { append("[${fmt.format(Date(it.ts))}] ${if (it.role == "jon") "Jon" else "Atlas"}: ${it.text.take(700)}\n") }
    }

    /** Folds the oldest unfolded batch into the notes, if there's a full batch. [summarize] asks a brain. */
    suspend fun maybeFold(summarize: suspend (String) -> String) {
        val pending = unfolded(Store.chat.all)
        if (pending.size < BATCH) return
        val batch = pending.take(BATCH * 2)
        val out = try { summarize(prompt(notes.value, batch)).trim() } catch (_: Exception) { return }
        if (out.isBlank()) return
        save(out.take(MAX_CHARS + 400))
        foldedUpTo = batch.last().ts
    }

    fun save(text: String) {
        notes.value = text
        file?.writeText(text)
        VaultSync.conversationNotes()
    }

    /** Jon asked Atlas to forget the notes. */
    fun clear() {
        save("")
        foldedUpTo = Store.chat.all.lastOrNull()?.ts ?: System.currentTimeMillis()
    }
}
