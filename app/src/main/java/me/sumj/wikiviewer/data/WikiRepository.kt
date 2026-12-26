package me.sumj.wikiviewer.data

import android.content.Context
import android.util.Base64
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

class WikiRepository(context: Context, val settings: SettingsStore) {
    private val api = GiteaApi.create(settings)
    private val cache = FileCache(context, settings)
    private var entries: List<TreeEntry> = cache.tree().orEmpty()
    private val owner = GiteaApi.encode(settings.owner)
    private val repo = GiteaApi.encode(settings.repo)
    private val branch = settings.branch
    private var recentDocuments: List<RecentDocument>? = null
    private val mutex = Mutex()
    private val mutableRevision = MutableStateFlow(0L)
    val revision = mutableRevision.asStateFlow()

    suspend fun loadTree(forceRefresh: Boolean = false): TreeResult = withContext(Dispatchers.IO) { mutex.withLock {
        if (!forceRefresh && entries.isNotEmpty()) return@withLock TreeResult(entries, true)
        try {
            refreshTree()
            TreeResult(entries, false)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val cached = cache.tree()
            if ((e is IOException || e is HttpException && e.code() >= 500) && cached != null) {
                entries = cached
                TreeResult(cached, true)
            } else throw mapped(e)
        }
    } }
    private suspend fun refreshTree(): List<TreeEntry> {
        val all = mutableListOf<TreeEntry>()
        var page = 1
        do {
            val response = api.tree(owner, repo, GiteaApi.encode(branch), page = page++)
            all += response.tree
        } while (response.truncated)
        val current = all.distinctBy { it.path }
        cache.writeTree(current)
        entries = current
        recentDocuments = null
        mutableRevision.value++
        return current
    }

    /** Independent of loadTree; forceRefresh bypasses the last successful in-memory history. */
    suspend fun loadRecentDocuments(forceRefresh: Boolean = false): RecentDocumentsResult = withContext(Dispatchers.IO) { mutex.withLock {
        fun present(documents: List<RecentDocument>, tree: List<TreeEntry>): List<RecentDocument> {
            val paths = tree.filter { it.type == "blob" }.mapTo(hashSetOf()) { it.path }
            return documents.filter { it.path in paths }
        }
        if (!forceRefresh) recentDocuments?.let {
            return@withLock RecentDocumentsResult(present(it, entries), false, entries)
        }
        try {
            val currentTree = refreshTree()
            val commits = mutableListOf<CommitResponse>()
            for (page in 1..2) {
                val batch = api.commits(owner, repo, branch, page = page)
                commits += batch.take(50)
                if (batch.size < 50) break
            }
            val documents = selectRecentDocuments(commits, currentTree)
            cache.writeRecentDocuments(documents)
            recentDocuments = documents
            RecentDocumentsResult(documents, false, currentTree)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (e is IOException || e is HttpException && e.code() >= 500) {
                val cached = cache.recentDocuments()
                val tree = cache.tree()
                if (cached != null && tree != null) {
                    return@withLock RecentDocumentsResult(present(cached, tree), true, tree)
                }
            }
            throw mapped(e)
        }
    } }
    suspend fun checkConnection(): Int = withContext(Dispatchers.IO) {
        try { api.tree(owner, repo, GiteaApi.encode(branch)).tree.count { it.type == "blob" } }
        catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw mapped(e)
        }
    }
    suspend fun loadNote(path: String): String = loadNoteResult(path).text
    suspend fun loadNoteResult(path: String, forceRefresh: Boolean = false): NoteResult = withContext(Dispatchers.IO) { mutex.withLock {
        val result = obtain(path, false, forceRefresh)
        settings.rememberNote(path)
        NoteResult(result.file.readText(Charsets.UTF_8), result.offline)
    } }
    suspend fun imageFile(path: String): File = imageResult(path).file
    suspend fun imageResult(path: String): FileResult = withContext(Dispatchers.IO) {
        mutex.withLock { obtain(path, true, false) }
    }
    private suspend fun obtain(path: String, binary: Boolean, forceRefresh: Boolean): FileResult {
        val file = cache.file(path)
        val sha = entries.firstOrNull { it.path == path }?.sha
        if (!forceRefresh && file.exists() && sha != null && cache.sha(path) == sha) return FileResult(file, false)
        try {
            if (binary) {
                try {
                    return FileResult(api.raw(owner, repo, GiteaApi.encode(path), branch).use {
                        cache.write(path, sha.orEmpty(), it.byteStream())
                    }, false)
                } catch (e: HttpException) { if (e.code() != 404 && e.code() != 405) throw e }
            }
            val content = api.contents(owner, repo, GiteaApi.encode(path), branch)
            val bytes = Base64.decode(content.content.replace("\n", "").replace("\r", ""), Base64.DEFAULT)
            return FileResult(cache.write(path, content.sha, bytes.inputStream()), false)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (file.exists() && (e is IOException || e is HttpException && e.code() >= 500)) return FileResult(file, true)
            throw mapped(e)
        }
    }
    fun clearCache() { cache.clear(); entries = emptyList(); recentDocuments = null }
    private fun mapped(error: Exception): WikiException = when (error) {
        is HttpException -> WikiException(when (error.code()) {
            401, 403 -> "토큰을 확인하세요 (HTTP ${error.code()})"
            404 -> "파일이 없습니다 (HTTP 404)"
            else -> "서버 오류 (HTTP ${error.code()})"
        })
        is IOException -> WikiException("오프라인입니다. 저장된 캐시가 없습니다")
        else -> WikiException("데이터를 읽을 수 없습니다")
    }
}
