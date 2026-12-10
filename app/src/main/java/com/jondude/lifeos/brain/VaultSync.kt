package com.jondude.lifeos.brain

import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Mirrors the phone's copy into the Obsidian vault on Nexus, under "Life OS/".
 * Each file is rewritten whole a moment after it changes, so the vault always matches the app.
 */
object VaultSync {
    const val ROOT = "Life OS"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = mutableMapOf<String, Job>()
    val lastResult = MutableStateFlow("")

    private fun later(key: String, block: suspend () -> Unit) {
        if (!Nexus.vaultConfigured) return
        synchronized(pending) {
            pending[key]?.cancel()
            pending[key] = scope.launch {
                delay(1500)
                try {
                    block()
                    lastResult.value = "Saved to vault"
                } catch (e: Exception) {
                    lastResult.value = "Vault save failed: ${e.message?.take(80)}"
                }
            }
        }
    }

    fun compass() = later("compass") {
        Nexus.putFile("$ROOT/Career/Compass.md", Logic.compassMarkdown(Store.compass.value, Store.energy.all))
    }

    fun roles() = later("roles") { Nexus.putFile("$ROOT/Career/Roles.md", Logic.rolesMarkdown(Store.roles.all)) }

    fun steps() = later("steps") { Nexus.putFile("$ROOT/Career/Weekly steps.md", Logic.stepsMarkdown(Store.steps.all)) }

    fun ideas() = later("ideas") { Nexus.putFile("$ROOT/Ideas.md", Logic.ideasMarkdown(Store.ideas.all)) }

    fun note(n: Note) = later("note:${n.id}") { Nexus.putFile("$ROOT/Notes/${Logic.fileName(n.title)}.md", Logic.noteMarkdown(n)) }

    fun memory() = later("memory") {
        Nexus.putFile("$ROOT/Atlas memory.md", "# What Atlas remembers about Jon\n\n" +
            Store.facts.all.joinToString("\n") { "- ${it.text} (${Logic.dayId(it.created)})" } + "\n")
    }

    fun conversationNotes() = later("convnotes") {
        Nexus.putFile("$ROOT/Atlas conversation notes.md", "# Atlas's notes on our conversations\n\n" + Memory.notes.value + "\n")
    }

    /** Things Atlas made, under "Life OS/Made/": Markdown to read, and the page itself for pages. */
    fun made(m: com.jondude.lifeos.make.Made) = later("made:${m.id}") {
        val name = Logic.fileName(m.title)
        Nexus.putFile("$ROOT/Made/$name.md", com.jondude.lifeos.make.Workshop.vaultMarkdown(m))
        if (m.kind == com.jondude.lifeos.make.Kind.PAGE) Nexus.putFile("$ROOT/Made/$name.html", com.jondude.lifeos.make.Specs.page(m.specJson).html)
    }

    fun journal(text: String) {
        if (!Nexus.vaultConfigured) return
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                Nexus.appendFile("$ROOT/Journal/${Logic.dayId(now)}.md", "\n$text\n")
            } catch (_: Exception) {}
        }
    }

    /** Push everything once, e.g. right after Nexus is set up. */
    fun all() {
        compass(); roles(); steps(); ideas(); memory(); conversationNotes()
        Store.notes.all.forEach { note(it) }
        Store.made.all.forEach { made(it) }
    }
}
