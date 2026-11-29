@file:Suppress("BlockingMethodInNonBlockingContext")

package com.github.kr328.clash.remote

import android.content.Context
import android.net.Uri
import androidx.core.os.bundleOf
import com.github.kr328.clash.common.constants.Authorities
import com.github.kr328.clash.common.util.HumanMessage
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.model.File
import com.github.kr328.clash.design.util.localeCollator
import com.github.kr328.clash.service.FilesProvider
import com.github.kr328.clash.util.copyContentTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import android.provider.DocumentsContract as DC

class FilesRejected(message: String) : IOException(message), HumanMessage

class FilesClient(private val context: Context) {
    suspend fun list(parentDocumentId: String): List<File> = withContext(Dispatchers.IO) {
        val uri = DC.buildChildDocumentsUri(Authorities.FILES_PROVIDER, parentDocumentId)

        context.contentResolver.query(uri, FilesProjection, null, null, null)?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DC.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = cursor.getColumnIndex(DC.Document.COLUMN_DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(DC.Document.COLUMN_SIZE)
            val lastModified = cursor.getColumnIndex(DC.Document.COLUMN_LAST_MODIFIED)
            val mimeTypeIndex = cursor.getColumnIndex(DC.Document.COLUMN_MIME_TYPE)

            cursor.moveToFirst()

            List(cursor.count) {
                File(
                    id = cursor.getString(idIndex),
                    name = cursor.getString(nameIndex),
                    size = cursor.getLong(sizeIndex),
                    lastModified = cursor.getLong(lastModified),
                    isDirectory = cursor.getString(mimeTypeIndex) == DC.Document.MIME_TYPE_DIR,
                ).also {
                    cursor.moveToNext()
                }
            }.sortedWith(compareBy<File> { !it.isDirectory }.thenBy(localeCollator()) { it.name })
        } ?: throw IllegalStateException(context.getString(R.string.clod_service_unavailable))
    }

    suspend fun renameDocument(documentId: String, name: String) = withContext(Dispatchers.IO) {
        val uri = buildDocumentUri(documentId)

        try {
            DC.renameDocument(context.contentResolver, uri, name)
        } catch (e: IllegalArgumentException) {
            throw FilesRejected(e.message.orEmpty())
        }
    }

    suspend fun deleteDocument(documentId: String) = withContext(Dispatchers.IO) {
        val uri = buildDocumentUri(documentId)

        DC.deleteDocument(context.contentResolver, uri)
    }

    suspend fun importDocument(
        parentDocumentId: String,
        source: Uri,
        name: String
    ) = importTo("$parentDocumentId/$name", source)

    suspend fun copyDocument(
        documentId: String,
        source: Uri
    ) = importTo(documentId, source)

    suspend fun copyDocument(
        target: Uri,
        documentId: String
    ) {
        val source = buildDocumentUri(documentId)

        context.contentResolver.copyContentTo(source, target)
    }

    private suspend fun importTo(documentId: String, source: Uri) {
        withContext(Dispatchers.IO) {
            context.contentResolver.call(
                buildDocumentUri(documentId),
                FilesProvider.METHOD_IMPORT,
                documentId,
                bundleOf(FilesProvider.EXTRA_SOURCE to source.toString())
            ) ?: throw IllegalStateException(context.getString(R.string.clod_service_unavailable))
        }
    }

    fun buildDocumentUri(documentId: String): Uri {
        return DC.buildDocumentUri(Authorities.FILES_PROVIDER, documentId)
    }

    companion object {
        private val FilesProjection = arrayOf(
            DC.Document.COLUMN_DOCUMENT_ID,
            DC.Document.COLUMN_DISPLAY_NAME,
            DC.Document.COLUMN_SIZE,
            DC.Document.COLUMN_LAST_MODIFIED,
            DC.Document.COLUMN_MIME_TYPE,
        )
    }
}
