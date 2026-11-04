package com.pdfshelf

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import com.pdfshelf.ui.PdfShelfRoot
import com.pdfshelf.ui.theme.PdfShelfTheme

class MainActivity : ComponentActivity() {

    /** Document handed over by another app through ACTION_VIEW / ACTION_SEND. */
    private var externalDocument by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            externalDocument = intent?.pdfUri()
        }
        setContent {
            PdfShelfTheme {
                PdfShelfRoot(
                    externalDocument = externalDocument,
                    onExternalDocumentConsumed = { externalDocument = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        externalDocument = intent.pdfUri()
    }

    private fun Intent.pdfUri(): Uri? = when (action) {
        Intent.ACTION_VIEW -> data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
            this,
            Intent.EXTRA_STREAM,
            Uri::class.java,
        )
        else -> null
    }
}
