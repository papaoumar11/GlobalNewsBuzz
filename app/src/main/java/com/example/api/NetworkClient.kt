package com.example.api

import com.example.BuildConfig
import com.example.logging.AppLogger
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.serialization.json.Json
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

object NetworkClient {
    private const val NEWS_BASE_URL = "https://newsapi.org/"
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/"

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val httpsEnforcementInterceptor = Interceptor { chain ->
        val request = chain.request()
        val url = request.url
        val isLocalTestHost = url.host == "localhost" || url.host == "127.0.0.1"
        if (!url.isHttps && !isLocalTestHost) {
            throw IOException("Blocked insecure non-HTTPS request to ${url.host}")
        }
        chain.proceed(
            request.newBuilder()
                .header("Accept", "application/json")
                .build()
        )
    }

    private val timberLoggingInterceptor = Interceptor { chain ->
        val request = chain.request()
        val urlString = request.url.toString()
        val startNs = System.nanoTime()
        AppLogger.logNetworkRequest(request.method, urlString)
        try {
            val response = chain.proceed(request)
            val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            val contentLength = response.body?.contentLength() ?: -1L
            val preview = if (BuildConfig.DEBUG && response.body != null) {
                runCatching { response.peekBody(1024L).string() }.getOrNull()
            } else {
                null
            }
            AppLogger.logNetworkResponse(
                method = request.method,
                url = urlString,
                statusCode = response.code,
                durationMs = durationMs,
                contentLength = contentLength,
                preview = preview
            )
            response
        } catch (t: Throwable) {
            val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            AppLogger.logNetworkError(request.method, urlString, durationMs, t)
            throw t
        }
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .connectionSpecs(
                listOf(
                    ConnectionSpec.MODERN_TLS,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
                )
            )
            .addInterceptor(timberLoggingInterceptor)
            .addInterceptor(httpsEnforcementInterceptor)
            .build()
    }

    fun createNewsApiKeyInterceptor(
        apiKeyProvider: () -> String? = {
            BuildConfig.NEWS_API_KEY.takeIf { it.isNotBlank() && it != "MY_NEWS_API_KEY" }
        }
    ): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val apiKey = apiKeyProvider()?.takeIf { it.isNotBlank() }
        val updated = if (apiKey != null && request.header("X-Api-Key").isNullOrBlank()) {
            request.newBuilder()
                .header("X-Api-Key", apiKey)
                .build()
        } else {
            request
        }
        chain.proceed(updated)
    }

    fun createNewsRetrofit(
        baseUrl: String = NEWS_BASE_URL,
        client: OkHttpClient = okHttpClient
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    fun createNewsApiService(
        baseUrl: String = NEWS_BASE_URL,
        apiKeyProvider: () -> String? = {
            BuildConfig.NEWS_API_KEY.takeIf { it.isNotBlank() && it != "MY_NEWS_API_KEY" }
        }
    ): NewsApiService {
        val newsClient = okHttpClient.newBuilder()
            .addInterceptor(createNewsApiKeyInterceptor(apiKeyProvider))
            .build()
        return createNewsRetrofit(baseUrl = baseUrl, client = newsClient)
            .create(NewsApiService::class.java)
    }

    val newsApiService: NewsApiService by lazy {
        createNewsApiService()
    }

    val geminiApiService: GeminiApiService by lazy {
        Retrofit.Builder()
            .baseUrl(GEMINI_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GeminiApiService::class.java)
    }
}
