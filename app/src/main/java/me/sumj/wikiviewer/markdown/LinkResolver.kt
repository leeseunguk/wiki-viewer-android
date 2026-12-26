package me.sumj.wikiviewer.markdown

import java.text.Normalizer

class LinkResolver(paths: Collection<String>) {
    private val byKey: Map<String, String> = paths.associateBy { key(it) }
    private val keys: List<Pair<String, String>> = byKey.entries.map { it.key to it.value }

    fun resolveNote(target: String, fromPath: String?): String? =
        resolve(target, fromPath, preferAssets = false)

    fun resolveEmbed(target: String, fromPath: String?): String? =
        resolve(target, fromPath, preferAssets = true)

    private fun resolve(target: String, fromPath: String?, preferAssets: Boolean): String? {
        val cleaned = key(target).trim().removePrefix("./").trimStart('/')
        if (cleaned.isEmpty()) return null
        val candidates = if (cleaned.isMarkdownPath()) listOf(cleaned) else listOf(cleaned, "$cleaned.md")
        for (candidate in candidates) {
            find(candidate, fromPath?.let { key(it) }, preferAssets)?.let { return it }
        }
        return null
    }

    private fun find(candidate: String, from: String?, preferAssets: Boolean): String? {
        byKey[candidate]?.let { return it }
        val folder = from?.substringBeforeLast('/', "")
        if (folder != null) {
            val relative = normalizePath(if (folder.isEmpty()) candidate else "$folder/$candidate")
            if (relative != null) byKey[relative]?.let { return it }
        }
        val suffix = normalizePath(candidate) ?: return null
        val matches = keys.filter { (k, _) -> k == suffix || k.endsWith("/$suffix") }
        if (matches.isEmpty()) return null
        val fromDirs = folder?.split('/')?.filter { it.isNotEmpty() }.orEmpty()
        return matches.sortedWith(
            compareByDescending<Pair<String, String>> { preferAssets && isInAssets(it.first) }
                .thenByDescending { commonPrefix(fromDirs, it.first.split('/').dropLast(1)) }
                .thenBy { it.first.length }
                .thenBy { it.first },
        ).first().second
    }

    private fun isInAssets(key: String): Boolean = key.split('/').dropLast(1).any { it == "assets" }

    private fun commonPrefix(a: List<String>, b: List<String>): Int {
        var n = 0
        while (n < a.size && n < b.size && a[n] == b[n]) n++
        return n
    }

    private fun normalizePath(path: String): String? {
        val parts = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        return parts.joinToString("/").ifEmpty { null }
    }

    companion object {
        fun key(path: String): String = Normalizer.normalize(path, Normalizer.Form.NFC).lowercase()
    }
}
