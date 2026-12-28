package me.sumj.wikiviewer.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ImageSaveViewModel : ViewModel() {
    private val session = ImageSaveSession()
    var busy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<SaveOutcome?>(null)
        private set
    var launchName by mutableStateOf<String?>(null)
        private set
    private var snapshot: File? = null
    private var createdUri: Uri? = null
    private var resolver: ContentResolver? = null
    private var job: Job? = null

    fun requestSave(source: File, displayName: String, mimeType: String, directory: File) {
        if (!session.tryStart()) return
        busy = true
        outcome = null
        launchName = null
        job = viewModelScope.launch {
            val copy = withContext(Dispatchers.IO) { snapshotOriginal(source, directory) }
            if (copy == null) {
                session.finish()
                busy = false
                outcome = SaveOutcome.Failed()
                return@launch
            }
            snapshot = copy
            session.arm(copy.path, displayName, mimeType)
            launchName = displayName
        }
    }

    fun onPickerLaunch(launch: () -> Unit) {
        if (launchSavePicker(launch)) {
            launchName = null
            return
        }
        outcome = abandonPendingSave(session, snapshot)
        snapshot = null
        busy = false
        launchName = null
    }

    fun onPickerResult(uri: Uri?, resolver: ContentResolver) {
        val pending = session.pending
        if (uri == null) {
            cleanupSnapshot()
            cancelledSave(pending)?.let { outcome = it }
            return
        }
        if (pending == null || job?.isActive == true) return
        this.resolver = resolver
        createdUri = uri
        job = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    saveOriginalFile(
                        File(pending.sourcePath),
                        openOutput = { resolver.openOutputStream(uri) },
                        deleteCreated = { deleteCreatedDocument(resolver, uri) },
                    )
                }
                createdUri = null
                outcome = result
            } catch (e: CancellationException) {
                abandonCreated()
                throw e
            } finally {
                cleanupSnapshot()
            }
        }
    }

    fun consumeOutcome() {
        outcome = null
    }

    private fun cleanupSnapshot() {
        session.finish()
        busy = false
        launchName = null
        snapshot?.delete()
        snapshot = null
    }

    private fun abandonCreated() {
        val uri = createdUri ?: return
        val contentResolver = resolver ?: return
        createdUri = null
        deleteCreatedDocument(contentResolver, uri)
    }

    override fun onCleared() {
        job?.cancel()
        snapshot?.delete()
        abandonCreated()
    }
}
