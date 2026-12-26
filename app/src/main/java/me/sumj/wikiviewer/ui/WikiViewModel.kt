package me.sumj.wikiviewer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.sumj.wikiviewer.data.SettingsStore
import me.sumj.wikiviewer.data.RecentDocument
import me.sumj.wikiviewer.data.TreeEntry
import me.sumj.wikiviewer.data.WikiRepository

data class BrowserState(
    val entries: List<TreeEntry> = emptyList(),
    val loading: Boolean = false,
    val offline: Boolean = false,
    val error: String? = null,
    val lastNote: String? = null,
    val status: String? = null,
)
data class NoteState(val path: String = "", val text: String = "", val loading: Boolean = false,
    val error: String? = null, val offline: Boolean = false, val status: String? = null)
data class RecentState(
    val documents: List<RecentDocument> = emptyList(),
    val loading: Boolean = false,
    val offline: Boolean = false,
    val error: String? = null,
    val status: String? = null,
)

class WikiViewModel(application: Application) : AndroidViewModel(application) {
    val settings = SettingsStore(application)
    var repository = WikiRepository(application, settings)
        private set
    private val mutableBrowser = MutableStateFlow(BrowserState(lastNote = settings.lastNote))
    val browser = mutableBrowser.asStateFlow()
    private val mutableNote = MutableStateFlow(NoteState())
    val note = mutableNote.asStateFlow()
    private val mutableRecent = MutableStateFlow(RecentState())
    val recent = mutableRecent.asStateFlow()
    private var noteJob: kotlinx.coroutines.Job? = null
    private var treeJob: kotlinx.coroutines.Job? = null
    private var recentJob: kotlinx.coroutines.Job? = null

    init { if (settings.hasToken()) refresh() }

    fun refresh() {
        if (mutableBrowser.value.loading) return
        recentJob?.cancel()
        mutableRecent.value = mutableRecent.value.copy(loading = false)
        treeJob = viewModelScope.launch {
            mutableBrowser.value = mutableBrowser.value.copy(loading = true, error = null, status = "새로고침 중")
            try {
                val result = repository.loadTree(true)
                mutableBrowser.value = mutableBrowser.value.copy(entries = result.entries, offline = result.offline)
                val path = mutableNote.value.path
                if (path.isNotEmpty()) loadNote(path, true, result.offline).join()
                val failed = mutableNote.value.error
                val offline = result.offline || (path.isNotEmpty() && mutableNote.value.offline)
                mutableBrowser.value = mutableBrowser.value.copy(loading = false, offline = offline,
                    error = failed, lastNote = settings.lastNote,
                    status = if (offline || failed != null) null else "새로고침 완료")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableBrowser.value = mutableBrowser.value.copy(loading = false, error = e.message, status = null)
            }
        }
    }
    fun openNote(path: String) {
        loadNote(path)
    }
    private fun loadNote(path: String, forceRefresh: Boolean = false, treeOffline: Boolean = false): kotlinx.coroutines.Job {
        noteJob?.cancel()
        val job = viewModelScope.launch {
            val previous = mutableNote.value.takeIf { it.path == path } ?: NoteState(path = path)
            mutableNote.value = previous.copy(loading = true, error = null, status = null)
            try {
                val result = repository.loadNoteResult(path, forceRefresh)
                val offline = treeOffline || result.offline
                mutableNote.value = NoteState(path = path, text = result.text, offline = offline,
                    status = if (forceRefresh && !offline) "새로고침 완료" else null)
                mutableBrowser.value = mutableBrowser.value.copy(lastNote = settings.lastNote)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableNote.value = previous.copy(loading = false, error = e.message, status = null)
            }
        }
        noteJob = job
        return job
    }
    fun loadRecent(forceRefresh: Boolean = false) {
        if (mutableRecent.value.loading) return
        treeJob?.cancel()
        mutableBrowser.value = mutableBrowser.value.copy(loading = false, status = null)
        recentJob = viewModelScope.launch {
            mutableRecent.value = mutableRecent.value.copy(loading = true, error = null, status = null)
            try {
                val result = repository.loadRecentDocuments(forceRefresh)
                mutableRecent.value = RecentState(result.documents, loading = true, offline = result.offline)
                mutableBrowser.value = mutableBrowser.value.copy(
                    entries = result.entries, offline = result.offline, error = null,
                )
                val path = mutableNote.value.path
                if (forceRefresh && path.isNotEmpty()) loadNote(path, true, result.offline).join()
                val noteFailed = forceRefresh && path.isNotEmpty() && mutableNote.value.error != null
                val offline = result.offline || (forceRefresh && path.isNotEmpty() && mutableNote.value.offline)
                mutableRecent.value = mutableRecent.value.copy(loading = false, offline = offline,
                    error = if (noteFailed) mutableNote.value.error else null,
                    status = if (forceRefresh && !offline && !noteFailed) "새로고침 완료" else null)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableRecent.value = mutableRecent.value.copy(loading = false, error = e.message)
            }
        }
    }
    fun save(server: String, repo: String, branch: String, token: String) {
        settings.save(server, repo, branch, token)
        treeJob?.cancel()
        noteJob?.cancel()
        recentJob?.cancel()
        repository = WikiRepository(getApplication(), settings)
        mutableBrowser.value = BrowserState(lastNote = settings.lastNote)
        mutableRecent.value = RecentState()
        mutableNote.value = NoteState()
    }
    suspend fun checkConnection(): Int = repository.checkConnection()
    fun clearCache() {
        treeJob?.cancel()
        noteJob?.cancel()
        recentJob?.cancel()
        repository.clearCache()
        mutableBrowser.value = BrowserState(lastNote = settings.lastNote)
        mutableRecent.value = RecentState()
        mutableNote.value = NoteState()
    }
}
