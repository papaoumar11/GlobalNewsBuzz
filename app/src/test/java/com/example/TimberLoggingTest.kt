package com.example

import android.app.Application
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.NetworkClient
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.logging.AppLogger
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import timber.log.Timber
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TimberLoggingTest {

    private data class RecordedLog(
        val priority: Int,
        val tag: String?,
        val message: String
    )

    private val recordedLogs = CopyOnWriteArrayList<RecordedLog>()
    private val recordingTree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            recordedLogs.add(RecordedLog(priority, tag, message))
        }
    }

    @Before
    fun setUp() {
        recordedLogs.clear()
        AppLogger.init(isDebug = true)
        if (Timber.forest().none { it === recordingTree }) {
            Timber.plant(recordingTree)
        }
    }

    @After
    fun tearDown() {
        if (Timber.forest().contains(recordingTree)) {
            Timber.uproot(recordingTree)
        }
    }

    @Test
    fun application_isRegisteredAndPlantsTimberTreeOnStartup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(app is GlobalNewsApplication)
        assertTrue(Timber.forest().any { it is AppLogger.SanitizedDebugTree })
    }

    @Test
    fun networkInterceptor_capturesHttpResponsesAndRedactsApiKeys() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(start = true) {
            server.use { socketServer ->
                val client = socketServer.accept()
                client.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val body = """{"status":"ok","totalResults":1,"articles":[]}"""
                    val response = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: application/json\r\n")
                        append("Content-Length: ${body.toByteArray().size}\r\n")
                        append("Connection: close\r\n\r\n")
                        append(body)
                    }
                    s.getOutputStream().write(response.toByteArray())
                    s.getOutputStream().flush()
                }
            }
        }

        val request = Request.Builder()
            .url("http://127.0.0.1:${server.localPort}/v2/top-headlines?apiKey=NEWS_SECRET_999&key=GEMINI_SECRET_888")
            .build()

        NetworkClient.okHttpClient.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertTrue(response.body?.string().orEmpty().contains("\"status\":\"ok\""))
        }
        serverThread.join(3000)

        val networkLogs = recordedLogs.filter { it.tag == AppLogger.TAG_NETWORK }
        assertTrue(networkLogs.any { it.message.contains("--> GET") })
        assertTrue(networkLogs.any { it.message.contains("<-- 200 GET") && it.message.contains("\"status\":\"ok\"") })
        assertTrue(networkLogs.any { it.message.contains("apiKey=REDACTED") && it.message.contains("key=REDACTED") })
        assertFalse(networkLogs.any { it.message.contains("NEWS_SECRET_999") || it.message.contains("GEMINI_SECRET_888") })
    }

    @Test
    fun databaseOperations_captureRepositoryAndQueryLogsViaTimber() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback(
                { sql, args -> AppLogger.logDbQuery(sql, args.size) },
                { runnable -> runnable.run() }
            )
            .build()

        val fakeNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles(
                status = "ok",
                totalResults = 1,
                articles = listOf(
                    Article(
                        source = Source(name = "TechWire"),
                        title = "Timber Database Logging Article",
                        url = "https://news.example.com/timber-db-1"
                    )
                )
            )

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles(status = "ok", totalResults = 0, articles = emptyList())
        }

        try {
            val repository = NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = fakeNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )
            val result = repository.fetchTopHeadlinesResult("technology")
            assertEquals(1, result.articles.size)

            repository.toggleFavorite(result.articles.first(), isFav = false)
            repository.clearStaleArticles(maxAgeMs = 0L)

            val dbLogs = recordedLogs.filter { it.tag == AppLogger.TAG_DATABASE }
            assertTrue(dbLogs.any { it.message.contains("cacheArticles: category=technology count=1") })
            assertTrue(dbLogs.any { it.message.contains("insertFavorite:") })
            assertTrue(dbLogs.any { it.message.contains("clearStaleCache:") })
            assertTrue(dbLogs.any { it.message.contains("SQL [") })
        } finally {
            db.close()
        }
    }

    @Test
    fun releaseTree_filtersDebugLogs() {
        val releaseTree = AppLogger.SanitizedReleaseTree()
        assertFalse(releaseTree.isLoggable(AppLogger.TAG_NETWORK, Log.DEBUG))
        assertFalse(releaseTree.isLoggable(AppLogger.TAG_DATABASE, Log.INFO))
        assertTrue(releaseTree.isLoggable(AppLogger.TAG_NETWORK, Log.WARN))
        assertTrue(releaseTree.isLoggable(AppLogger.TAG_DATABASE, Log.ERROR))
    }
}
