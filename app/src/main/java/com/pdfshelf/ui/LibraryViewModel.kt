package com.pdfshelf.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfshelf.Graph
import com.pdfshelf.data.LibrarySettings
import com.pdfshelf.data.PdfEntity
import com.pdfshelf.data.SortKey
import com.pdfshelf.data.SyncOutcome
import com.pdfshelf.data.ViewMode
import com.pdfshelf.scan.DocumentAccess
import com.pdfshelf.util.formatCount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = Graph.repository
    private val prefs = Graph.prefs
    private val thumbnails = Graph.thumbnails

    private val query = MutableStateFlow("")
    val searchQuery: StateFlow<String> = query.asStateFlow()

    private val folder = MutableStateFlow<String?>(null)
    val folderFilter: StateFlow<String?> = folder.asStateFlow()

    val settings: StateFlow<LibrarySettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibrarySettings())

    /** null until the stored flag has been read, so setup never flashes on a returning user. */
    val setupComplete: StateFlow<Boolean?> = prefs.setupComplete
        .map { it as Boolean? }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val folders: StateFlow<List<String>> = repository.folders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val items: StateFlow<List<PdfEntity>> =
        combine(settings.map { it.sortKey }, query, folder) { sort, term, dir ->
            Triple(sort, term, dir)
        }
            .flatMapLatest { (sort, term, dir) -> repository.library(sort, term, dir) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _accessGranted = MutableStateFlow(DocumentAccess.hasFolders(application))
    val accessGranted: StateFlow<Boolean> = _accessGranted.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    init {
        viewModelScope.launch {
            // A folder filter that no longer exists would show an empty shelf forever.
            folders.collect { known ->
                val active = folder.value
                if (active != null && known.isNotEmpty() && active !in known) folder.value = null
            }
        }
        refresh(force = false, announce = false)
    }

    fun refresh(force: Boolean = false, announce: Boolean = true) {
        viewModelScope.launch {
            _accessGranted.value = DocumentAccess.hasFolders(getApplication())

            _syncing.value = true
            try {
                // Run even with no grants: the repository retires rows from removed folders
                // and from the old all-files indexer, which would otherwise stay on screen.
                val outcome = repository.refresh(force)
                if (announce && outcome is SyncOutcome.Synced && outcome.added > 0) {
                    _notice.value = formatCount(outcome.added, "new PDF") + " found"
                }
            } catch (_: SecurityException) {
                _accessGranted.value = false
            } finally {
                _syncing.value = false
            }
        }
    }

    fun onSearchChange(value: String) {
        query.value = value
    }

    fun clearSearch() {
        query.value = ""
    }

    fun setFolderFilter(folderHint: String?) {
        folder.value = folderHint
    }

    /** Revokes one folder grant; the forced refresh tombstones the rows it indexed. */
    fun removeFolder(name: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            DocumentAccess.foldersDetailed(context)
                .firstOrNull { it.name == name }
                ?.let { DocumentAccess.remove(context, it.uri) }
            if (folder.value == name) folder.value = null
            refresh(force = true, announce = false)
        }
    }

    fun setSortKey(key: SortKey) {
        viewModelScope.launch { prefs.setSortKey(key) }
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { prefs.setViewMode(mode) }
    }

    fun setFavorite(uris: Collection<String>, favorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(uris, favorite) }
    }

    fun delete(uris: Collection<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = repository.delete(uris)
            _notice.value = when {
                result.failed == 0 -> formatCount(result.deleted, "document") + " deleted"
                result.deleted == 0 -> "Could not delete those files"
                else -> "${result.deleted} deleted · ${result.failed} could not be removed"
            }
        }
    }

    fun requestThumbnail(item: PdfEntity) {
        if (item.thumbPath != null) return
        viewModelScope.launch { thumbnails.ensure(item) }
    }

    fun registerExternalDocument(uri: android.net.Uri, displayName: String) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            var size = 0L
            runCatching {
                resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            size = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
            if (size <= 0L) {
                runCatching {
                    resolver.openFileDescriptor(uri, "r")?.use { size = it.statSize }
                }
            }
            val entity = repository.registerExternalDocument(
                uri = uri.toString(),
                displayName = displayName,
                sizeBytes = size.coerceAtLeast(0L),
            )
            thumbnails.ensure(entity)
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }

    /** "Continue" or "Skip" on the first-run folder screen. */
    fun completeSetup() {
        viewModelScope.launch {
            prefs.markSetupComplete()
            refresh(force = true, announce = false)
        }
    }
}
