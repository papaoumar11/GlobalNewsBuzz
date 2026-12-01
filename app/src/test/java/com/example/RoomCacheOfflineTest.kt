package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.CachedArticleEntity
import com.example.data.NewsRepository
import com.example.data.toCachedEntity
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class RoomCacheOfflineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun cachedArticleDao_replacesCategoryPreservesOrderAndCleansStaleRows() = runTest {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = db.cachedArticleDao()
            val techOld = listOf(
                Article(
                    source = Source(id = "tc", name = "TechCrunch"),
                    title = "Old Tech Story",
                    url = "https://example.com/tech-old"
                ).toCachedEntity(category = "technology", position = 0, cachedAt = 1_000L)
            )
            val sports = listOf(
                Article(
                    source = Source(id = "espn", name = "ESPN"),
                    title = "Championship Final",
                    url = "https://example.com/sports-1"
                ).toCachedEntity(category = "sports", position = 0, cachedAt = 5_000L)
            )

            dao.replaceCategoryCache("technology", techOld)
            dao.replaceCategoryCache("sports", sports)

            val techFresh = listOf(
                Article(
                    source = Source(name = "The Verge"),
                    title = "First Fresh Tech",
                    url = "https://example.com/tech-1"
                ).toCachedEntity(category = "technology", position = 0, cachedAt = 10_000L),
                Article(
                    source = Source(name = "Wired"),
                    title = "Second Fresh Tech",
                    url = "https://example.com/tech-2"
                ).toCachedEntity(category = "technology", position = 1, cachedAt = 10_000L)
            )
            dao.replaceCategoryCache("technology", techFresh)

            val observedTech: List<CachedArticleEntity> = dao.observeArticlesByCategory("technology").first()
            assertEquals(2, observedTech.size)
            assertEquals("First Fresh Tech", observedTech[0].title)
            assertEquals("Second Fresh Tech", observedTech[1].title)

            // Sports cache remains untouched
            val observedSports = dao.getArticlesByCategory("sports")
            assertEquals(1, observedSports.size)
            assertEquals("Championship Final", observedSports[0].title)

            // Delete cache older than 8_000L removes sports (5_000L) but keeps fresh tech (10_000L)
            dao.deleteStaleCache(cutoffTimestamp = 8_000L)
            assertTrue(dao.getArticlesByCategory("sports").isEmpty())
            assertEquals(2, dao.getArticlesByCategory("technology").size)
        } finally {
            db.close()
        }
    }

    @Test
    fun newsRepository_cachesOnlineArticlesAndServesThemWhenOffline() = runTest {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        var isOffline = false
        val toggleableNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles {
                if (isOffline) {
                    throw IOException("Device offline")
                }
                return NewsArticles(
                    status = "ok",
                    totalResults = 1,
                    articles = listOf(
                        Article(
                            source = Source(id = "bbc-news", name = "BBC News"),
                            author = "Desk",
                            title = "Cached Offline Headline",
                            description = "Persisted in Room cache for offline access.",
                            url = "https://example.com/cached-headline",
                            publishedAt = "2026-12-01T09:30:00Z"
                        )
                    )
                )
            }

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles()
        }

        try {
            val repository = NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = toggleableNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )

            val onlineResult = repository.fetchTopHeadlinesResult(category = "technology")
            assertFalse(onlineResult.isFromCache)
            assertFalse(onlineResult.isOfflineFallback)
            assertEquals(1, onlineResult.articles.size)
            assertEquals("Cached Offline Headline", onlineResult.articles.first().title)

            // Simulate going offline
            isOffline = true
            val offlineResult = repository.fetchTopHeadlinesResult(category = "technology")
            assertTrue(offlineResult.isFromCache)
            assertTrue(offlineResult.isOfflineFallback)
            assertEquals(1, offlineResult.articles.size)
            assertEquals("Cached Offline Headline", offlineResult.articles.first().title)
            assertEquals("bbc-news", offlineResult.articles.first().source?.id)
        } finally {
            db.close()
        }
    }

    @Test
    fun homeScreen_displaysCachedArticlesAndOfflineBannerWhenNetworkFails() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            runTest {
                db.cachedArticleDao().replaceCategoryCache(
                    category = "general",
                    articles = listOf(
                        Article(
                            source = Source(name = "Reuters"),
                            title = "Offline Room Feed Article",
                            description = "Loaded directly from Room cache.",
                            url = "https://example.com/offline-room-article",
                            publishedAt = "2026-12-01T09:00:00Z"
                        ).toCachedEntity(category = "general", position = 0)
                    )
                )
            }

            val failingNewsApi = object : NewsApiService {
                override suspend fun getTopHeadlines(
                    country: String,
                    category: String?,
                    apiKey: String,
                    query: String?,
                    pageSize: Int,
                    page: Int
                ): NewsArticles = throw IOException("No network")

                override suspend fun searchNews(
                    query: String,
                    apiKey: String,
                    sortBy: String,
                    pageSize: Int,
                    page: Int
                ): NewsArticles = throw IOException("No network")
            }

            val repository = NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = failingNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )
            val viewModel = MainViewModel(application, repository)

            composeTestRule.setContent {
                AppTheme {
                    HomeScreen(viewModel = viewModel)
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5000) {
                viewModel.homeState.value is NewsUiState.Success
            }

            composeTestRule.onNodeWithTag("home_offline_banner").assertIsDisplayed()
            composeTestRule.onNodeWithText("Offline Room Feed Article").assertIsDisplayed()
        } finally {
            db.close()
        }
    }
}
