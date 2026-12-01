package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.notifications.BreakingNewsNotifier
import com.example.notifications.TopicAlertsPreferences
import com.example.notifications.TopicBaseline
import com.example.notifications.TrendSpikeAlert
import com.example.notifications.TrendSpikeDetector
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BreakingNewsAlertTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun trendSpikeDetector_detectsMassiveCoverageSpikeAndRespectsCooldown() {
        val now = 1_700_000_000_000L
        val articles = listOf(
            Article(source = Source(name = "Wired"), title = "AI Chip Breakthrough Announced", url = "https://ex.com/1"),
            Article(source = Source(name = "Verge"), title = "AI Assistants Expand Globally", url = "https://ex.com/2"),
            Article(source = Source(name = "TC"), title = "AI Safety Summit Opens", url = "https://ex.com/3"),
            Article(source = Source(name = "Reuters"), title = "AI Investment Doubles in Q4", url = "https://ex.com/4"),
            Article(source = Source(name = "BBC"), title = "AI Regulation Draft Released", url = "https://ex.com/5"),
            Article(source = Source(name = "AP"), title = "AI Research Lab Publishes Paper", url = "https://ex.com/6"),
            Article(source = Source(name = "ESPN"), title = "Sports League Season Opener", url = "https://ex.com/7")
        )

        val baselines = mapOf(
            "ai" to TopicBaseline(topic = "AI", lastCount = 2, lastAlertedAtMs = 0L),
            "sports" to TopicBaseline(topic = "Sports", lastCount = 3, lastAlertedAtMs = 0L),
            "politics" to TopicBaseline(
                topic = "Politics",
                lastCount = 1,
                lastAlertedAtMs = now - (30 * 60 * 1000L) // within 6h cooldown
            )
        )

        val spikes = TrendSpikeDetector.detectSpikes(
            followedTopics = setOf("AI", "Sports", "Politics"),
            articles = articles,
            baselines = baselines,
            externalCounts = mapOf("politics" to 10),
            nowMs = now
        )

        assertEquals(1, spikes.size)
        val aiSpike = spikes.first()
        assertEquals("AI", aiSpike.topic)
        assertEquals(2, aiSpike.previousCount)
        assertEquals(6, aiSpike.currentCount)
        assertEquals(200, aiSpike.surgePercent)
        assertEquals("AI Chip Breakthrough Announced", aiSpike.topHeadline)
    }

    @Test
    fun breakingNewsNotifier_postsNotificationWhenPermissionGrantedAndSkipsWhenDenied() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(application)
        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotifications = shadowOf(notificationManager)

        val alert = TrendSpikeAlert(
            topic = "Quantum",
            previousCount = 2,
            currentCount = 8,
            surgePercent = 300,
            topHeadline = "Quantum Computer Breaks Error-Correction Record",
            topArticleUrl = "https://example.com/quantum"
        )

        // Denied on API 34 -> safely returns 0 without posting
        shadowApp.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val deniedCount = BreakingNewsNotifier.notifyTrendSpikes(application, listOf(alert))
        assertEquals(0, deniedCount)
        assertEquals(0, shadowNotifications.allNotifications.size)

        // Granted -> creates channel and posts high-priority notification
        shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val postedCount = BreakingNewsNotifier.notifyTrendSpikes(application, listOf(alert))
        assertEquals(1, postedCount)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = notificationManager.getNotificationChannel(BreakingNewsNotifier.CHANNEL_ID)
            assertNotNull(channel)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        }

        assertEquals(1, shadowNotifications.allNotifications.size)
        val postedNotification = shadowNotifications.allNotifications.first()
        val extras = postedNotification.extras
        assertTrue(extras.getString("android.title", "").contains("Quantum"))
        assertTrue(extras.getString("android.text", "").contains("Quantum Computer Breaks Error-Correction Record"))
    }

    @Test
    fun homeScreen_topicAlertsSheet_followsTopicAndDetectsBreakingSpike() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { File(tempFolder.root, "alerts_test.preferences_pb") }
        )
        val prefs = TopicAlertsPreferences(dataStore)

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
                        source = Source(name = "GlobalDesk"),
                        title = "Daily World Overview",
                        url = "https://example.com/world-1"
                    )
                )
            )

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles {
                return if (query.equals("Quantum", ignoreCase = true)) {
                    NewsArticles(
                        status = "ok",
                        totalResults = 12,
                        articles = listOf(
                            Article(
                                source = Source(name = "ScienceDaily"),
                                title = "Quantum Network Milestone Reached",
                                url = "https://example.com/quantum-1"
                            )
                        )
                    )
                } else {
                    NewsArticles(status = "ok", totalResults = 1, articles = emptyList())
                }
            }
        }

        try {
            val repository = NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = fakeNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )
            val viewModel = MainViewModel(
                application = application,
                repository = repository,
                topicAlertsPreferences = prefs
            )

            composeTestRule.setContent {
                AppTheme {
                    HomeScreen(viewModel = viewModel)
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.homeState.value is NewsUiState.Success
            }

            // Open the Topic Alerts sheet from TopAppBar bell button
            composeTestRule.onNodeWithTag("topic_alerts_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("topic_alerts_sheet").assertIsDisplayed()

            // Follow a custom topic ("Quantum")
            composeTestRule.onNodeWithTag("custom_topic_input").performScrollTo().performTextInput("Quantum")
            composeTestRule.onNodeWithTag("add_topic_button").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.topicAlertSettings.value.followedTopics.any { it.equals("Quantum", ignoreCase = true) }
            }

            // Trigger immediate trend check
            composeTestRule.onNodeWithTag("check_trends_now_button").performScrollTo().performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                viewModel.latestSpikes.value.any { it.topic.equals("Quantum", ignoreCase = true) }
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("alerts_spike_card_quantum").performScrollTo().assertIsDisplayed()

            val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val postedNotifications = shadowOf(notificationManager).allNotifications
            assertTrue(postedNotifications.any { it.extras.getString("android.title", "").contains("Quantum") })
        } finally {
            db.close()
        }
    }
}
