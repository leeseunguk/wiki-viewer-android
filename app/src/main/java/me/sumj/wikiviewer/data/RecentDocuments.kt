package me.sumj.wikiviewer.data

import java.time.Instant

/** Show each current note once, using its newest addition or modification. */
internal fun selectRecentDocuments(
    commits: List<CommitResponse>,
    tree: List<TreeEntry>,
): List<RecentDocument> {
    val paths = tree.filter { it.type == "blob" && it.path.endsWith(".md", ignoreCase = true) }
        .mapTo(hashSetOf()) { it.path }
    return commits.flatMap { commit ->
        val changedAt = Instant.parse(commit.commit?.committer?.date ?: commit.created
            ?: error("Commit has no timestamp"))
        commit.files.mapNotNull { file ->
            if (file.filename !in paths) return@mapNotNull null
            val change = when (file.status) {
                "added" -> RecentChange.ADDED
                "modified" -> RecentChange.MODIFIED
                else -> return@mapNotNull null
            }
            RecentDocument(file.filename, changedAt.toString(), change) to changedAt
        }
    }.sortedWith(compareByDescending<Pair<RecentDocument, Instant>> { it.second }.thenBy { it.first.path })
        .distinctBy { it.first.path }
        .take(30)
        .map { it.first }
}
