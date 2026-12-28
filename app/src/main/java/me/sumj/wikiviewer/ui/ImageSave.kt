package me.sumj.wikiviewer.ui

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import me.sumj.wikiviewer.markdown.fileExtension

internal const val SAVE_FAILED = "저장하지 못했습니다"

internal fun imageMimeType(path: String): String = when (path.fileExtension()) {
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "bmp" -> "image/bmp"
    "svg" -> "image/svg+xml"
    else -> "application/octet-stream"
}

internal fun imageDisplayName(path: String): String {
    val name = path.substringAfterLast('/').substringAfterLast('\\').trim()
    return name.ifEmpty { "image" }
}

internal sealed interface SaveOutcome {
    data object Success : SaveOutcome
    data object Cancelled : SaveOutcome
    data class Failed(val message: String = SAVE_FAILED) : SaveOutcome
}

internal data class PendingSave(val sourcePath: String, val displayName: String, val mimeType: String)

internal class ImageSaveSession {
    var pending: PendingSave? = null
        private set
    var busy: Boolean = false
        private set

    fun tryStart(): Boolean {
        if (busy) return false
        busy = true
        return true
    }

    fun arm(sourcePath: String, displayName: String, mimeType: String) {
        pending = PendingSave(sourcePath, displayName, mimeType)
    }

    fun finish() {
        pending = null
        busy = false
    }
}

/** A dismissed picker is neither a saved file nor an error. A result with no pending launch is ignored. */
internal fun cancelledSave(pending: PendingSave?): SaveOutcome? =
    if (pending != null) SaveOutcome.Cancelled else null

/** True when the system save dialog opened. A missing document provider is a failure, not a crash. */
internal fun launchSavePicker(launch: () -> Unit): Boolean = try {
    launch()
    true
} catch (_: ActivityNotFoundException) {
    false
}

internal fun abandonPendingSave(session: ImageSaveSession, snapshot: File?): SaveOutcome {
    session.finish()
    snapshot?.delete()
    return SaveOutcome.Failed()
}

/** Copy the bytes captured at launch. Both streams are closed, including when output is null. */
internal fun copyOriginalBytes(source: InputStream, output: OutputStream?): SaveOutcome {
    return try {
        source.use { input ->
            if (output == null) SaveOutcome.Failed()
            else {
                output.use { input.copyTo(it) }
                SaveOutcome.Success
            }
        }
    } catch (e: CancellationException) {
        closeQuietly(output)
        throw e
    } catch (_: Exception) {
        closeQuietly(output)
        SaveOutcome.Failed()
    }
}

private fun closeQuietly(closeable: java.io.Closeable?) {
    try {
        closeable?.close()
    } catch (_: Exception) {
        // The copy result is already decided.
    }
}

/** Opens the launched file and the selected document together. IO and a missing file are failures. */
internal fun saveOriginalFile(
    source: File,
    openOutput: () -> OutputStream?,
    deleteCreated: () -> Unit,
): SaveOutcome {
    val outcome = try {
        if (!source.isFile) SaveOutcome.Failed()
        else {
            val input = try {
                source.inputStream()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (input == null) SaveOutcome.Failed()
            else {
                val output = try {
                    openOutput()
                } catch (e: CancellationException) {
                    closeQuietly(input)
                    throw e
                } catch (_: Exception) {
                    closeQuietly(input)
                    null
                }
                copyOriginalBytes(input, output)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SaveOutcome.Failed()
    }
    return finishSave(outcome, deleteCreated)
}

internal fun finishSave(outcome: SaveOutcome, deleteCreated: () -> Unit): SaveOutcome {
    if (outcome is SaveOutcome.Failed) {
        try {
            deleteCreated()
        } catch (_: Exception) {
            // Cleanup is best-effort. The failure result still stands.
        }
    }
    return outcome
}

internal fun snapshotOriginal(source: File, directory: File): File? {
    if (!source.isFile) return null
    if (!directory.isDirectory && !directory.mkdirs()) return null
    val target = File(directory, "save-${System.nanoTime()}")
    return try {
        source.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        if (!target.isFile || target.length() != source.length()) {
            target.delete()
            null
        } else {
            target
        }
    } catch (e: CancellationException) {
        target.delete()
        throw e
    } catch (_: Exception) {
        target.delete()
        null
    }
}

internal fun deleteCreatedDocument(resolver: ContentResolver, uri: Uri) {
    try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (_: Exception) {
        // Some providers reject deletion. The visible result is still the copy failure.
    }
}
