package com.example

import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ads.AdMobConfig
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.ui.components.AdMobBannerAd
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState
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
class AdMobBannerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun adMobConfig_providesAppIdAndAdUnitIdsMatchingManifest() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(AdMobConfig.isConfigured())
        assertTrue(AdMobConfig.APP_ID.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.BANNER_AD_UNIT_ID.startsWith("ca-app-pub-"))
        assertEquals(AdMobConfig.BANNER_AD_UNIT_ID, AdMobConfig.NEWS_FEED_BANNER_AD_UNIT_ID)

        val appIdRes = context.getString(R.string.admob_app_id)
        assertEquals(AdMobConfig.APP_ID, appIdRes)

        @Suppress("DEPRECATION")
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        )
        val manifestAppId = appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID")
        assertEquals(AdMobConfig.APP_ID, manifestAppId)

        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requestedPermissions = packageInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(!requestedPermissions.contains("android.permission.ACCESS_ADSERVICES_ATTRIBUTION"))
        assertTrue(!requestedPermissions.contains("android.permission.ACCESS_ADSERVICES_TOPICS"))
        assertTrue(!requestedPermissions.contains("android.permission.ACCESS_ADSERVICES_AD_ID"))
    }

    @Test
    fun adMobBannerAd_usesConfiguredAdUnitIdAndDisplaysInHomeFeed() {
        val application = ApplicationProvider.getApplicationContext<Application>()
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
                        title = "Lead Feed Headline",
                        description = "Story summary",
                        url = "https://example.com/lead"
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
            shadowOf(Looper.getMainLooper()).idle()
            viewModel.homeState.value is NewsUiState.Success
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("admob_banner_ad")
            .performScrollTo()
            .assertIsDisplayed()
            .assertContentDescriptionContains(AdMobConfig.NEWS_FEED_BANNER_AD_UNIT_ID, substring = true)
        composeTestRule.onNodeWithText("Sponsored").assertIsDisplayed()
    }

    @Test
    fun adMobBannerAd_standaloneDefaultsToAdMobConfig() {
        composeTestRule.setContent {
            AppTheme {
                AdMobBannerAd()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("admob_banner_ad")
            .assertIsDisplayed()
            .assertContentDescriptionContains(AdMobConfig.NEWS_FEED_BANNER_AD_UNIT_ID, substring = true)
    }
}
