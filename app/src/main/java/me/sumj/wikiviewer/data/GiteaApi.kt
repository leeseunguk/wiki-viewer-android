package me.sumj.wikiviewer.data

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface GiteaApi {
    @GET("api/v1/repos/{owner}/{repo}/commits")
    suspend fun commits(
        @Path(value = "owner", encoded = true) owner: String,
        @Path(value = "repo", encoded = true) repo: String,
        @Query("sha") branch: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 50,
        @Query("files") files: Boolean = true,
        @Query("stat") stat: Boolean = false,
        @Query("verification") verification: Boolean = false,
    ): List<CommitResponse>

    @GET("api/v1/repos/{owner}/{repo}/git/trees/{ref}")
    suspend fun tree(
        @Path(value = "owner", encoded = true) owner: String,
        @Path(value = "repo", encoded = true) repo: String,
        @Path(value = "ref", encoded = true) ref: String,
        @Query("recursive") recursive: Boolean = true,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 1000,
    ): TreeResponse

    @GET("api/v1/repos/{owner}/{repo}/contents/{path}")
    suspend fun contents(
        @Path(value = "owner", encoded = true) owner: String,
        @Path(value = "repo", encoded = true) repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String,
    ): ContentResponse

    @Streaming
    @GET("api/v1/repos/{owner}/{repo}/raw/{path}")
    suspend fun raw(
        @Path(value = "owner", encoded = true) owner: String,
        @Path(value = "repo", encoded = true) repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String,
    ): ResponseBody

    companion object {
        val json = Json { ignoreUnknownKeys = true }
        fun encode(path: String): String = path.split('/').joinToString("/") {
            URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")
        }
        fun create(settings: SettingsStore): GiteaApi {
            val provider = settings.tokenProvider()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request().newBuilder()
                provider()?.takeIf { it.isNotBlank() }?.let { request.header("Authorization", "token $it") }
                chain.proceed(request.build())
            }.build()
            return Retrofit.Builder().baseUrl(settings.server.trimEnd('/') + "/").client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build().create(GiteaApi::class.java)
        }
    }
}
