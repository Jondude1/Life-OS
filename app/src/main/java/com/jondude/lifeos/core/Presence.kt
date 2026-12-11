package com.jondude.lifeos.core

import java.util.Calendar
import java.util.Locale

/**
 * Atlas as a presence in Jon's day, not only an answer box: it notices the hour and how the evening is going,
 * the way someone beside him would, and may say so once, gently. It never refuses or holds anything back for it.
 */
object Presence {
    /**
     * A line for Atlas's context late at night when Jon has been at it a while, or "" when there's nothing to notice.
     * [jonTurns] are the times of Jon's own messages.
     */
    fun lateLine(now: Long, jonTurns: List<Long>, reportsTonight: Int = 0): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val h = c.get(Calendar.HOUR_OF_DAY)
        if (h in 5..22) return ""
        val since = now - 3 * 3_600_000L
        val asks = jonTurns.count { it in since..now }
        if (asks < 6 && reportsTonight < 2) return ""
        val clock = String.format(Locale.US, "%d:%02d %s", (h + 11) % 12 + 1, c.get(Calendar.MINUTE), if (h < 12) "AM" else "PM")
        val what = buildList {
            if (asks >= 6) add("he has sent $asks messages in the last three hours")
            if (reportsTonight >= 2) add("he has started $reportsTonight research reports tonight")
        }.joinToString(" and ")
        return "It's $clock and $what. If it fits, you may notice that once, kindly and in a few words, the way a friend " +
            "beside him would (it's late; the work will keep till morning). Still do everything he asks; never refuse, lecture or repeat it."
    }
}
