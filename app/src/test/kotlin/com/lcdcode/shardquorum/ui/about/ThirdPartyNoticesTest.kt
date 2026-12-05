package com.lcdcode.shardquorum.ui.about

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards THIRD_PARTY_NOTICES.md, which the build packages into the APK for the licenses page.
 * Which Maven dependencies must be listed is enforced at build time by verifyThirdPartyNotices;
 * this test makes sure the notices the licenses themselves require are never dropped, including
 * vendored code that the build check cannot see.
 */
class ThirdPartyNoticesTest {

    private val notices: String = sequenceOf("../THIRD_PARTY_NOTICES.md", "THIRD_PARTY_NOTICES.md")
        .map(::File)
        .firstOrNull(File::isFile)
        ?.readText()
        ?: error("THIRD_PARTY_NOTICES.md not found from ${File(".").absolutePath}")

    private val flattened: String =
        notices.replace("\\.", ".").split(Regex("\\s+")).joinToString(" ")

    @Test
    fun requiredNoticesArePresent() {
        val missing = REQUIRED_NOTICES.filterNot { flattened.contains(it) }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun licenseSectionNumbersStayEscaped() {
        val unescaped = notices.lines().filter { NUMBERED_LIST_ITEM.containsMatchIn(it) }
        assertTrue("Unescaped 'N.' would render as a list: $unescaped", unescaped.isEmpty())
    }

    @Test
    fun fileParsesIntoHeadingsAndText() {
        val blocks = NoticesParser.parse(notices)
        val headings = blocks.filterIsInstance<NoticeBlock.Heading>().map { it.text }
        assertTrue(headings.contains("Third-party notices"))
        assertTrue(headings.contains("Apache License 2.0"))
        assertTrue(blocks.none { it is NoticeBlock.Paragraph && it.text.contains("\\.") })
    }

    private companion object {
        val NUMBERED_LIST_ITEM = Regex("""^\s*\d+\.\s""")

        val REQUIRED_NOTICES = listOf(
            // Apache License 2.0, section 4(a): a copy of the license.
            "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION",
            "END OF TERMS AND CONDITIONS",
            // Apache License 2.0, section 4(d): NOTICE file contents.
            "kotlinx.coroutines library. Copyright 2016-2024 JetBrains s.r.o and contributors",
            // MIT: vendored Nayuki QR Code generator.
            "Copyright (c) Project Nayuki. (MIT License)",
            "The above copyright notice and this permission notice shall be included",
            // BSD-2-Clause-Patent: Blockchain Commons Bytewords word list.
            "Copyright (C) 2020 Blockchain Commons, LLC",
            "SPDX-License-Identifier: BSD-2-Clause-Patent",
            "Redistributions in binary form must reproduce the above copyright notice",
            // Kotlin standard library's incorporated Boost-licensed code.
            "Boost Software License - Version 1.0",
        )
    }
}
