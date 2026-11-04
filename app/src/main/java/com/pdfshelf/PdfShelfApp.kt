package com.pdfshelf

import android.app.Application
import com.pdfshelf.work.SyncScheduler

class PdfShelfApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // androidx.pdf renders inside `:androidx.pdf.service.PdfDocumentServiceImpl`, which runs
        // with android:isolatedProcess="true". That process instantiates this Application too,
        // but it has no ContentProviders — so WorkManager is not initialised there and touching
        // it would crash the renderer before it can open a single page.
        if (!isMainProcess()) return

        Graph.init(this)
        // Cheap: the worker exits in milliseconds when MediaStore's generation is unchanged.
        SyncScheduler.schedulePeriodic(this)
    }

    private fun isMainProcess(): Boolean = Application.getProcessName() == packageName
}
