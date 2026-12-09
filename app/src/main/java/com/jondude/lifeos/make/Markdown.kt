package com.jondude.lifeos.make

/** Markdown split into blocks a viewer can lay out. Inline marks (bold, links) are left in the text. */
sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Para(val text: String) : MdBlock()
    data class ListItem(val text: String, val ordered: Boolean, val number: Int, val indent: Int, val task: Boolean?, ) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Code(val text: String, val lang: String) : MdBlock()
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock()
    object Rule : MdBlock()
}

object Markdown {
    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val BULLET = Regex("^(\\s*)[-*+]\\s+(\\[( |x|X)]\\s+)?(.*)$")
    private val ORDERED = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    fun parse(src: String): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        val lines = src.replace("\r\n", "\n").lines()
        var i = 0
        val para = StringBuilder()
        fun flush() { if (para.isNotBlank()) out += MdBlock.Para(para.toString().trim()); para.clear() }
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t.startsWith("```") || t.startsWith("~~~") -> {
                    flush()
                    val fence = t.take(3); val lang = t.drop(3).trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith(fence)) { code.append(lines[i]).append('\n'); i++ }
                    out += MdBlock.Code(code.toString().trimEnd('\n'), lang)
                }
                t.isEmpty() -> flush()
                HEADING.matches(t) -> { flush(); val m = HEADING.find(t)!!; out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2]) }
                RULE.matches(t) -> { flush(); out += MdBlock.Rule }
                t.startsWith("|") && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1]) -> {
                    flush()
                    val header = cells(t)
                    i += 2
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) { rows += cells(lines[i].trim()); i++ }
                    out += MdBlock.Table(header, rows.map { r -> r + List(maxOf(0, header.size - r.size)) { "" } })
                    continue
                }
                BULLET.matches(line) -> {
                    flush(); val m = BULLET.find(line)!!
                    out += MdBlock.ListItem(m.groupValues[4], false, 0, m.groupValues[1].length / 2,
                        if (m.groupValues[2].isEmpty()) null else m.groupValues[3].lowercase() == "x")
                }
                ORDERED.matches(line) -> {
                    flush(); val m = ORDERED.find(line)!!
                    out += MdBlock.ListItem(m.groupValues[3], true, m.groupValues[2].toIntOrNull() ?: 1, m.groupValues[1].length / 2, null)
                }
                t.startsWith(">") -> {
                    flush()
                    val q = StringBuilder()
                    while (i < lines.size && lines[i].trim().startsWith(">")) { q.append(lines[i].trim().removePrefix(">").trim()).append('\n'); i++ }
                    out += MdBlock.Quote(q.toString().trim())
                    continue
                }
                else -> { if (para.isNotEmpty()) para.append(' '); para.append(t) }
            }
            i++
        }
        flush()
        return out
    }

    private fun cells(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }

    /** Inline spans: (text, style) where style is a set of "b", "i", "code", "strike", "link". */
    data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false,
                    val strike: Boolean = false, val link: String = "")

    private val INLINE = Regex("(`[^`]+`)|(\\*\\*[^*]+\\*\\*|__[^_]+__)|(~~[^~]+~~)|(\\[[^\\]]+]\\([^)]+\\))|(\\*[^*\\s][^*]*\\*|(?<![A-Za-z0-9])_[^_\\s][^_]*_(?![A-Za-z0-9]))")

    fun spans(s: String): List<Span> {
        val out = mutableListOf<Span>()
        var pos = 0
        INLINE.findAll(s).forEach { m ->
            if (m.range.first > pos) out += Span(s.substring(pos, m.range.first))
            val v = m.value
            out += when {
                m.groups[1] != null -> Span(v.trim('`'), code = true)
                m.groups[2] != null -> Span(v.drop(2).dropLast(2), bold = true)
                m.groups[3] != null -> Span(v.drop(2).dropLast(2), strike = true)
                m.groups[4] != null -> Span(v.substringAfter('[').substringBefore("]("), link = v.substringAfter("](").dropLast(1))
                else -> Span(v.drop(1).dropLast(1), italic = true)
            }
            pos = m.range.last + 1
        }
        if (pos < s.length) out += Span(s.substring(pos))
        return out
    }
}
