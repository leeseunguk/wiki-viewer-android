package me.sumj.wikiviewer.ui

import me.sumj.wikiviewer.data.TreeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTreeTest {
    private fun file(path: String) = TreeEntry(path, "blob", "sha")
    private fun directory(path: String) = TreeEntry(path, "tree", "sha")

    @Test
    fun infersNestedAncestorsAndDeduplicatesExplicitDirectoriesAndFiles() {
        val entries = listOf(
            file("notes/nested/one.md"), directory("notes"), directory("notes/nested"),
            file("notes/nested/one.md"), directory("empty"), directory(""), file(""),
        )
        val tree = buildFolderTree(entries)
        assertEquals(listOf("empty", "notes", "notes/nested", "notes/nested/one.md"), tree.map { it.path })
        assertEquals(listOf(0, 0, 1, 2), tree.map { it.depth })
        assertEquals(listOf(true, true, true, false), tree.map { it.directory })
        assertEquals(tree, buildFolderTree(entries.reversed()))
    }

    @Test
    fun onlyExpandedAncestorsExposeDescendantsAndCollapsePreservesSiblingVisibility() {
        val tree = buildFolderTree(listOf(
            file("a/nested/one.md"), file("a/two.md"), file("b/three.md"), file("root.md"),
        ))
        assertEquals(listOf("a", "b", "root.md"), visibleFolderTree(tree, emptySet()).map { it.path })
        assertEquals(
            listOf("a", "a/nested", "a/two.md", "b", "root.md"),
            visibleFolderTree(tree, setOf("a")).map { it.path },
        )
        assertEquals(
            listOf("a", "a/nested", "a/nested/one.md", "a/two.md", "b", "b/three.md", "root.md"),
            visibleFolderTree(tree, setOf("a", "a/nested", "b")).map { it.path },
        )
        assertEquals(
            listOf("a", "b", "b/three.md", "root.md"),
            visibleFolderTree(tree, setOf("a/nested", "b")).map { it.path },
        )
    }

    @Test
    fun sortsFoldersFirstThenNamesWithDeterministicCaseTiesAtEveryLevel() {
        val entries = listOf(
            file("z.md"), file("a.md"), file("A.md"), directory("z"),
            file("b/z.md"), file("b/a.md"), directory("b/Z"), directory("b/a"),
        )
        assertEquals(
            listOf("b", "b/a", "b/Z", "b/a.md", "b/z.md", "z", "A.md", "a.md", "z.md"),
            buildFolderTree(entries).map { it.path },
        )
        assertEquals(buildFolderTree(entries), buildFolderTree(entries.reversed()))
    }

    @Test
    fun koreanNamesAndMarkdownNamedFoldersKeepTheirTypes() {
        val tree = buildFolderTree(listOf(
            file("한글.md/노트.MD"), directory("한글.md"), file("가나다.md"), file("사진.png"),
        ))
        assertEquals(listOf("한글.md", "한글.md/노트.MD", "가나다.md", "사진.png"), tree.map { it.path })
        assertTrue(tree[0].directory)
        assertFalse(tree[0].markdown)
        assertTrue(tree[1].markdown)
        assertTrue(tree[2].markdown)
        assertFalse(tree[3].markdown)
    }

    @Test
    fun selectedNoteAncestorsRevealNoteWithoutExpandingUnrelatedFolders() {
        val tree = buildFolderTree(listOf(file("위키/하위/현재.md"), file("다른/노트.md")))
        val expanded = folderAncestors("위키/하위/현재.md")
        assertEquals(setOf("위키", "위키/하위"), expanded)
        assertEquals(
            listOf("다른", "위키", "위키/하위", "위키/하위/현재.md"),
            visibleFolderTree(tree, expanded).map { it.path },
        )
        assertTrue(folderAncestors("root.md").isEmpty())
        assertTrue(folderAncestors("").isEmpty())
    }

    @Test
    fun emptyEntriesHaveNoRows() {
        assertTrue(buildFolderTree(emptyList()).isEmpty())
        assertTrue(buildFolderTree(listOf(directory(""))).isEmpty())
        assertTrue(visibleFolderTree(emptyList(), setOf("missing")).isEmpty())
    }
}
