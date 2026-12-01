package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class HomePullToRefreshTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeScreen_pullToRefreshAndManualRefresh_fetchLatestNews() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        var fetchCount = 0
        val fakeNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles {
                fetchCount++
                val title = when (fetchCount) {
                    1 -> "Initial Headline"
                    2 -> "Pulled Headline Update"
                    else -> "Button Refreshed Headline"
                }
                return NewsArticles(
                    status = "ok",
                    totalResults = 1,
                    articles = listOf(
                        Article(
                            source = Source(name = "GlobalWire"),
                            title = title,
                            description = "Latest update #$fetchCount",
                            url = "https://example.com/article-$fetchCount",
                            publishedAt = "2026-12-01T09:10:00Z"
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
            ): NewsArticles = NewsArticles(status = "ok", totalResults = 0, articles = emptyList())
        }

        val repository = NewsRepository(
            articleDao = AppDatabase.getDatabase(application).articleDao(),
            newsApiOverride = fakeNewsApi
        )
        val viewModel = MainViewModel(application, repository)

        composeTestRule.setContent {
            AppTheme {
                HomeScreen(viewModel = viewModel)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            viewModel.homeState.value is NewsUiState.Success && !viewModel.isRefreshing.value
        }
        assertEquals(
            "Initial Headline",
            (viewModel.homeState.value as NewsUiState.Success).articles.first().title
        )
        composeTestRule.onNodeWithTag("pull_to_refresh_box").assertIsDisplayed()
        composeTestRule.onNodeWithText("Initial Headline").assertIsDisplayed()

        // Pull down on the news feed to trigger PullToRefreshBox
        composeTestRule.onNodeWithTag("news_feed_list").performTouchInput {
            swipeDown(
                startY = height * 0.1f,
                endY = height * 0.9f,
                durationMillis = 500L
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            fetchCount >= 2 && !viewModel.isRefreshing.value
        }
        assertEquals(
            "Pulled Headline Update",
            (viewModel.homeState.value as NewsUiState.Success).articles.first().title
        )
        composeTestRule.onNodeWithText("Pulled Headline Update").assertIsDisplayed()

        // Tap the TopAppBar refresh action button
        composeTestRule.onNodeWithTag("refresh_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            fetchCount >= 3 && !viewModel.isRefreshing.value
        }
        assertEquals(
            "Button Refreshed Headline",
            (viewModel.homeState.value as NewsUiState.Success).articles.first().title
        )
        composeTestRule.onNodeWithText("Button Refreshed Headline").assertIsDisplayed()
        assertTrue(fetchCount >= 3)
        assertNotNull(viewModel.lastUpdatedTime.value)
    }
}
