package me.sumj.wikiviewer.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("wiki_settings", Context.MODE_PRIVATE)
    private val secrets = EncryptedSharedPreferences.create(
        context, "wiki_secrets",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    val server: String get() = prefs.getString("server", "https://gitea.sumj.synology.me")!!
    val owner: String get() = prefs.getString("owner", "lsu1080")!!
    val repo: String get() = prefs.getString("repo", "my-wiki")!!
    val branch: String get() = prefs.getString("branch", "main")!!
    val lastNote: String? get() = prefs.getString("last_note", null)

    fun hasToken(): Boolean = !secrets.getString("pat", null).isNullOrBlank()
    internal fun tokenProvider(): () -> String? = { secrets.getString("pat", null) }

    fun save(server: String, repository: String, branch: String, token: String) {
        require(server.startsWith("https://") && server.toHttpUrlOrNull() != null) {
            "HTTPS 서버 주소를 입력하세요"
        }
        val parts = repository.trim().split('/')
        require(parts.size == 2 && parts.all { it.isNotBlank() && it != "." && it != ".." }) {
            "저장소를 owner/repo 형식으로 입력하세요"
        }
        require(branch.isNotBlank()) { "브랜치를 입력하세요" }
        val changed = this.server != server.trimEnd('/') || owner != parts[0] || repo != parts[1] || this.branch != branch.trim()
        prefs.edit().putString("server", server.trimEnd('/')).putString("owner", parts[0])
            .putString("repo", parts[1]).putString("branch", branch.trim()).apply {
                if (changed) remove("last_note")
            }.apply()
        if (token.isNotBlank()) secrets.edit().putString("pat", token.trim()).apply()
    }

    fun rememberNote(path: String) { prefs.edit().putString("last_note", path).apply() }
}
