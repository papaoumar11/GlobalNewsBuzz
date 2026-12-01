package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.api.Article
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.data.toCachedEntity
import com.example.worker.NewsCacheSyncWorker
import com.example.worker.NewsWorkScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WorkManagerCacheSyncTest {

    @Test
    fun newsCacheSyncWorker_prunesStaleArticlesAndRefreshesCachedCategories() = runTest {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val staleTimestamp = System.currentTimeMillis() - (48L * 60 * 60 * 1000)
        db.cachedArticleDao().replaceCategoryCache(
            category = "technology",
            articles = listOf(
                Article(
                    source = Source(name = "OldWire"),
                    title = "Outdated 48h Tech Article",
                    url = "https://example.com/old-tech",
                    publishedAt = "2026-11-29T08:00:00Z"
                ).toCachedEntity(category = "technology", position = 0, cachedAt = staleTimestamp)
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
            ): NewsArticles {
                val title = if (category == "technology") {
                    "Fresh Technology Update"
                } else {
                    "Fresh World Headline"
                }
                return NewsArticles(
                    status = "ok",
                    totalResults = 1,
                    articles = listOf(
                        Article(
                            source = Source(name = "GlobalDesk"),
                            title = title,
                            url = "https://example.com/fresh-${category ?: "general"}",
                            publishedAt = "2026-12-01T10:00:00Z"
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

        val originalFactory = NewsCacheSyncWorker.repositoryFactory
        NewsCacheSyncWorker.repositoryFactory = {
            NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = fakeNewsApi,
                cachedArticleDao = db.cachedArticleDao()
            )
        }

        try {
            val worker = TestListenableWorkerBuilder<NewsCacheSyncWorker>(application).build()
            val result = worker.doWork()

            assertTrue(result is ListenableWorker.Result.Success)
            val output = (result as ListenableWorker.Result.Success).outputData
            assertEquals(1, output.getInt(NewsCacheSyncWorker.KEY_PRUNED_COUNT, -1))
            assertEquals(2, output.getInt(NewsCacheSyncWorker.KEY_REFRESHED_CATEGORIES_COUNT, -1))

            val cachedTech = db.cachedArticleDao().getArticlesByCategory("technology")
            assertEquals(1, cachedTech.size)
            assertEquals("Fresh Technology Update", cachedTech.first().title)

            val cachedGeneral = db.cachedArticleDao().getArticlesByCategory("general")
            assertEquals(1, cachedGeneral.size)
            assertEquals("Fresh World Headline", cachedGeneral.first().title)
        } finally {
            NewsCacheSyncWorker.repositoryFactory = originalFactory
            db.close()
        }
    }

    @Test
    fun newsCacheSyncWorker_retriesWhenOnlineSyncFails() = runTest {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val failingApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw IOException("Transient outage")

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw IOException("Transient outage")
        }

        val originalFactory = NewsCacheSyncWorker.repositoryFactory
        NewsCacheSyncWorker.repositoryFactory = {
            NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = failingApi,
                cachedArticleDao = db.cachedArticleDao()
            )
        }

        try {
            val worker = TestListenableWorkerBuilder<NewsCacheSyncWorker>(application).build()
            val result = worker.doWork()
            assertEquals(ListenableWorker.Result.retry(), result)
        } finally {
            NewsCacheSyncWorker.repositoryFactory = originalFactory
            db.close()
        }
    }

    @Test
    fun newsWorkScheduler_enqueuesUniquePeriodicSyncWork() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(application)

        NewsWorkScheduler.schedulePeriodicCacheSync(application)

        val workInfos = WorkManager.getInstance(application)
            .getWorkInfosForUniqueWork(NewsWorkScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()

        assertEquals(1, workInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, workInfos.first().state)
        assertTrue(workInfos.first().tags.contains(NewsWorkScheduler.WORK_TAG_NEWS_SYNC))
    }
}
