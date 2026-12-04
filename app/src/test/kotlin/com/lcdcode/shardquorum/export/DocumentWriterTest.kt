package com.lcdcode.shardquorum.export

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class DocumentWriterTest {

    private val payload = ByteArray(64) { it.toByte() }

    /** In-memory target; [stream] supplies what openForWrite returns or throws. */
    private class FakeTarget(
        private val stream: () -> OutputStream?,
        private val onDelete: () -> Boolean = { true },
    ) : DocumentTarget {
        var deleteCalls = 0
        override fun openForWrite(): OutputStream? = stream()
        override fun delete(): Boolean {
            deleteCalls++
            return onDelete()
        }
    }

    /** Accepts [limit] bytes, then fails, like a provider running out of space. */
    private class FailingAfter(private val limit: Int) : OutputStream() {
        val received = ByteArrayOutputStream()
        override fun write(b: Int) {
            if (received.size() >= limit) throw IOException("no space left")
            received.write(b)
        }
    }

    @Test
    fun successfulWriteDeliversPayloadAndKeepsFile() {
        val sink = ByteArrayOutputStream()
        val target = FakeTarget({ sink })

        val result = DocumentWriter.write(target, payload)

        assertEquals(DocumentWriteResult.Written, result)
        assertArrayEquals(payload, sink.toByteArray())
        assertEquals(0, target.deleteCalls)
    }

    @Test
    fun midWriteFailureDeletesPartialFile() {
        val target = FakeTarget({ FailingAfter(limit = 10) })

        val result = DocumentWriter.write(target, payload)

        assertTrue(result is DocumentWriteResult.Failed)
        result as DocumentWriteResult.Failed
        assertTrue(result.cause is IOException)
        assertTrue(result.leftoverRemoved)
        assertEquals(1, target.deleteCalls)
    }

    @Test
    fun failureOnCloseIsTreatedAsFailedWrite() {
        val closeError = IOException("flush to provider failed")
        val target = FakeTarget({
            object : OutputStream() {
                override fun write(b: Int) = Unit
                override fun close() = throw closeError
            }
        })

        val result = DocumentWriter.write(target, payload) as DocumentWriteResult.Failed

        assertSame(closeError, result.cause)
        assertEquals(1, target.deleteCalls)
    }

    @Test
    fun providerRefusingToOpenDeletesEmptyFile() {
        val target = FakeTarget({ null })

        val result = DocumentWriter.write(target, payload) as DocumentWriteResult.Failed

        assertNull(result.cause)
        assertTrue(result.leftoverRemoved)
        assertEquals(1, target.deleteCalls)
    }

    @Test
    fun revokedPermissionIsReportedNotThrown() {
        val target = FakeTarget({ throw SecurityException("grant revoked") })

        val result = DocumentWriter.write(target, payload) as DocumentWriteResult.Failed

        assertTrue(result.cause is SecurityException)
    }

    @Test
    fun reportsLeftoverWhenDeleteFails() {
        val target = FakeTarget(
            stream = { FailingAfter(limit = 0) },
            onDelete = { throw UnsupportedOperationException("delete not supported") },
        )

        val result = DocumentWriter.write(target, payload) as DocumentWriteResult.Failed

        assertFalse(result.leftoverRemoved)
    }

    @Test
    fun reportsLeftoverWhenProviderDeclinesDelete() {
        val target = FakeTarget(stream = { FailingAfter(limit = 0) }, onDelete = { false })

        val result = DocumentWriter.write(target, payload) as DocumentWriteResult.Failed

        assertFalse(result.leftoverRemoved)
    }
}
