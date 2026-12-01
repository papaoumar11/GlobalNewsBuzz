package com.example.viewmodel

import android.app.Application
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ads.FeedInterstitialPolicy
import com.example.api.Article
import com.example.api.ArticleSentiment
import com.example.data.AppDatabase
import com.example.data.ArticleSortOption
import com.example.data.NewsRepository
import com.example.notifications.TopicAlertsPreferences
import com.example.notifications.TopicAlertsSettings
import com.example.notifications.TopicTrendMetric
import com.example.notifications.TrendSpikeAlert
import com.example.notifications.TrendSpikeDetector
import com.example.security.SecurityUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class NewsUiState {
    object Loading : NewsUiState()
    data class Success(val articles: List<Article>) : NewsUiState()
    data class Error(val message: String) : NewsUiState()
}

class MainViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: NewsRepository = NewsRepository(
        articleDao = AppDatabase.getDatabase(application).articleDao(),
        cachedArticleDao = AppDatabase.getDatabase(application).cachedArticleDao(),
        articleContentDao = AppDatabase.getDatabase(application).articleContentDao()
    ),
    private val topicAlertsPreferences: TopicAlertsPreferences = TopicAlertsPreferences(application)
) : AndroidViewModel(application) {

    private val _homeState = MutableStateFlow<NewsUiState>(NewsUiState.Loading)
    val homeState: StateFlow<NewsUiState> = _homeState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOfflineMode = MutableStateFlow(false)
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()

    private val _currentCategory = MutableStateFlow("general")
    val currentCategory: StateFlow<String> = _currentCategory.asStateFlow()

    private val _sortOption = MutableStateFlow(ArticleSortOption.LATEST)
    val sortOption: StateFlow<ArticleSortOption> = _sortOption.asStateFlow()

    private var fetchJob: Job? = null
    private var refreshJob: Job? = null

    private val _openAlertsRequested = MutableStateFlow(false)
    val openAlertsRequested: StateFlow<Boolean> = _openAlertsRequested.asStateFlow()

    fun openAlertsForTopic(topic: String?) {
        val safeTopic = SecurityUtils.sanitizeTopic(topic)
        if (safeTopic != null) {
            followTopic(safeTopic)
        }
        _openAlertsRequested.value = true
    }

    fun consumeOpenAlertsRequest() {
        _openAlertsRequested.value = false
    }

    fun setSortOption(option: ArticleSortOption) {
        _sortOption.value = option
    }

    private val _lastUpdatedTime = MutableStateFlow<String?>(null)
    val lastUpdatedTime: StateFlow<String?> = _lastUpdatedTime.asStateFlow()

    private val _refreshEvent = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val refreshEvent: SharedFlow<Boolean> = _refreshEvent.asSharedFlow()

    val topicAlertSettings: StateFlow<TopicAlertsSettings> = topicAlertsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TopicAlertsSettings())

    private val _latestSpikes = MutableStateFlow<List<TrendSpikeAlert>>(emptyList())
    val latestSpikes: StateFlow<List<TrendSpikeAlert>> = _latestSpikes.asStateFlow()

    private val _isCheckingTrends = MutableStateFlow(false)
    val isCheckingTrends: StateFlow<Boolean> = _isCheckingTrends.asStateFlow()

    val trendMetrics: StateFlow<List<TopicTrendMetric>> = combine(
        _homeState,
        topicAlertSettings
    ) { state, settings ->
        val articles = (state as? NewsUiState.Success)?.articles.orEmpty()
        val chartTopics = (listOf("AI", "Space", "Economy", "Sports", "Tech") + settings.followedTopics)
            .distinctBy { it.lowercase() }
            .take(5)
        TrendSpikeDetector.computeTrendMetrics(
            topics = chartTopics,
            articles = articles,
            baselines = settings.baselines
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _aiSearchState = MutableStateFlow("")
    val aiSearchState: StateFlow<String> = _aiSearchState.asStateFlow()

    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    private val _isDarkMode = MutableStateFlow<Boolean?>(null)
    val isDarkMode: StateFlow<Boolean?> = _isDarkMode.asStateFlow()

    fun toggleDarkMode(currentIsDark: Boolean) {
        _isDarkMode.value = !currentIsDark
    }

    val favorites: StateFlow<List<Article>> = repository.getFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _translatedArticles = MutableStateFlow<Map<String, Article>>(emptyMap())
    val translatedArticles: StateFlow<Map<String, Article>> = _translatedArticles.asStateFlow()

    private val _translatingUrls = MutableStateFlow<Set<String>>(emptySet())
    val translatingUrls: StateFlow<Set<String>> = _translatingUrls.asStateFlow()

    private var tts: TextToSpeech? = null
    private val _speakingUrl = MutableStateFlow<String?>(null)
    val speakingUrl: StateFlow<String?> = _speakingUrl.asStateFlow()

    val favoriteUrls: StateFlow<Set<String>> = repository.getFavorites()
        .map { articles -> articles.map { it.url }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _articleSummaries = MutableStateFlow<Map<String, String>>(emptyMap())
    val articleSummaries: StateFlow<Map<String, String>> = _articleSummaries.asStateFlow()

    private val _summarizingUrls = MutableStateFlow<Set<String>>(emptySet())
    val summarizingUrls: StateFlow<Set<String>> = _summarizingUrls.asStateFlow()

    private val _articleSentiments = MutableStateFlow<Map<String, ArticleSentiment>>(emptyMap())
    val articleSentiments: StateFlow<Map<String, ArticleSentiment>> = _articleSentiments.asStateFlow()

    private val _analyzingSentimentUrls = MutableStateFlow<Set<String>>(emptySet())
    val analyzingSentimentUrls: StateFlow<Set<String>> = _analyzingSentimentUrls.asStateFlow()

    private val interstitialPolicy = FeedInterstitialPolicy()
    private val _interstitialTriggerCount = MutableStateFlow(0)
    val interstitialTriggerCount: StateFlow<Int> = _interstitialTriggerCount.asStateFlow()

    private val _interstitialRequests = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val interstitialRequests: SharedFlow<Int> = _interstitialRequests.asSharedFlow()

    fun onFeedArticlesViewed(
        maxArticleNumberViewed: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (interstitialPolicy.shouldTrigger(maxArticleNumberViewed, nowMs)) {
            interstitialPolicy.recordTriggered(maxArticleNumberViewed, nowMs)
            _interstitialTriggerCount.value += 1
            _interstitialRequests.tryEmit(maxArticleNumberViewed)
            return true
        }
        return false
    }

    init {
        runCatching {
            tts = TextToSpeech(application) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId?.startsWith("TTS_") == true) {
                                val url = utteranceId.removePrefix("TTS_")
                                if (_speakingUrl.value == url) {
                                    _speakingUrl.value = null
                                }
                            }
                        }

                        override fun onError(utteranceId: String?) {
                            _speakingUrl.value = null
                        }
                    })
                }
            }
        }
        fetchNews("general")
    }

    fun speakArticle(article: Article) {
        if (_speakingUrl.value == article.url) {
            tts?.stop()
            _speakingUrl.value = null
        } else {
            val textToRead = "${article.title ?: ""}. ${article.description ?: ""}"
            if (textToRead.isNotBlank()) {
                tts?.stop()
                tts?.speak(textToRead, TextToSpeech.QUEUE_FLUSH, null, "TTS_${article.url}")
                _speakingUrl.value = article.url
            }
        }
    }

    fun translateArticle(article: Article, targetLanguage: String) {
        if (_translatingUrls.value.contains(article.url)) return

        viewModelScope.launch {
            _translatingUrls.value = _translatingUrls.value + article.url
            try {
                val translatedTitle = repository.translateText(article.title ?: "", targetLanguage)
                val translatedDesc = article.description?.let { repository.translateText(it, targetLanguage) }

                val translatedArticle = article.copy(
                    title = translatedTitle,
                    description = translatedDesc
                )

                _translatedArticles.value = _translatedArticles.value.toMutableMap().apply {
                    put(article.url, translatedArticle)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                e.printStackTrace()
            } finally {
                _translatingUrls.value = _translatingUrls.value - article.url
            }
        }
    }

    fun hasGeminiApiKey(): Boolean = repository.hasLiveGeminiApiKey()

    fun analyzeSentimentForArticle(article: Article) {
        if (article.url.isBlank() ||
            _articleSentiments.value.containsKey(article.url) ||
            _analyzingSentimentUrls.value.contains(article.url) ||
            !repository.hasLiveGeminiApiKey()
        ) {
            return
        }
        analyzeSentimentsAsync(listOf(article))
    }

    fun analyzeSentimentsForArticles(articles: List<Article>) {
        analyzeSentimentsAsync(articles)
    }

    private fun analyzeSentimentsAsync(articles: List<Article>) {
        if (!repository.hasLiveGeminiApiKey()) return
        val pending = articles.filter {
            it.url.isNotBlank() &&
                !_articleSentiments.value.containsKey(it.url) &&
                !_analyzingSentimentUrls.value.contains(it.url)
        }
        if (pending.isEmpty()) return

        val pendingUrls = pending.map { it.url }.toSet()
        viewModelScope.launch {
            _analyzingSentimentUrls.value = _analyzingSentimentUrls.value + pendingUrls
            try {
                val analyzed = repository.analyzeArticlesSentiment(pending)
                if (analyzed.isNotEmpty()) {
                    _articleSentiments.value = _articleSentiments.value + analyzed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep UI responsive if Gemini sentiment request fails
            } finally {
                _analyzingSentimentUrls.value = _analyzingSentimentUrls.value - pendingUrls
            }
        }
    }

    fun summarizeArticle(article: Article) {
        if (_summarizingUrls.value.contains(article.url) || _articleSummaries.value.containsKey(article.url)) return

        viewModelScope.launch {
            _summarizingUrls.value = _summarizingUrls.value + article.url
            try {
                val summary = repository.summarizeArticleContent(article)
                _articleSummaries.value = _articleSummaries.value.toMutableMap().apply {
                    put(article.url, summary)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                e.printStackTrace()
            } finally {
                _summarizingUrls.value = _summarizingUrls.value - article.url
            }
        }
    }

    fun fetchNews(category: String) {
        val normalized = category.ifBlank { "general" }.lowercase()
        _currentCategory.value = normalized
        fetchJob?.cancel()
        refreshJob?.cancel()
        _isRefreshing.value = false
        fetchJob = viewModelScope.launch {
            _homeState.value = NewsUiState.Loading
            try {
                val result = repository.fetchTopHeadlinesResult(normalized)
                if (_currentCategory.value != normalized) return@launch
                _homeState.value = NewsUiState.Success(result.articles)
                _isOfflineMode.value = result.isOfflineFallback
                _lastUpdatedTime.value = formatCurrentTime()
                if (result.articles.isNotEmpty()) {
                    analyzeSentimentsAsync(result.articles)
                }
                if (!result.isOfflineFallback && result.articles.isNotEmpty()) {
                    evaluateSpikesAsync(result.articles)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (_currentCategory.value == normalized) {
                    _homeState.value = NewsUiState.Error("Failed to fetch news: ${SecurityUtils.sanitizeErrorMessage(e)}")
                }
            }
        }
    }

    fun refreshNews() {
        if (_isRefreshing.value) return
        val category = _currentCategory.value
        refreshJob = viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val result = repository.fetchTopHeadlinesResult(if (category == "general") null else category)
                if (_currentCategory.value != category) return@launch
                if (result.articles.isNotEmpty() || _homeState.value !is NewsUiState.Success) {
                    _homeState.value = NewsUiState.Success(result.articles)
                }
                _isOfflineMode.value = result.isOfflineFallback
                _lastUpdatedTime.value = formatCurrentTime()
                _refreshEvent.tryEmit(!result.isOfflineFallback)
                if (result.articles.isNotEmpty()) {
                    analyzeSentimentsAsync(result.articles)
                }
                if (!result.isOfflineFallback && result.articles.isNotEmpty()) {
                    evaluateSpikesAsync(result.articles)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (_currentCategory.value == category && _homeState.value !is NewsUiState.Success) {
                    _homeState.value = NewsUiState.Error("Failed to fetch news: ${SecurityUtils.sanitizeErrorMessage(e)}")
                }
                _refreshEvent.tryEmit(false)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private fun evaluateSpikesAsync(articles: List<Article>) {
        viewModelScope.launch {
            try {
                val spikes = repository.evaluateTrendSpikes(
                    context = getApplication(),
                    topicAlertsPreferences = topicAlertsPreferences,
                    articles = articles
                )
                if (spikes.isNotEmpty()) {
                    _latestSpikes.value = spikes
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-critical background trend check failure
            }
        }
    }

    fun setBreakingAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            topicAlertsPreferences.setAlertsEnabled(enabled)
        }
    }

    fun toggleFollowTopic(topic: String) {
        viewModelScope.launch {
            topicAlertsPreferences.toggleTopic(topic)
        }
    }

    fun followTopic(topic: String) {
        viewModelScope.launch {
            topicAlertsPreferences.followTopic(topic)
        }
    }

    fun checkBreakingTrendsNow() {
        if (_isCheckingTrends.value) return
        viewModelScope.launch {
            _isCheckingTrends.value = true
            try {
                val articles = (_homeState.value as? NewsUiState.Success)?.articles.orEmpty()
                val spikes = repository.evaluateTrendSpikes(
                    context = getApplication(),
                    topicAlertsPreferences = topicAlertsPreferences,
                    articles = articles,
                    forceSearchTopics = true
                )
                _latestSpikes.value = spikes
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep existing spike state on failure
            } finally {
                _isCheckingTrends.value = false
            }
        }
    }

    fun searchWithAI(query: String) {
        val safeQuery = SecurityUtils.sanitizeSearchQuery(query)
        if (safeQuery.isBlank()) return
        viewModelScope.launch {
            _isAiLoading.value = true
            try {
                _aiSearchState.value = repository.searchNewsWithAI(safeQuery)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _aiSearchState.value = "Error: ${SecurityUtils.sanitizeErrorMessage(e)}"
            } finally {
                _isAiLoading.value = false
            }
        }
    }

    fun toggleFavorite(article: Article, isCurrentlyFav: Boolean) {
        viewModelScope.launch {
            try {
                repository.toggleFavorite(article, isCurrentlyFav)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep UI state stable on transient DB failure
            }
        }
    }

    private fun formatCurrentTime(): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date())
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
    }
}
