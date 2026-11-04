package com.pdfshelf.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pdfshelf.Graph
import com.pdfshelf.data.SyncOutcome

/**
 * Safety net for the ContentObserver: catches files added while the process was dead.
 */
class PdfSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Graph.init(applicationContext)
        val outcome = runCatching { Graph.repository.refresh(force = false) }.getOrNull()
        if (outcome is SyncOutcome.Synced) {
            runCatching { Graph.thumbnails.backfill(limit = 48) }
        }
        return Result.success()
    }
}
