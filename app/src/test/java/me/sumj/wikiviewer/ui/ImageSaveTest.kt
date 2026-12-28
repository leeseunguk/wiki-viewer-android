package me.sumj.wikiviewer.ui

import android.content.ActivityNotFoundException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSaveTest {
    @Test fun mimeUsesConcreteTypesAndDisplayNameKeepsTheOriginalBasename() {
        assertEquals("image/png", imageMimeType("폴더/사진.PNG"))
        assertEquals("image/jpeg", imageMimeType("a.jpg"))
        assertEquals("image/jpeg", imageMimeType("a.jpeg"))
        assertEquals("image/gif", imageMimeType("a.gif"))
        assertEquals("image/webp", imageMimeType("a.webp"))
        assertEquals("image/bmp", imageMimeType("a.bmp"))
        assertEquals("image/svg+xml", imageMimeType("a.svg"))
        assertNotEquals("*/*", imageMimeType("a.png"))
        assertEquals("아주 긴 한글 이름.gif", imageDisplayName("위키/아주 긴 한글 이름.gif"))
    }

    @Test fun duplicateSaveStartIsRejectedUntilTheFirstFinishes() {
        val session = ImageSaveSession()
        assertTrue(session.tryStart())
        assertFalse(session.tryStart())
        session.arm("/snap/a.gif", "사진.gif", "image/gif")
        assertEquals("/snap/a.gif", session.pending?.sourcePath)
        session.finish()
        assertNull(session.pending)
        assertTrue(session.tryStart())
    }

    @Test fun missingSaveDialogFailsAndDeletesTheSnapshot() {
        var launched = false
        assertTrue(launchSavePicker { launched = true })
        assertTrue(launched)
        val session = ImageSaveSession()
        assertTrue(session.tryStart())
        session.arm("/snap/a.gif", "a.gif", "image/gif")
        val snapshot = Files.createTempFile("snap", ".gif").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertFalse(launchSavePicker { throw ActivityNotFoundException("No activity found to handle Intent") })
        val outcome = abandonPendingSave(session, snapshot)
        assertTrue(outcome is SaveOutcome.Failed)
        assertEquals(SAVE_FAILED, (outcome as SaveOutcome.Failed).message)
        assertFalse(outcome.message.contains("Intent"))
        assertFalse(snapshot.exists())
        assertNull(session.pending)
        assertFalse(session.busy)
    }

    @Test fun pickerCancelIsNotSuccessOrFailure() {
        val pending = PendingSave("/snap/a.gif", "a.gif", "image/gif")
        assertEquals(SaveOutcome.Cancelled, cancelledSave(pending))
        assertNull(cancelledSave(null))
        assertFalse(cancelledSave(pending) is SaveOutcome.Success)
        assertFalse(cancelledSave(pending) is SaveOutcome.Failed)
    }

    @Test fun copyKeepsGifAndSvgBytesAndClosesANullOutput() {
        val gif = animatedGifFixture()
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"2\" height=\"2\"></svg>".toByteArray()
        for (bytes in listOf(gif, svg)) {
            val out = ByteArrayOutputStream()
            assertEquals(SaveOutcome.Success, copyOriginalBytes(ByteArrayInputStream(bytes), out))
            assertArrayEquals(bytes, out.toByteArray())
        }
        val source = TrackingInput(byteArrayOf(1, 2, 3))
        val failed = copyOriginalBytes(source, null)
        assertTrue(failed is SaveOutcome.Failed)
        assertEquals(SAVE_FAILED, (failed as SaveOutcome.Failed).message)
        assertTrue(source.closed)
    }

    @Test fun ioErrorIsFailureWithoutTheExceptionTextAndClosesTheOutput() {
        val output = object : OutputStream() {
            var closed = false
            override fun write(b: Int) { throw IOException("disk full at /secret") }
            override fun close() { closed = true }
        }
        val outcome = copyOriginalBytes(ByteArrayInputStream(byteArrayOf(1, 2)), output)
        assertTrue(outcome is SaveOutcome.Failed)
        assertEquals(SAVE_FAILED, (outcome as SaveOutcome.Failed).message)
        assertFalse(outcome.message.contains("secret"))
        assertTrue(output.closed)
    }

    @Test fun missingSourceFailsAndDeletesOnlyTheCreatedDocument() {
        var opened = false
        var deleted = false
        val outcome = saveOriginalFile(File("missing.gif"), { opened = true; null }, { deleted = true })
        assertTrue(outcome is SaveOutcome.Failed)
        assertFalse(opened)
        assertTrue(deleted)
        val file = Files.createTempFile("save", ".gif").toFile()
        file.writeBytes(byteArrayOf(9, 8, 7))
        val out = ByteArrayOutputStream()
        deleted = false
        assertEquals(SaveOutcome.Success, saveOriginalFile(file, { out }, { deleted = true }))
        assertFalse(deleted)
        assertArrayEquals(byteArrayOf(9, 8, 7), out.toByteArray())
    }

    @Test fun snapshotKeepsTheBytesSelectedAtLaunch() {
        val root = Files.createTempDirectory("save").toFile()
        val launched = File(root, "사진.gif").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val snapshot = snapshotOriginal(launched, File(root, "snaps"))
        assertNotEquals(null, snapshot)
        launched.writeBytes(byteArrayOf(9, 9, 9))
        val out = ByteArrayOutputStream()
        assertEquals(SaveOutcome.Success, copyOriginalBytes(snapshot!!.inputStream(), out))
        assertArrayEquals(byteArrayOf(1, 2, 3), out.toByteArray())
    }

    @Test fun memoryKeySeparatesRepositoryAbsolutePathAndRevision() {
        val base = imageMemoryKey("server\u0000owner\u0000repo\u0000main", "/cache/owner/repo/main/files/a.gif", 1, 10, 20, 64)
        assertNotEquals(base, imageMemoryKey("server\u0000owner\u0000other\u0000main", "/cache/owner/repo/main/files/a.gif", 1, 10, 20, 64))
        assertNotEquals(base, imageMemoryKey("server\u0000owner\u0000repo\u0000main", "/cache/owner/other/main/files/a.gif", 1, 10, 20, 64))
        assertNotEquals(base, imageMemoryKey("server\u0000owner\u0000repo\u0000main", "/cache/owner/repo/main/files/a.gif", 2, 10, 20, 64))
        assertNotEquals(base, imageMemoryKey("server\u0000owner\u0000repo\u0000main", "/cache/owner/repo/main/files/a.gif", 1, 11, 20, 64))
        assertEquals(base, imageMemoryKey("server\u0000owner\u0000repo\u0000main", "/cache/owner/repo/main/files/a.gif", 1, 10, 20, 64))
        assertNotEquals(
            repositoryCacheKey("https://wiki.example", "owner", "repo", "main"),
            repositoryCacheKey("https://wiki.example", "owner", "other", "main"),
        )
    }

    private class TrackingInput(private val bytes: ByteArray) : InputStream() {
        var closed = false
        private var index = 0
        override fun read(): Int = if (index >= bytes.size) -1 else bytes[index++].toInt() and 0xff
        override fun close() { closed = true }
    }
}
