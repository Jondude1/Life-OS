package com.jondude.lifeos.make

/** Plain CSV in and out, with quotes, commas and line breaks inside cells handled. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.replace("\r\n", "\n").replace('\r', '\n')
        val sep = guessSep(s)
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                sep -> { row += cell.toString().trim(); cell.clear() }
                '\n' -> { row += cell.toString().trim(); cell.clear(); if (row.any { it.isNotEmpty() }) rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        row += cell.toString().trim()
        if (row.any { it.isNotEmpty() }) rows += row
        return rows
    }

    /** Commas unless the first line is plainly tab- or semicolon-separated. */
    private fun guessSep(s: String): Char {
        val first = s.lineSequence().firstOrNull().orEmpty()
        return when {
            first.count { it == '\t' } > first.count { it == ',' } -> '\t'
            first.count { it == ';' } > first.count { it == ',' } -> ';'
            else -> ','
        }
    }

    fun cell(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    fun write(columns: List<String>, rows: List<List<String>>): String = buildString {
        append(columns.joinToString(",") { cell(it) }).append("\n")
        rows.forEach { r -> append(r.joinToString(",") { cell(it) }).append("\n") }
    }
}
