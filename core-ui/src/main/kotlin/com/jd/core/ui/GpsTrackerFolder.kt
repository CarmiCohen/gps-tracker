package com.jd.core.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * The one folder every file the user saves goes to: `Download/GPS-Tracker` on the shared storage (Nov19.3).
 * From Android 10 the file is written there directly through MediaStore, with no storage permission and no picker.
 * Android 8 and 9 cannot place a file in a named folder without the storage permission, so they keep the picker
 * ([canSaveDirectly] is false there).
 */
object GpsTrackerFolder {
    const val NAME = "GPS-Tracker"
    val RELATIVE_PATH = "${Environment.DIRECTORY_DOWNLOADS}/$NAME"

    val canSaveDirectly: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** The folder's path, or that of its [subfolder] (such as `Settings`, ISSUE-DEC16.6-O248). */
    fun relativePath(subfolder: String? = null): String = if (subfolder == null) RELATIVE_PATH else "$RELATIVE_PATH/$subfolder"

    /**
     * A new empty file named [displayName] in the folder or its [subfolder] (created as needed), or null when it cannot
     * be created (or before Android 10).
     */
    fun createFile(context: Context, displayName: String, mimeType: String, subfolder: String? = null): Uri? {
        if (!canSaveDirectly) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(subfolder))
        }
        return runCatching {
            context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()
    }

    /** Where a picker starts: the folder or its [subfolder] on the primary storage (a hint the picker may ignore if it does not exist yet). */
    fun initialUri(subfolder: String? = null): Uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:${relativePath(subfolder)}"
    )

    /** The folder's own start uri. */
    val initialUri: Uri get() = initialUri(null)

    /** The shown path, for the "saved to" message. */
    fun shownPath(displayName: String, subfolder: String? = null): String = "${relativePath(subfolder)}/$displayName"
}

/**
 * The one save rule of every file the user saves (SIMP-NOV19.3-S1): the returned function, given a file name, creates
 * the file in the GPS-Tracker folder and calls [onSaved] with its uri and shown path; where that is not possible
 * (before Android 10, or the insert failed) it opens the save picker there, and [onSaved] gets the picked uri and
 * no path (the picker shows the user where the file went). A cancelled picker calls nothing.
 */
@Composable
fun rememberGpsTrackerSaver(
    mimeType: String,
    subfolder: String? = null,
    onSaved: (uri: Uri, savedTo: String?) -> Unit
): (displayName: String) -> Unit {
    val context = LocalContext.current
    val currentOnSaved by rememberUpdatedState(onSaved)
    val pickerLauncher = rememberLauncherForActivityResult(CreateInGpsTrackerFolder(mimeType, subfolder)) { uri ->
        uri?.let { currentOnSaved(it, null) }
    }
    return remember(context, mimeType, subfolder, pickerLauncher) {
        { name ->
            GpsTrackerFolder.createFile(context, name, mimeType, subfolder)
                ?.let { currentOnSaved(it, GpsTrackerFolder.shownPath(name, subfolder)) }
                ?: pickerLauncher.launch(name)
        }
    }
}

/** The system open picker, starting in the GPS-Tracker folder or its [subfolder]. */
class OpenInGpsTrackerFolder(private val subfolder: String? = null) : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, GpsTrackerFolder.initialUri(subfolder))
}

/** The system save picker, starting in the GPS-Tracker folder or its [subfolder] (used only before Android 10). */
class CreateInGpsTrackerFolder(mimeType: String, private val subfolder: String? = null) : ActivityResultContracts.CreateDocument(mimeType) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, GpsTrackerFolder.initialUri(subfolder))
}
