package me.sumj.wikiviewer.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import me.sumj.wikiviewer.data.FileCache
import me.sumj.wikiviewer.data.SettingsStore
import me.sumj.wikiviewer.data.TreeEntry
import me.sumj.wikiviewer.data.WikiRepository
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import java.util.Base64
import java.util.concurrent.TimeUnit

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], instrumentedPackages = ["androidx.security.crypto"],
    shadows = [RefreshTest.MasterKeyBuilderShadow::class, RefreshTest.SecretPreferencesShadow::class])
class RefreshTest {
    // Encryption is outside this regression; AndroidKeyStore is unavailable on the JVM.
    @Implements(value = MasterKey.Builder::class, isInAndroidSdk = false)
    class MasterKeyBuilderShadow {
        @Implementation fun build(): MasterKey = ReflectionHelpers.callConstructor(
            MasterKey::class.java,
            ReflectionHelpers.ClassParameter.from(String::class.java, "test-key"),
            ReflectionHelpers.ClassParameter.from(Any::class.java, null),
        )
    }

    @Implements(value = EncryptedSharedPreferences::class, isInAndroidSdk = false)
    class SecretPreferencesShadow {
        companion object {
            @JvmStatic @Implementation
            fun create(context: Context, name: String, key: MasterKey,
                keyScheme: EncryptedSharedPreferences.PrefKeyEncryptionScheme,
                valueScheme: EncryptedSharedPreferences.PrefValueEncryptionScheme,
            ): SharedPreferences = context.getSharedPreferences("test_secrets", Context.MODE_PRIVATE)
        }
    }

