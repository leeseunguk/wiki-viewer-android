package me.sumj.wikiviewer.data

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

class FileCache(context: Context, settings: SettingsStore) {
    private val base = File(context.cacheDir, "wiki")
    private val root = safe(base, "${settings.owner}/${settings.repo}/${settings.branch}")

    private fun safe(base: File, path: String): File {
        require(!path.startsWith('/') && '\\' !in path && path.split('/').none { it == ".." || it == "." || it.isEmpty() }) {
            "잘못된 파일 경로입니다"
        }
        val file = File(base, path).canonicalFile
        require(file.path.startsWith(base.canonicalPath + File.separator)) { "잘못된 파일 경로입니다" }
        return file
    }
    private fun atomic(file: File, write: (File) -> Unit) {
        file.parentFile!!.mkdirs()
        val temp = File.createTempFile(".wiki-", ".tmp", file.parentFile)
        try {
            write(temp)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally { temp.delete() }
    }
    fun tree(): List<TreeEntry>? {
        val file = File(root, "tree.json")
        if (!file.exists()) return null
        return try { GiteaApi.json.decodeFromString<List<TreeEntry>>(file.readText()) }
        catch (_: kotlinx.serialization.SerializationException) { null }
    }
    fun writeTree(entries: List<TreeEntry>) = atomic(File(root, "tree.json")) {
        it.writeText(GiteaApi.json.encodeToString(entries))
    }
    fun recentDocuments(): List<RecentDocument>? {
        val file = File(root, "recent.json")
        if (!file.exists()) return null
        return try { GiteaApi.json.decodeFromString<List<RecentDocument>>(file.readText()) }
        catch (_: kotlinx.serialization.SerializationException) { null }
    }
    fun writeRecentDocuments(documents: List<RecentDocument>) = atomic(File(root, "recent.json")) {
        it.writeText(GiteaApi.json.encodeToString(documents))
    }
    // A subdirectory separates repository files from metadata such as tree.json.
    fun file(path: String): File = safe(File(root, "files"), path)
    fun sha(path: String): String? = File(file(path).path + ".sha").takeIf { it.exists() }?.readText()
    fun write(path: String, sha: String, source: InputStream): File {
        val target = file(path)
        atomic(target) { temp -> source.use { input -> temp.outputStream().use { input.copyTo(it) } } }
        atomic(File(target.path + ".sha")) { it.writeText(sha) }
        return target
    }
    fun clear() { base.deleteRecursively() }
}
