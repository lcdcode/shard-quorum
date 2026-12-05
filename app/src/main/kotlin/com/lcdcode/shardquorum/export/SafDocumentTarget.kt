package com.lcdcode.shardquorum.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.OutputStream

/** A [DocumentTarget] backed by a Storage Access Framework document [uri]. */
class SafDocumentTarget(
    private val resolver: ContentResolver,
    private val uri: Uri,
) : DocumentTarget {

    // "wt", not the default "w": some providers do not truncate on "w", which
    // would leave stale trailing bytes after a shorter payload.
    override fun openForWrite(): OutputStream? = resolver.openOutputStream(uri, TRUNCATING_WRITE)

    override fun delete(): Boolean = DocumentsContract.deleteDocument(resolver, uri)

    private companion object {
        const val TRUNCATING_WRITE = "wt"
    }
}
