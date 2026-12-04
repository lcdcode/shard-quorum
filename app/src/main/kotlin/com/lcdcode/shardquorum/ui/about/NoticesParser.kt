package com.lcdcode.shardquorum.ui.about

/** One displayable block of the third-party notices, already stripped to plain text. */
sealed interface NoticeBlock {
    data class Heading(val level: Int, val text: String) : NoticeBlock
    data class Bullet(val text: String) : NoticeBlock
    data class Paragraph(val text: String) : NoticeBlock
}

/**
 * Minimal reader for THIRD_PARTY_NOTICES.md, so the licenses page needs no Markdown library.
 * Understands ATX headings, "* " bullets and paragraphs. Consecutive lines of a block are
 * joined with single spaces (as Markdown does) and inline markup is reduced to plain text:
 * bold markers and backticks are dropped, autolinks lose their angle brackets, and
 * backslash escapes such as "1\." become literal characters.
 */
object NoticesParser {
    private const val BULLET_PREFIX = "* "
    private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
    private val AUTOLINK = Regex("""<(https?://[^>\s]+)>""")
    private val BOLD_MARKER = Regex("""(?<!\\)\*\*""")
    private val CODE_MARKER = Regex("""(?<!\\)`""")
    private val ESCAPE = Regex("""\\([\\`*_{}\[\]()#+\-.!<>])""")

    fun parse(text: String): List<NoticeBlock> {
        val blocks = mutableListOf<NoticeBlock>()
        val pending = PendingBlock()
        for (line in text.lines().map(String::trim)) {
            val heading = HEADING.matchEntire(line)
            when {
                line.isEmpty() -> pending.flushInto(blocks)
                heading != null -> {
                    pending.flushInto(blocks)
                    val (marks, title) = heading.destructured
                    blocks += NoticeBlock.Heading(marks.length, inline(title))
                }
                line.startsWith(BULLET_PREFIX) -> {
                    pending.flushInto(blocks)
                    pending.start(isBullet = true, line.removePrefix(BULLET_PREFIX))
                }
                pending.isOpen -> pending.append(line)
                else -> pending.start(isBullet = false, line)
            }
        }
        pending.flushInto(blocks)
        return blocks
    }

    /** Reduces inline Markdown to plain text. Escapes are resolved last so "\*" survives. */
    internal fun inline(text: String): String = text
        .replace(AUTOLINK, "$1")
        .replace(BOLD_MARKER, "")
        .replace(CODE_MARKER, "")
        .replace(ESCAPE, "$1")
        .trim()

    private class PendingBlock {
        private val lines = mutableListOf<String>()
        private var isBullet = false

        val isOpen: Boolean get() = lines.isNotEmpty()

        fun start(isBullet: Boolean, firstLine: String) {
            this.isBullet = isBullet
            lines += firstLine
        }

        fun append(line: String) {
            lines += line
        }

        fun flushInto(blocks: MutableList<NoticeBlock>) {
            if (!isOpen) return
            val text = inline(lines.joinToString(" "))
            blocks += if (isBullet) NoticeBlock.Bullet(text) else NoticeBlock.Paragraph(text)
            lines.clear()
        }
    }
}
