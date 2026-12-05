package com.lcdcode.shardquorum.ui.components

import com.lcdcode.shardquorum.export.RecoveryKit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Random

class PickedFileTest {

    private val cap = 1024

    /** Delivers one byte per read(), like a slow provider. */
    private class TrickleStream(bytes: ByteArray) : InputStream() {
        private val source = ByteArrayInputStream(bytes)
        override fun read(): Int = source.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            if (len == 0) 0 else source.read(b, off, 1)
    }

    private fun kitZip(extraBytes: Int = 0): ByteArray = ByteArrayOutputStream().also {
        RecoveryKit.writeZip(
            mapOf(
                RecoveryKit.shardTextName(1, 3) to "ur:sskr/example".toByteArray(),
                // Seeded random bytes, so DEFLATE cannot shrink the kit below the cap.
                "padding.bin" to ByteArray(extraBytes).also { Random(PADDING_SEED).nextBytes(it) },
            ),
            it,
        )
    }.toByteArray()

    @Test
    fun textFilePassesThrough() {
        val text = "tuna next keep\nur:sskr/abc\n".toByteArray()
        val picked = readPicked(ByteArrayInputStream(text), cap)
        assertTrue(picked is PickedFile.Content)
        assertArrayEquals(text, (picked as PickedFile.Content).bytes)
    }

    @Test
    fun recoveryKitIsRecognizedAsZip() {
        assertEquals(PickedFile.Zip, readPicked(ByteArrayInputStream(kitZip()), cap))
    }

    @Test
    fun zipLargerThanCapIsStillRecognized() {
        val bigKit = kitZip(extraBytes = cap * 8)
        assertTrue(bigKit.size > cap)
        assertEquals(PickedFile.Zip, readPicked(ByteArrayInputStream(bigKit), cap))
    }

    @Test
    fun zipHeaderSplitAcrossReadsIsRecognized() {
        assertEquals(PickedFile.Zip, readPicked(TrickleStream(kitZip()), cap))
    }

    @Test
    fun oversizedNonZipIsTooLarge() {
        val big = ByteArray(cap + 1) { 'a'.code.toByte() }
        assertEquals(PickedFile.TooLarge, readPicked(ByteArrayInputStream(big), cap))
    }

    @Test
    fun fileShorterThanZipHeaderIsContent() {
        val picked = readPicked(ByteArrayInputStream(byteArrayOf(0x50, 0x4b)), cap)
        assertTrue(picked is PickedFile.Content)
    }

    @Test
    fun textMerelyStartingWithPkIsContent() {
        val picked = readPicked(ByteArrayInputStream("PK is not a zip".toByteArray()), cap)
        assertTrue(picked is PickedFile.Content)
    }

    private companion object {
        const val PADDING_SEED = 42L
    }
}