    private lateinit var app: Application
    private lateinit var server: MockWebServer

    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = RuntimeEnvironment.getApplication()
        app.cacheDir.deleteRecursively()
        server = MockWebServer()
        server.start()
        app.getSharedPreferences("wiki_settings", Context.MODE_PRIVATE).edit()
            .clear().putString("server", server.url("/").toString()).commit()
    }

    @After fun cleanup() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun tree(sha: String) = MockResponse().setBody(
        """{"tree":[{"path":"note.md","type":"blob","sha":"$sha"}]}""")

    private fun note(text: String, sha: String) = MockResponse().setBody(
        """{"content":"${Base64.getEncoder().encodeToString(text.toByteArray())}","sha":"$sha"}""")

    @Test fun refreshReloadsTheOpenReader() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(tree("old"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading && it.entries.isNotEmpty() } }
        server.enqueue(note("old text", "old"))
        model.openNote("note.md")
        withTimeout(10_000) { model.note.first { !it.loading && it.text == "old text" } }
        server.enqueue(tree("new"))
        server.enqueue(note("new text", "new"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading } }
        assertEquals("new text", model.note.value.text)
        assertEquals("새로고침 완료", model.note.value.status)
    }

    @Test fun contentsResponseShaIsStoredInsteadOfOldTreeSha() = runBlocking {
        val settings = SettingsStore(app)
        val cache = FileCache(app, settings)
        cache.writeTree(listOf(TreeEntry("note.md", "blob", "old")))
        val repository = WikiRepository(app, settings)
        server.enqueue(note("new text", "new"))
        assertEquals("new text", repository.loadNote("note.md"))
        assertEquals("new", cache.sha("note.md"))
    }

    @Test fun failedReaderRefreshKeepsReadableTextAndReportsFallback() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(tree("old"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading && it.entries.isNotEmpty() } }
        server.enqueue(note("saved text", "old"))
        model.openNote("note.md")
        withTimeout(10_000) { model.note.first { !it.loading && it.text == "saved text" } }
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(503))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading } }
        assertEquals("saved text", model.note.value.text)
        assertTrue(model.browser.value.offline)
        assertTrue(model.note.value.offline)
        assertEquals(null, model.note.value.status)
    }

    @Test fun readerRefreshBypassesAnUnchangedTreeSnapshot() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(tree("old"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading && it.entries.isNotEmpty() } }
        server.enqueue(note("old text", "old"))
        model.openNote("note.md")
        withTimeout(10_000) { model.note.first { !it.loading && it.text == "old text" } }
        server.enqueue(tree("old"))
        server.enqueue(note("changed after snapshot", "new"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading } }
        assertEquals("changed after snapshot", model.note.value.text)
    }

    @Test fun imageFileChangesAfterTreeRefresh() = runBlocking {
        val repository = WikiRepository(app, SettingsStore(app))
        server.enqueue(tree("old"))
        repository.loadTree(true)
        server.enqueue(MockResponse().setBody("old image"))
        assertEquals("old image", repository.imageFile("note.md").readText())
        server.enqueue(tree("new"))
        repository.loadTree(true)
        server.enqueue(MockResponse().setBody("new image"))
        assertEquals("new image", repository.imageFile("note.md").readText())
        assertEquals(2L, repository.revision.value)
    }

    @Test fun unchangedReaderRefreshStillReportsCompletion() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(tree("same"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading && it.entries.isNotEmpty() } }
        server.enqueue(note("same text", "same"))
        model.openNote("note.md")
        withTimeout(10_000) { model.note.first { !it.loading && it.text == "same text" } }
        server.enqueue(tree("same"))
        server.enqueue(note("same text", "same"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading } }
        assertEquals("same text", model.note.value.text)
        assertEquals("새로고침 완료", model.browser.value.status)
    }

    @Test fun readerHttpErrorKeepsPreviousTextAndDoesNotClaimCompletion() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(tree("old"))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading && it.entries.isNotEmpty() } }
        server.enqueue(note("saved text", "old"))
        model.openNote("note.md")
        withTimeout(10_000) { model.note.first { !it.loading && it.text == "saved text" } }
        server.enqueue(tree("new"))
        server.enqueue(MockResponse().setResponseCode(404))
        model.refresh()
        withTimeout(10_000) { model.browser.first { !it.loading } }
        assertEquals("saved text", model.note.value.text)
        assertTrue(model.note.value.error!!.contains("404"))
        assertEquals(null, model.browser.value.status)
    }

    @Test fun recentRefreshCancelsOlderTreeRequestWithoutPublishingItsResult() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        model.refresh()
        assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
        server.enqueue(tree("latest"))
        server.enqueue(MockResponse().setBody("[]"))
        model.loadRecent(true)
        withTimeout(10_000) { model.recent.first { !it.loading } }
        assertEquals("latest", model.browser.value.entries.single().sha)
        assertEquals(false, model.browser.value.loading)
        assertEquals(null, model.recent.value.error)
    }

    @Test fun navigationCancelsOlderNoteWithoutReplacingTheNewReader() = runBlocking {
        val model = WikiViewModel(app)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        model.openNote("old.md")
        assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
        server.enqueue(note("new reader", "new"))
        model.openNote("new.md")
        withTimeout(10_000) { model.note.first { !it.loading } }
        assertEquals("new.md", model.note.value.path)
        assertEquals("new reader", model.note.value.text)
    }

    @Test fun treeRefreshInvalidatesPreviouslyLoadedRecentDocuments() = runBlocking {
        val repository = WikiRepository(app, SettingsStore(app))
        server.enqueue(tree("old"))
        server.enqueue(MockResponse().setBody(
            """[{"files":[{"filename":"note.md","status":"added"}],"commit":{"committer":{"date":"2026-11-28T00:00:00Z"}}}]"""))
        assertEquals("2026-11-28T00:00:00Z", repository.loadRecentDocuments().documents.single().changedAt)
        server.enqueue(tree("new"))
        repository.loadTree(true)
        server.enqueue(tree("new"))
        server.enqueue(MockResponse().setBody(
            """[{"files":[{"filename":"note.md","status":"added"}],"commit":{"committer":{"date":"2026-12-01T00:00:00Z"}}}]"""))
        assertEquals("2026-12-01T00:00:00Z", repository.loadRecentDocuments().documents.single().changedAt)
    }
}
