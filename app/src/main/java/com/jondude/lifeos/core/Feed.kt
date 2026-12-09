package com.jondude.lifeos.core

import kotlinx.coroutines.flow.MutableStateFlow

/** One line of the HUD's activity feed: what Atlas's arms and legs are doing right now. */
data class FeedLine(
    val id: String = newId(),
    val ts: Long = System.currentTimeMillis(),
    val code: String,
    val detail: String,
    /** run, ok, wait, fail, deny */
    val status: String,
    val result: String = "",
)

object Feed {
    val lines = MutableStateFlow<List<FeedLine>>(emptyList())

    fun start(code: String, detail: String, status: String = "run"): String {
        val l = FeedLine(code = code, detail = detail.take(60), status = status)
        lines.value = (lines.value + l).takeLast(40)
        return l.id
    }

    fun finish(id: String, status: String, result: String = "") {
        lines.value = lines.value.map { if (it.id == id) it.copy(status = status, result = result.take(48)) else it }
    }

    fun note(code: String, detail: String, status: String = "ok", result: String = "") =
        finish(start(code, detail), status, result)
}
