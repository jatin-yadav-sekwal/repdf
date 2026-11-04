package com.pdfshelf.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pdfshelf.scan.StorageAccess

@Composable
fun PdfShelfRoot(
    externalDocument: Uri?,
    onExternalDocumentConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: LibraryViewModel = viewModel()

    var openUri by rememberSaveable { mutableStateOf<String?>(null) }
    var openTitle by rememberSaveable { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refresh(force = true)
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val title = displayNameOf(context, uri) ?: "PDF"
            openTitle = title
            openUri = uri.toString()
            viewModel.registerExternalDocument(uri, title)
        }
    }

    // Returning from the "All files access" settings screen has to re-check permissions.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refresh(force = false)
    }

    LaunchedEffect(externalDocument) {
        val uri = externalDocument ?: return@LaunchedEffect
        val title = displayNameOf(context, uri) ?: "PDF"
        openTitle = title
        openUri = uri.toString()
        viewModel.registerExternalDocument(uri, title)
        onExternalDocumentConsumed()
    }

    val currentUri = openUri
    if (currentUri != null) {
        BackHandler {
            openUri = null
            viewModel.clearSearch()
        }
        ReaderScreen(
            documentUri = Uri.parse(currentUri),
            title = openTitle ?: "PDF",
            onBack = {
                openUri = null
                viewModel.clearSearch()
            },
            onHome = {
                openUri = null
                viewModel.clearSearch()
            },
        )
    } else {
        LibraryScreen(
            viewModel = viewModel,
            onOpen = { item ->
                openTitle = item.displayName
                openUri = item.uri
            },
            onRequestAccess = {
                if (StorageAccess.needsRuntimePermission()) {
                    permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                } else {
                    runCatching {
                        context.startActivity(StorageAccess.allFilesSettingsIntent(context))
                    }
                }
            },
            onOpenDocument = {
                openDocumentLauncher.launch(arrayOf("application/pdf"))
            },
        )
    }
}

/** Best-effort display name for a document handed to us by another app. */
private fun displayNameOf(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment
