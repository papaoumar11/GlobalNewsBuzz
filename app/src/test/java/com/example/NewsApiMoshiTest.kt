package com.example

import com.example.api.NetworkClient
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.data.ArticleDao
import com.example.data.ArticleEntity
import com.example.data.NewsRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetSocketAddress

class NewsApiMoshiTest {

    private class FakeArticleDao : ArticleDao {
        override fun getFavorites(): Flow<List<ArticleEntity>> = flowOf(emptyList())
        override suspend fun insertFavorite(article: ArticleEntity) = Unit
        override suspend fun deleteFavorite(url: String) = Unit
    }

    @Test
    fun moshiAdapter_parsesNewsArticlesJsonWithOptionalAndMissingFields() {
        val rawJson = """
            {
              "status": "ok",
              "totalResults": 2,
              "articles": [
                {
                  "source": {
                    "id": "techcrunch",
                    "name": "TechCrunch"
                  },
                  "author": "Jane Doe",
                  "title": "Moshi & Retrofit Configured",
                  "description": "Clean JSON parsing in Kotlin.",
                  "url": "https://example.com/news/1",
                  "urlToImage": "https://example.com/image.jpg",
                  "publishedAt": "2026-12-01T08:00:00Z",
                  "content": "Full article body..."
                },
                {
                  "source": {
                    "id": null,
                    "name": "Global Wire"
                  },
                  "title": "Minimal Headline",
                  "url": "https://example.com/news/2",
                  "publishedAt": "2026-12-01T07:30:00Z"
                }
              ]
            }
        """.trimIndent()

        val adapter = NetworkClient.moshi.adapter(NewsArticles::class.java)
        val parsed = adapter.fromJson(rawJson)

        assertNotNull(parsed)
        assertEquals("ok", parsed!!.status)
        assertEquals(2, parsed.totalResults)
        assertEquals(2, parsed.articles.size)

        val first = parsed.articles[0]
        assertEquals("techcrunch", first.source?.id)
        assertEquals("TechCrunch", first.source?.name)
        assertEquals("Jane Doe", first.author)
        assertEquals("Moshi & Retrofit Configured", first.title)
        assertEquals("https://example.com/news/1", first.url)

        val second = parsed.articles[1]
        assertNull(second.source?.id)
        assertEquals("Global Wire", second.source?.name)
        assertNull(second.description)
        assertNull(second.urlToImage)
    }

    @Test
    fun retrofitNewsApiService_fetchesTopHeadlinesOverHttpUsingMoshi() = runTest {
        var capturedPath: String? = null
        var capturedQuery: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v2/top-headlines") { exchange ->
                capturedPath = exchange.requestURI.path
                capturedQuery = exchange.requestURI.rawQuery
                val body = """
                    {
                      "status": "ok",
                      "totalResults": 1,
                      "articles": [
                        {
                          "source": { "id": "bbc-news", "name": "BBC News" },
                          "author": "World Desk",
                          "title": "Top Headlines Live",
                          "description": "Fetched via Retrofit and Moshi.",
                          "url": "https://example.com/top-headline",
                          "urlToImage": null,
                          "publishedAt": "2026-12-01T08:30:00Z",
                          "content": "Breaking coverage."
                        }
                      ]
                    }
                """.trimIndent().toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/"
            val service = NetworkClient.createNewsRetrofit(baseUrl = baseUrl)
                .create(NewsApiService::class.java)

            val response = service.getTopHeadlines(
                country = "us",
                category = "technology",
                apiKey = "test_api_key"
            )

            assertEquals("/v2/top-headlines", capturedPath)
            assertEquals("country=us&category=technology&apiKey=test_api_key&pageSize=20&page=1", capturedQuery)
            assertEquals("ok", response.status)
            assertEquals(1, response.totalResults)
            assertEquals("Top Headlines Live", response.articles.first().title)
            assertEquals("BBC News", response.articles.first().source?.name)

            val repository = NewsRepository(
                articleDao = FakeArticleDao(),
                newsApiOverride = service
            )
            val articles = repository.getTopHeadlines(category = "technology")
            assertEquals(1, articles.size)
            assertEquals("https://example.com/top-headline", articles.first().url)
        } finally {
            server.stop(0)
        }
    }
}
