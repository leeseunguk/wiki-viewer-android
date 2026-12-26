package me.sumj.wikiviewer.ui

import me.sumj.wikiviewer.data.TreeEntry

data class FolderTreeItem(val path: String, val directory: Boolean) {
    val name: String get() = path.substringAfterLast('/')
    val depth: Int get() = path.count { it == '/' }
    val markdown: Boolean get() = !directory && name.endsWith(".md", ignoreCase = true)
}

fun folderAncestors(path: String): Set<String> {
    val ancestors = linkedSetOf<String>()
    var parent = path.substringBeforeLast('/', "")
    while (parent.isNotEmpty()) {
        ancestors.add(parent)
        parent = parent.substringBeforeLast('/', "")
    }
    return ancestors
}

fun buildFolderTree(entries: List<TreeEntry>): List<FolderTreeItem> {
    val paths = linkedMapOf<String, Boolean>()
    entries.forEach { entry ->
        if (entry.path.isNotEmpty()) {
            paths[entry.path] = paths[entry.path] == true || entry.type == "tree"
            folderAncestors(entry.path).forEach { paths[it] = true }
        }
    }
    val children = paths.map { (path, directory) -> FolderTreeItem(path, directory) }
        .groupBy { it.path.substringBeforeLast('/', "") }
        .mapValues { (_, items) ->
            items.sortedWith(compareByDescending<FolderTreeItem> { it.directory }
                .thenBy { it.name.lowercase(java.util.Locale.ROOT) }.thenBy { it.name })
        }
    val result = mutableListOf<FolderTreeItem>()
    val pending = ArrayDeque<FolderTreeItem>()
    children[""].orEmpty().asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val item = pending.removeLast()
        result.add(item)
        if (item.directory) children[item.path].orEmpty().asReversed().forEach(pending::addLast)
    }
    return result
}

fun visibleFolderTree(tree: List<FolderTreeItem>, expanded: Set<String>): List<FolderTreeItem> {
    val visible = mutableListOf<FolderTreeItem>()
    var collapsedDepth: Int? = null
    tree.forEach { item ->
        val hiddenBelow = collapsedDepth
        if (hiddenBelow == null || item.depth <= hiddenBelow) {
            collapsedDepth = null
            visible.add(item)
            if (item.directory && item.path !in expanded) collapsedDepth = item.depth
        }
    }
    return visible
}
