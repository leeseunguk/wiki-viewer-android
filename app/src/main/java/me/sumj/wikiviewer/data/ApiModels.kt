package me.sumj.wikiviewer.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TreeEntry(val path: String, val type: String, val sha: String, val size: Long = 0)

@Serializable
data class TreeResponse(val tree: List<TreeEntry> = emptyList(), val truncated: Boolean = false)

@Serializable
data class ContentResponse(val content: String = "", val encoding: String = "base64", val sha: String = "")

@Serializable
data class CommitFile(val filename: String, val status: String)

@Serializable
data class CommitUser(val date: String? = null)

@Serializable
data class CommitDetails(val committer: CommitUser? = null)

@Serializable
data class CommitParent(val sha: String = "")

@Serializable
data class CommitResponse(
    val files: List<CommitFile> = emptyList(),
    val parents: List<CommitParent> = emptyList(),
    val commit: CommitDetails? = null,
    val created: String? = null,
)

@Serializable
enum class RecentChange { ADDED, MODIFIED }

@Serializable
data class RecentDocument(
    val path: String,
    // Keep the previous key so the app can still open its old offline cache.
    @SerialName("addedAt") val changedAt: String,
    val change: RecentChange = RecentChange.ADDED,
)

data class RecentDocumentsResult(
    val documents: List<RecentDocument>,
    val offline: Boolean,
    val entries: List<TreeEntry>,
)

data class TreeResult(val entries: List<TreeEntry>, val offline: Boolean)
data class NoteResult(val text: String, val offline: Boolean)
data class FileResult(val file: java.io.File, val offline: Boolean)
class WikiException(message: String) : Exception(message)
