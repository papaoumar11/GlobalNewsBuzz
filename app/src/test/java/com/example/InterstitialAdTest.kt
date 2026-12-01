package com.example

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ads.AdMobConfig
import com.example.ads.FeedInterstitialPolicy
import com.example.ads.InterstitialAdManager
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
import org.junit.Assert.assertFalse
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
class InterstitialAdTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun feedInterstitialPolicy_triggersAtThresholdAndRespectsCooldown() {
        val policy = FeedInterstitialPolicy(thresholdArticles = 5, cooldownMs = 60_000L)
        val t0 = 1_000_000L

        assertFalse(policy.shouldTrigger(articlesViewedCount = 1, nowMs = t0))
        assertFalse(policy.shouldTrigger(articlesViewedCount = 4, nowMs = t0))
        assertTrue(policy.shouldTrigger(articlesViewedCount = 5, nowMs = t0))

        policy.recordTriggered(articlesViewedCount = 5, nowMs = t0)

        // Does not re-trigger immediately or before next milestone (10)
        assertFalse(policy.shouldTrigger(articlesViewedCount = 6, nowMs = t0 + 1_000L))
        assertFalse(policy.shouldTrigger(articlesViewedCount = 10, nowMs = t0 + 30_000L))

        // Triggers again once user reaches next milestone AND cooldown has elapsed
        assertTrue(policy.shouldTrigger(articlesViewedCount = 10, nowMs = t0 + 60_000L))
    }

    @Test
    fun homeScreen_scrollingThroughArticlesTriggersInterstitialAd() {
        val activity = composeTestRule.activity
        val application = activity.application
        val articles = (1..8).map { idx ->
            Article(
                source = Source(name = "WorldDesk"),
                title = "Headline Story #$idx",
                description = "Detailed coverage of item #$idx",
                url = "https://example.com/story-$idx",
                publishedAt = "2026-12-01T09:0${9 - idx}:00Z"
            )
        }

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

        val repository = NewsRepository(
            articleDao = AppDatabase.getDatabase(application).articleDao(),
            newsApiOverride = fakeNewsApi
        )
        val viewModel = MainViewModel(application, repository)

        var shownCount = 0
        val testInterstitialManager = InterstitialAdManager(
            adUnitId = AdMobConfig.INTERSTITIAL_AD_UNIT_ID,
            customShowHandler = { hostActivity, _ ->
                if (hostActivity === activity) {
                    shownCount++
                    true
                } else {
                    false
                }
            }
        )

        composeTestRule.setContent {
            AppTheme {
                HomeScreen(
                    viewModel = viewModel,
                    interstitialAdManager = testInterstitialManager
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            shadowOf(Looper.getMainLooper()).idle()
            viewModel.homeState.value is NewsUiState.Success
        }
        composeTestRule.waitForIdle()

        // Initially only top articles are visible (< 5 threshold) -> interstitial not shown
        assertEquals(0, viewModel.interstitialTriggerCount.value)
        assertEquals(0, shownCount)

        // Scroll down past the 5th article (LazyColumn item 0 is TrendsChart, so index 6 is article #6)
        composeTestRule.onNodeWithTag("news_feed_list").performScrollToIndex(6)

        composeTestRule.waitUntil(timeoutMillis = 5000) {
            shadowOf(Looper.getMainLooper()).idle()
            shownCount >= 1 && viewModel.interstitialTriggerCount.value >= 1
        }

        assertEquals(1, viewModel.interstitialTriggerCount.value)
        assertEquals(1, shownCount)
    }
}
