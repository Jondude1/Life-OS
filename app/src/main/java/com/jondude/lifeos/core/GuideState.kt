package com.jondude.lifeos.core

import com.jondude.lifeos.make.FaceOps
import com.jondude.lifeos.make.Kind
import kotlinx.coroutines.flow.MutableStateFlow

/** The guided tour's switch and where Jon got to, kept in prefs and watched by the screens. */
object GuideState {
    /** Bumped whenever the guide changes, so screens redraw. */
    val version = MutableStateFlow(0)

    val on: Boolean get() = Prefs.sp.getBoolean("guide_on", false)
    val from: Int get() = Prefs.sp.getInt("guide_from", 0)
    val skipped: Set<String> get() = Prefs.sp.getStringSet("guide_skipped", emptySet()) ?: emptySet()
    /** Whether the front door has offered the tour yet (once, on a fresh install). */
    val offered: Boolean get() = Prefs.sp.getBoolean("guide_offered", false)

    private fun bump() { version.value = version.value + 1 }

    fun setOn(v: Boolean) {
        Prefs.sp.edit().putBoolean("guide_on", v).putBoolean("guide_offered", true).apply(); bump()
    }
    fun dismissOffer() { Prefs.sp.edit().putBoolean("guide_offered", true).apply(); bump() }
    fun restart() { Prefs.sp.edit().putBoolean("guide_on", true).putInt("guide_from", 0).putStringSet("guide_skipped", emptySet()).apply(); bump() }
    fun skip(id: String) { Prefs.sp.edit().putStringSet("guide_skipped", skipped + id).apply(); bump() }
    fun markAsked() { if (!Prefs.sp.getBoolean("door_asked", false)) { Prefs.sp.edit().putBoolean("door_asked", true).apply(); bump() } }

    fun seen(): GuideSeen {
        val made = Store.made.all
        return GuideSeen(
            asked = Prefs.sp.getBoolean("door_asked", false) || Store.chat.all.any { it.role == "jon" },
            faces = made.count { it.kind == Kind.FACE },
            pinnedFaces = FaceOps.pinned(made).size,
            top3 = Store.big3Today().items.isNotEmpty(),
            habits = Store.habits.all.count { !it.archived },
            goals = Store.goals.all.size,
            people = Store.people.all.size,
            journalToday = Store.journalToday().text.isNotBlank(),
            backedUp = Prefs.sp.getLong("lastBackup", 0L) > 0L,
        )
    }

    fun current(): GuideStep? = if (!on) null else Guide.current(from, skipped, seen())
}
