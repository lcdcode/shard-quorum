package com.lcdcode.shardquorum.ui.about

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticesParserTest {

    @Test
    fun headingsKeepTheirLevel() {
        val blocks = NoticesParser.parse("# Title\n\n## Section\n\n#### Deep")
        assertEquals(
            listOf(
                NoticeBlock.Heading(1, "Title"),
                NoticeBlock.Heading(2, "Section"),
                NoticeBlock.Heading(4, "Deep"),
            ),
            blocks,
        )
    }

    @Test
    fun paragraphLinesAreJoinedUntilBlankLine() {
        val blocks = NoticesParser.parse("Copyright 2008 Google Inc.\nAll rights reserved.\n\nNext")
        assertEquals(
            listOf(
                NoticeBlock.Paragraph("Copyright 2008 Google Inc. All rights reserved."),
                NoticeBlock.Paragraph("Next"),
            ),
            blocks,
        )
    }

    @Test
    fun bulletTakesItsIndentedContinuationLine() {
        val text = "* **ZXing** - ZXing authors. <https://github.com/zxing/zxing>\n" +
            "  Maven groups: `com.google.zxing`\n" +
            "* Second"
        assertEquals(
            listOf(
                NoticeBlock.Bullet(
                    "ZXing - ZXing authors. https://github.com/zxing/zxing " +
                        "Maven groups: com.google.zxing",
                ),
                NoticeBlock.Bullet("Second"),
            ),
            NoticesParser.parse(text),
        )
    }

    @Test
    fun headingEndsAnOpenParagraph() {
        val blocks = NoticesParser.parse("Body text\n### NOTICE: x")
        assertEquals(
            listOf(NoticeBlock.Paragraph("Body text"), NoticeBlock.Heading(3, "NOTICE: x")),
            blocks,
        )
    }

    @Test
    fun escapesBecomeLiteralAfterMarkupIsStripped() {
        assertEquals("1. Definitions.", NoticesParser.inline("""1\. Definitions."""))
        assertEquals("a * b", NoticesParser.inline("""a \* b"""))
        assertEquals("bold and code", NoticesParser.inline("**bold** and `code`"))
    }

    @Test
    fun emptyInputHasNoBlocks() {
        assertEquals(emptyList<NoticeBlock>(), NoticesParser.parse("\n\n"))
    }
}
