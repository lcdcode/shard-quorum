package com.lcdcode.shardquorum.export

import java.io.IOException
import java.io.OutputStream

/** A user-chosen destination document, written once or discarded. */
interface DocumentTarget {
    /** Opens the document for writing, truncating it; null if the provider refuses. */
    fun openForWrite(): OutputStream?

    /** Removes the document; false if the provider reports it could not. */
    fun delete(): Boolean
}

sealed interface DocumentWriteResult {
    data object Written : DocumentWriteResult

    /**
     * The payload did not fully land. [leftoverRemoved] is false when an empty
     * or truncated file may remain at the destination.
     */
    data class Failed(val cause: Exception?, val leftoverRemoved: Boolean) : DocumentWriteResult
}

/**
 * Writes a payload to a [DocumentTarget] all-or-nothing, as far as the provider
 * allows: on any failure the partial document is deleted, so a truncated shard
 * file never sits at the destination looking like a valid backup.
 */
object DocumentWriter {
    fun write(target: DocumentTarget, bytes: ByteArray): DocumentWriteResult {
        val cause: Exception? = try {
            val stream = target.openForWrite()
            if (stream != null) {
                // close() is inside use{}, so a failed flush to a network-backed
                // provider is caught here too, not just a failed write().
                stream.use { it.write(bytes) }
                return DocumentWriteResult.Written
            }
            null
        } catch (e: IOException) {
            e
        } catch (e: SecurityException) {
            e
        } catch (e: IllegalArgumentException) {
            // Raised by providers that reject the open mode or the uri.
            e
        }
        return DocumentWriteResult.Failed(cause, removeLeftover(target))
    }

    private fun removeLeftover(target: DocumentTarget): Boolean = try {
        target.delete()
    } catch (e: IOException) {
        false
    } catch (e: SecurityException) {
        false
    } catch (e: UnsupportedOperationException) {
        // Providers without delete support rethrow this to modern targets.
        false
    } catch (e: IllegalArgumentException) {
        false
    }
}
