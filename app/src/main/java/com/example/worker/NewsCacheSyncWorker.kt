package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import com.example.notifications.TopicAlertsPreferences
import kotlinx.coroutines.CancellationException

class NewsCacheSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val maxAgeMs = inputData.getLong(
            KEY_MAX_AGE_MS,
            NewsRepository.DEFAULT_CACHE_MAX_AGE_MS
        )

        return try {
            val repository = repositoryFactory(applicationContext)
            val categoriesToRefresh = repository.getCachedCategories()
            val prunedCount = repository.clearStaleArticles(maxAgeMs = maxAgeMs)
            val refreshedCategories = repository.refreshCachedCategories(categoriesToRefresh)

            val db = AppDatabase.getDatabase(applicationContext)
            val cachedArticles = categoriesToRefresh.flatMap { cat ->
                runCatching {
                    db.cachedArticleDao().getArticlesByCategory(cat)
                        .map { entity ->
                            com.example.api.Article(
                                source = com.example.api.Source(id = entity.sourceId, name = entity.sourceName ?: "Unknown"),
                                author = entity.author,
                                title = entity.title,
                                description = entity.description,
                                url = entity.url,
                                urlToImage = entity.urlToImage,
                                publishedAt = entity.publishedAt,
                                content = entity.content
                            )
                        }
                }.getOrDefault(emptyList())
            }.distinctBy { it.url }

            val detectedSpikes = repository.evaluateTrendSpikes(
                context = applicationContext,
                topicAlertsPreferences = preferencesFactory(applicationContext),
                articles = cachedArticles,
                forceSearchTopics = true
            )

            if (repository.hasLiveNewsApiKey() && refreshedCategories == 0 && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success(
                    workDataOf(
                        KEY_PRUNED_COUNT to prunedCount,
                        KEY_REFRESHED_CATEGORIES_COUNT to refreshedCategories,
                        KEY_SPIKE_ALERTS_COUNT to detectedSpikes.size
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_MAX_AGE_MS = "max_age_ms"
        const val KEY_PRUNED_COUNT = "pruned_count"
        const val KEY_REFRESHED_CATEGORIES_COUNT = "refreshed_categories_count"
        const val KEY_SPIKE_ALERTS_COUNT = "spike_alerts_count"
        private const val MAX_RETRY_ATTEMPTS = 3

        @Volatile
        internal var repositoryFactory: (Context) -> NewsRepository = { context ->
            val db = AppDatabase.getDatabase(context)
            NewsRepository(
                articleDao = db.articleDao(),
                cachedArticleDao = db.cachedArticleDao(),
                articleContentDao = db.articleContentDao()
            )
        }

        @Volatile
        internal var preferencesFactory: (Context) -> TopicAlertsPreferences = { context ->
            TopicAlertsPreferences(context)
        }
    }
}
