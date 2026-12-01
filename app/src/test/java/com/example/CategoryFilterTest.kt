package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.ArticleSortOption
import com.example.data.NewsRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class CategoryFilterTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeScreen_filtersByTechnologyPoliticsEntertainment_andSortsArticles() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val fakeNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles {
                val articles = when {
                    query == "politics" -> listOf(
                        Article(
                            source = Source(name = "Reuters"),
                            title = "Global Trade Summit Policy Update",
                            url = "https://example.com/politics-1",
                            publishedAt = "2026-12-01T10:00:00Z"
                        )
                    )
                    category == "technology" -> listOf(
                        Article(
                            source = Source(name = "Wired"),
                            title = "Quantum Processor Milestone",
                            url = "https://example.com/tech-1",
                            publishedAt = "2026-12-01T11:00:00Z"
                        ),
                        Article(
                            source = Source(name = "Ars Technica"),
                            title = "Compiler Optimization Deep Dive",
                            url = "https://example.com/tech-2",
                            publishedAt = "2026-12-01T08:00:00Z"
                        )
                    )
                    category == "entertainment" -> listOf(
                        Article(
                            source = Source(name = "Variety"),
                            title = "Film Festival Grand Jury Winner",
                            url = "https://example.com/ent-1",
                            publishedAt = "2026-12-01T09:30:00Z"
                        )
                    )
                    else -> listOf(
                        Article(
                            source = Source(name = "BBC News"),
                            title = "World General Headline",
                            url = "https://example.com/general-1",
                            publishedAt = "2026-12-01T09:00:00Z"
                        )
                    )
                }
                return NewsArticles(status = "ok", totalResults = articles.size, articles = articles)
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
                newsApiOverride = fakeNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )
            val viewModel = MainViewModel(application, repository)

            composeTestRule.setContent {
                AppTheme {
                    HomeScreen(viewModel = viewModel)
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.homeState.value is NewsUiState.Success
            }
            composeTestRule.onNodeWithTag("category_filter_row").assertIsDisplayed()
            composeTestRule.onNodeWithText("World General Headline").assertIsDisplayed()

            // Filter by Technology
            composeTestRule.onNodeWithTag("category_chip_technology").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.currentCategory.value == "technology" &&
                    viewModel.homeState.value is NewsUiState.Success
            }
            composeTestRule.onNodeWithText("Quantum Processor Milestone").assertIsDisplayed()

            // Sort by Source A-Z so Ars Technica comes before Wired
            composeTestRule.onNodeWithTag("sort_filter_chip").performClick()
            composeTestRule.onNodeWithTag("sort_option_source").performClick()
            composeTestRule.waitForIdle()
            assertEquals(ArticleSortOption.SOURCE, viewModel.sortOption.value)
            composeTestRule.onAllNodesWithTag("article_card").onFirst().assertIsDisplayed()

            // Filter by Politics
            composeTestRule.onNodeWithTag("category_filter_row")
                .performScrollToNode(hasTestTag("category_chip_politics"))
            composeTestRule.onNodeWithTag("category_chip_politics").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.currentCategory.value == "politics" &&
                    viewModel.homeState.value is NewsUiState.Success
            }
            composeTestRule.onNodeWithText("Global Trade Summit Policy Update").assertIsDisplayed()

            // Filter by Entertainment
            composeTestRule.onNodeWithTag("category_filter_row")
                .performScrollToNode(hasTestTag("category_chip_entertainment"))
            composeTestRule.onNodeWithTag("category_chip_entertainment").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.currentCategory.value == "entertainment" &&
                    viewModel.homeState.value is NewsUiState.Success
            }
            composeTestRule.onNodeWithText("Film Festival Grand Jury Winner").assertIsDisplayed()
        } finally {
            db.close()
        }
    }
}
