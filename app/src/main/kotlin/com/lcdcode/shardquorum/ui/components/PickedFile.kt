package com.lcdcode.shardquorum.ui.components

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Why the file picker refused a file before handing it to the host. */
enum class FileRejection { RECOVERY_KIT_ZIP }

/** What reading a picked file produced. */
internal sealed interface PickedFile {
    class Content(val bytes: ByteArray) : PickedFile

    /** Starts like a ZIP archive: most likely a recovery kit, which is not itself a shard. */
    data object Zip : PickedFile

    data object TooLarge : PickedFile
}

// Every ZIP the app writes (and almost any other) opens with a local file header.
private val ZIP_LOCAL_HEADER_MAGIC = byteArrayOf(0x50, 0x4b, 0x03, 0x04) // "PK\u0003\u0004"
private const val READ_CHUNK_BYTES = 8192

/**
 * Reads at most [cap] bytes of [input]. A ZIP is recognized from its first bytes,
 * before the cap applies, so a kit is reported as such whatever its size.
 */
internal fun readPicked(input: InputStream, cap: Int): PickedFile {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(READ_CHUNK_BYTES)
    var total = 0
    var headerChecked = false
    while (true) {
        val read = input.read(chunk)
        if (read < 0) break
        buffer.write(chunk, 0, read)
        total += read
        if (!headerChecked && total >= ZIP_LOCAL_HEADER_MAGIC.size) {
            if (startsWithZipMagic(buffer.toByteArray())) return PickedFile.Zip
            headerChecked = true
        }
        if (total > cap) return PickedFile.TooLarge
    }
    return PickedFile.Content(buffer.toByteArray())
}

private fun startsWithZipMagic(head: ByteArray): Boolean =
    head.copyOf(ZIP_LOCAL_HEADER_MAGIC.size).contentEquals(ZIP_LOCAL_HEADER_MAGIC)
