package com.pdfshelf.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pdfshelf.scan.DocumentAccess

@Composable
fun PdfShelfRoot(
    externalDocument: Uri?,
    onExternalDocumentConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: LibraryViewModel = viewModel()
    val setupComplete by viewModel.setupComplete.collectAsStateWithLifecycle()

    var openUri by rememberSaveable { mutableStateOf<String?>(null) }
    var openTitle by rememberSaveable { mutableStateOf<String?>(null) }

    // Bumped whenever the set of granted folders changes, so the setup screen re-reads them.
    var folderRevision by remember { mutableIntStateOf(0) }
    val grantedFolders = remember(folderRevision) { DocumentAccess.foldersDetailed(context) }

    // The Play-compliant way to read folders: the user picks one, we keep the grant. The
    // picker opens in Download, where most PDFs already are.
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            DocumentAccess.add(context, uri)
            folderRevision++
            viewModel.refresh(force = true)
        }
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

    // A folder grant can be revoked in system settings while we are backgrounded.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        folderRevision++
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
    when {
        currentUri != null -> {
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
        }

        // First run: one screen, one decision. Picking nothing is allowed.
        setupComplete == false -> LibrarySetupScreen(
            folders = grantedFolders,
            onAddFolder = { folderLauncher.launch(DocumentAccess.suggestedStart()) },
            onRemoveFolder = { folder ->
                DocumentAccess.remove(context, folder.uri)
                folderRevision++
                viewModel.refresh(force = true)
            },
            onContinue = { viewModel.completeSetup() },
            onSkip = { viewModel.completeSetup() },
        )

        setupComplete == true -> LibraryScreen(
            viewModel = viewModel,
            onOpen = { item ->
                openTitle = item.displayName
                openUri = item.uri
            },
            onRequestAccess = { folderLauncher.launch(DocumentAccess.suggestedStart()) },
            onOpenDocument = {
                openDocumentLauncher.launch(arrayOf("application/pdf"))
            },
        )

        // Stored flag not read yet: one frame, not worth a spinner.
        else -> Box(Modifier.fillMaxSize())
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
