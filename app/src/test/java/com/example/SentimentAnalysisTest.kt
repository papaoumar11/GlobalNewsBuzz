package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.ArticleSentiment
import com.example.api.Candidate
import com.example.api.Content
import com.example.api.GeminiApiService
import com.example.api.GenerateContentRequest
import com.example.api.GenerateContentResponse
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Part
import com.example.api.SentimentResponseParser
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class SentimentAnalysisTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun sentimentResponseParser_parsesBatchAndMarkdownFencedJson() {
        val articles = listOf(
            Article(title = "Clean Energy Milestone", url = "https://example.com/1"),
            Article(title = "Market Turmoil Deepens", url = "https://example.com/2"),
            Article(title = "Quarterly Committee Schedule", url = "https://example.com/3")
        )
        val fencedJson = """
            ```json
            [
              {"index": 0, "sentiment": "Positive"},
              {"index": 1, "sentiment": "NEGATIVE"},
              {"index": 2, "sentiment": "neutral"},
              {"index": 99, "sentiment": "Positive"}
            ]
            ```
        """.trimIndent()

        val parsed = SentimentResponseParser.parseBatchResponse(fencedJson, articles)
        assertEquals(3, parsed.size)
        assertEquals(ArticleSentiment.POSITIVE, parsed["https://example.com/1"])
        assertEquals(ArticleSentiment.NEGATIVE, parsed["https://example.com/2"])
        assertEquals(ArticleSentiment.NEUTRAL, parsed["https://example.com/3"])
    }

    @Test
    fun newsRepository_analyzeArticlesSentiment_callsGeminiApiAndMapsResults() = runBlocking {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(application)
        var capturedPrompt = ""

        val fakeGeminiApi = object : GeminiApiService {
            override suspend fun generateContent(
                apiKey: String,
                request: GenerateContentRequest
            ): GenerateContentResponse {
                capturedPrompt = request.contents.firstOrNull()?.parts?.firstOrNull()?.text.orEmpty()
                return GenerateContentResponse(
                    candidates = listOf(
                        Candidate(
                            content = Content(
                                parts = listOf(
                                    Part("""[{"index":0,"sentiment":"Positive"},{"index":1,"sentiment":"Negative"}]""")
                                )
                            )
                        )
                    )
                )
            }
        }

        val repository = NewsRepository(
            articleDao = db.articleDao(),
            geminiApiOverride = fakeGeminiApi
        )

        val articles = listOf(
            Article(title = "Medical Cure Advances", description = "Trials show promising gains", url = "https://example.com/pos"),
            Article(title = "Supply Chain Disruption", description = "Severe delays hit ports", url = "https://example.com/neg")
        )

        val sentiments = repository.analyzeArticlesSentiment(articles)
        assertTrue(capturedPrompt.contains("Medical Cure Advances"))
        assertTrue(capturedPrompt.contains("Supply Chain Disruption"))
        assertEquals(ArticleSentiment.POSITIVE, sentiments["https://example.com/pos"])
        assertEquals(ArticleSentiment.NEGATIVE, sentiments["https://example.com/neg"])
    }

    @Test
    fun homeScreen_displaysGeminiSentimentTagsNextToArticleTitles() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val articles = listOf(
            Article(
                source = Source(name = "ScienceDaily"),
                title = "Breakthrough Solar Efficiency Record",
                description = "Researchers boost clean power output.",
                url = "https://example.com/solar"
            ),
            Article(
                source = Source(name = "FinanceWire"),
                title = "Factory Closures Weigh on Exports",
                description = "Manufacturing slows across regions.",
                url = "https://example.com/exports"
            ),
            Article(
                source = Source(name = "CityDesk"),
                title = "Municipal Transit Releases Summer Timetable",
                description = "Updated bus departures start Monday.",
                url = "https://example.com/transit"
            )
        )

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
                totalResults = articles.size,
                articles = articles
            )

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles(status = "ok", totalResults = 0, articles = emptyList())
        }

        val fakeGeminiApi = object : GeminiApiService {
            override suspend fun generateContent(
                apiKey: String,
                request: GenerateContentRequest
            ): GenerateContentResponse = GenerateContentResponse(
                candidates = listOf(
                    Candidate(
                        content = Content(
                            parts = listOf(
                                Part(
                                    """[
                                        {"index":0,"sentiment":"Positive"},
                                        {"index":1,"sentiment":"Negative"},
                                        {"index":2,"sentiment":"Neutral"}
                                    ]""".trimIndent()
                                )
                            )
                        )
                    )
                )
            )
        }

        val repository = NewsRepository(
            articleDao = AppDatabase.getDatabase(application).articleDao(),
            newsApiOverride = fakeNewsApi,
            geminiApiOverride = fakeGeminiApi
        )
        val viewModel = MainViewModel(application, repository)

        composeTestRule.setContent {
            AppTheme {
                HomeScreen(viewModel = viewModel)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            shadowOf(Looper.getMainLooper()).idle()
            viewModel.homeState.value is NewsUiState.Success &&
                viewModel.articleSentiments.value.size == 3
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("news_feed_list").performScrollToIndex(1)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("article_sentiment_tag_positive", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Positive", useUnmergedTree = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag("news_feed_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("article_sentiment_tag_negative", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Negative", useUnmergedTree = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag("news_feed_list").performScrollToIndex(3)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("article_sentiment_tag_neutral", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Neutral", useUnmergedTree = true).assertIsDisplayed()
    }
}
