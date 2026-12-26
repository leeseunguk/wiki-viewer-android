package me.sumj.wikiviewer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentDocumentsTest {
    private fun tree(vararg paths: String) = paths.map { TreeEntry(it, "blob", "sha") }
    private fun commit(date: String, vararg files: Pair<String, String>) = CommitResponse(
        files = files.map { CommitFile(it.first, it.second) },
        commit = CommitDetails(CommitUser(date)),
    )

    @Test
    fun onlyAddedOrModifiedMarkdownStillPresentAsFilesIsIncluded() {
        val date = "2026-11-20T10:00:00Z"
        val commits = listOf(commit(date,
            "Added.MD" to "added", "modified.md" to "modified",
            "deleted.md" to "removed", "absent.md" to "modified",
            "image.png" to "added", "folder.md" to "added",
        ))
        val current = tree("Added.MD", "modified.md", "deleted.md", "image.png") +
            TreeEntry("folder.md", "tree", "sha")
        assertEquals(
            listOf(RecentDocument("Added.MD", date), RecentDocument("modified.md", date, RecentChange.MODIFIED)),
            selectRecentDocuments(commits, current),
        )
    }

    @Test
    fun latestChangeWinsAndLaterModificationUpdatesDateAndKind() {
        val commits = listOf(
            commit("2026-11-26T00:00:00Z", "again.md" to "modified"),
            commit("2026-11-20T00:00:00Z", "again.md" to "added"),
            commit("2026-11-21T00:00:00Z", "again.md" to "deleted"),
            commit("2026-11-25T00:00:00Z", "again.md" to "added"),
        )
        assertEquals(
            listOf(RecentDocument("again.md", "2026-11-26T00:00:00Z", RecentChange.MODIFIED)),
            selectRecentDocuments(commits, tree("again.md")),
        )
    }

    @Test
    fun existingOfflineCacheStillDecodesAsAdditionHistory() {
        val date = "2026-11-25T00:00:00Z"
        val legacy = """[{"path":"note.md","addedAt":"$date"}]"""
        assertEquals(listOf(RecentDocument("note.md", date)), GiteaApi.json.decodeFromString<List<RecentDocument>>(legacy))
    }

    @Test
    fun sortsByInstantThenPathWithDifferentTimestampOffsets() {
        val commits = listOf(
            commit("2026-11-25T12:00:00+02:00", "z.md" to "added", "a.md" to "added"),
            commit("2026-11-25T10:30:00Z", "new.md" to "added"),
            commit("2026-11-25T09:59:59Z", "old.md" to "added"),
        )
        assertEquals(
            listOf("new.md", "a.md", "z.md", "old.md"),
            selectRecentDocuments(commits, tree("a.md", "z.md", "new.md", "old.md")).map { it.path },
        )
    }

    @Test
    fun usesCreatedWhenCommitterDateIsUnavailable() {
        val commit = CommitResponse(
            files = listOf(CommitFile("note.md", "added")),
            created = "2026-11-25T12:00:00+02:00",
        )
        assertEquals(
            listOf(RecentDocument("note.md", "2026-11-25T10:00:00Z")),
            selectRecentDocuments(listOf(commit), tree("note.md")),
        )
    }

    @Test
    fun committerDateTakesPrecedenceOverCreated() {
        val commit = commit("2026-11-25T10:00:00Z", "note.md" to "added")
            .copy(created = "2026-11-26T10:00:00Z")
        assertEquals(
            "2026-11-25T10:00:00Z",
            selectRecentDocuments(listOf(commit), tree("note.md")).single().changedAt,
        )
    }

    @Test
    fun boundsAfterDeduplicationAndSorting() {
        val paths = (0..39).map { "note${it.toString().padStart(2, '0')}.md" }
        val files = paths.reversed().map { it to "added" }.toTypedArray()
        val commits = listOf(
            commit("2026-11-25T10:00:00Z", *files),
            commit("2026-11-24T10:00:00Z", *files),
        )
        assertEquals(
            paths.take(30),
            selectRecentDocuments(commits, tree(*paths.toTypedArray())).map { it.path },
        )
    }

    @Test
    fun mergeCommitDoesNotHideOrRedateRealChanges() {
        val merged = (0..39).map { "merged${it.toString().padStart(2, '0')}.md" }
        val json = """[
            {"created":"2026-12-26T02:34:14Z","parents":[{"sha":"a"},{"sha":"b"}],
             "files":[${merged.joinToString { "{\"filename\":\"$it\",\"status\":\"added\"}" }}]},
            {"created":"2026-12-26T02:32:50Z","parents":[{"sha":"c"}],
             "files":[{"filename":"new.md","status":"added"}]},
            {"created":"2026-12-24T12:41:54Z","parents":[{"sha":"d"}],
             "files":[{"filename":"merged00.md","status":"added"}]}
        ]"""
        assertEquals(
            listOf(
                RecentDocument("new.md", "2026-12-26T02:32:50Z"),
                RecentDocument("merged00.md", "2026-12-24T12:41:54Z"),
            ),
            selectRecentDocuments(
                GiteaApi.json.decodeFromString<List<CommitResponse>>(json),
                tree("new.md", *merged.toTypedArray()),
            ),
        )
    }

    @Test
    fun emptyHistoryOrTreeHasNoRecentDocuments() {
        assertEquals(emptyList<RecentDocument>(), selectRecentDocuments(emptyList(), tree("note.md")))
        assertEquals(emptyList<RecentDocument>(), selectRecentDocuments(
            listOf(commit("2026-11-25T10:00:00Z", "note.md" to "added")), emptyList(),
        ))
    }

    @Test(expected = java.time.format.DateTimeParseException::class)
    fun malformedTimestampIsRejectedRatherThanAssignedAnInventedDate() {
        selectRecentDocuments(
            listOf(commit("not-a-date", "note.md" to "added")), tree("note.md"),
        )
    }

    @Test(expected = IllegalStateException::class)
    fun missingTimestampIsRejectedRatherThanAssignedAnInventedDate() {
        selectRecentDocuments(
            listOf(CommitResponse(files = listOf(CommitFile("note.md", "added")))), tree("note.md"),
        )
    }
}
