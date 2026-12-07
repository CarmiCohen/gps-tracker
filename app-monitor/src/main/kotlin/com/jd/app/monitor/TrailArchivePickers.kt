package com.jd.app.monitor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import com.jd.core.ui.GpsTrackerFolder

/** The folder picker of the daily trail archive, starting in the GPS-Tracker folder (ISSUE-NOV25.22-O145). */
class PickArchiveFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input ?: GpsTrackerFolder.initialUri)
}

/** The day files picker of the map's view of saved days: several at once, starting in the archive folder [startUri]. */
class PickDayFiles(private val startUri: Uri?) : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, startUri ?: GpsTrackerFolder.initialUri)

    companion object {
        /** A picked tree's own document, the form a picker's start takes. */
        fun folderDocument(treeUri: String?): Uri? = treeUri?.let(Uri::parse)?.let { tree ->
            runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)) }.getOrNull()
        }
    }
}
