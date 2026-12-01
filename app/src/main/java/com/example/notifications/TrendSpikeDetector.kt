package com.example.notifications

import com.example.api.Article

data class TopicBaseline(
    val topic: String,
    val lastCount: Int = 0,
    val lastAlertedAtMs: Long = 0L
)

data class TrendSpikeAlert(
    val topic: String,
    val previousCount: Int,
    val currentCount: Int,
    val surgePercent: Int,
    val topHeadline: String?,
    val topArticleUrl: String?
)

data class TopicTrendMetric(
    val topic: String,
    val currentCount: Int,
    val popularityFraction: Float,
    val surgePercent: Int
)

object TrendSpikeDetector {
    const val DEFAULT_SPIKE_MULTIPLIER = 2.0f
    const val MIN_SPIKE_COVERAGE = 3
    const val FIRST_SEEN_SPIKE_COVERAGE = 4
    const val ALERT_COOLDOWN_MS = 6L * 60 * 60 * 1000

    fun countTopicMatches(topic: String, articles: List<Article>): Int {
        val normalized = topic.trim()
        if (normalized.isEmpty()) return 0
        val regex = Regex("\\b${Regex.escape(normalized)}\\b", RegexOption.IGNORE_CASE)
        return articles.count { article ->
            val combined = listOfNotNull(article.title, article.description, article.content)
                .joinToString(" ")
            regex.containsMatchIn(combined) ||
                (normalized.length >= 4 && combined.contains(normalized, ignoreCase = true))
        }
    }

    fun computeTrendMetrics(
        topics: List<String>,
        articles: List<Article>,
        baselines: Map<String, TopicBaseline>
    ): List<TopicTrendMetric> {
        if (topics.isEmpty()) return emptyList()
        val counts = topics.associateWith { topic -> countTopicMatches(topic, articles) }
        val maxCount = (counts.values.maxOrNull() ?: 0).coerceAtLeast(1)

        return topics.map { topic ->
            val current = counts[topic] ?: 0
            val previous = baselines[topic.lowercase()]?.lastCount ?: 0
            val surge = calculateSurgePercent(previousCount = previous, currentCount = current)
            TopicTrendMetric(
                topic = topic,
                currentCount = current,
                popularityFraction = (current.toFloat() / maxCount.toFloat()).coerceIn(0.15f, 1f),
                surgePercent = surge
            )
        }
    }

    fun detectSpikes(
        followedTopics: Set<String>,
        articles: List<Article>,
        baselines: Map<String, TopicBaseline>,
        externalCounts: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        cooldownMs: Long = ALERT_COOLDOWN_MS
    ): List<TrendSpikeAlert> {
        if (followedTopics.isEmpty()) return emptyList()

        val alerts = mutableListOf<TrendSpikeAlert>()
        for (topic in followedTopics) {
            val key = topic.trim().lowercase()
            if (key.isEmpty()) continue

            val matchingArticles = findMatchingArticles(topic, articles)
            val localCount = matchingArticles.size
            val externalCount = externalCounts[key] ?: externalCounts[topic] ?: 0
            val currentCount = maxOf(localCount, externalCount)

            val baseline = baselines[key]
            val previousCount = baseline?.lastCount ?: 0
            val withinCooldown = baseline != null &&
                baseline.lastAlertedAtMs > 0L &&
                (nowMs - baseline.lastAlertedAtMs) < cooldownMs

            if (withinCooldown) continue

            val isMassiveSpike = if (previousCount <= 0) {
                currentCount >= FIRST_SEEN_SPIKE_COVERAGE
            } else {
                currentCount >= MIN_SPIKE_COVERAGE &&
                    currentCount.toFloat() >= previousCount.toFloat() * DEFAULT_SPIKE_MULTIPLIER
            }

            if (isMassiveSpike) {
                val topArticle = matchingArticles.firstOrNull()
                alerts.add(
                    TrendSpikeAlert(
                        topic = topic,
                        previousCount = previousCount,
                        currentCount = currentCount,
                        surgePercent = calculateSurgePercent(previousCount, currentCount),
                        topHeadline = topArticle?.title,
                        topArticleUrl = topArticle?.url
                    )
                )
            }
        }
        return alerts
    }

    fun calculateSurgePercent(previousCount: Int, currentCount: Int): Int {
        if (currentCount <= 0) return 0
        if (previousCount <= 0) return currentCount * 100
        if (currentCount <= previousCount) return 0
        return (((currentCount - previousCount).toFloat() / previousCount.toFloat()) * 100f).toInt()
    }

    private fun findMatchingArticles(topic: String, articles: List<Article>): List<Article> {
        val normalized = topic.trim()
        if (normalized.isEmpty()) return emptyList()
        val regex = Regex("\\b${Regex.escape(normalized)}\\b", RegexOption.IGNORE_CASE)
        return articles.filter { article ->
            val combined = listOfNotNull(article.title, article.description, article.content)
                .joinToString(" ")
            regex.containsMatchIn(combined) ||
                (normalized.length >= 4 && combined.contains(normalized, ignoreCase = true))
        }
    }
}
