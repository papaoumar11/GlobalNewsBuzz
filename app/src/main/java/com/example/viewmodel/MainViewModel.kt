package com.example.viewmodel

import android.app.Application
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.Article
import com.example.data.AppDatabase
import com.example.data.NewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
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
        cachedArticleDao = AppDatabase.getDatabase(application).cachedArticleDao()
    )
) : AndroidViewModel(application) {

    private val _homeState = MutableStateFlow<NewsUiState>(NewsUiState.Loading)
    val homeState: StateFlow<NewsUiState> = _homeState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOfflineMode = MutableStateFlow(false)
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()

    private val _currentCategory = MutableStateFlow("general")
    val currentCategory: StateFlow<String> = _currentCategory.asStateFlow()

    private val _lastUpdatedTime = MutableStateFlow<String?>(null)
    val lastUpdatedTime: StateFlow<String?> = _lastUpdatedTime.asStateFlow()

    private val _refreshEvent = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val refreshEvent: SharedFlow<Boolean> = _refreshEvent.asSharedFlow()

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

    val favoriteUrls: StateFlow<Set<String>> = repository.getFavorites()
        .map { articles -> articles.map { it.url }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _articleSummaries = MutableStateFlow<Map<String, String>>(emptyMap())
    val articleSummaries: StateFlow<Map<String, String>> = _articleSummaries.asStateFlow()

    private val _summarizingUrls = MutableStateFlow<Set<String>>(emptySet())
    val summarizingUrls: StateFlow<Set<String>> = _summarizingUrls.asStateFlow()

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
        _currentCategory.value = category
        viewModelScope.launch {
            _homeState.value = NewsUiState.Loading
            try {
                val result = repository.fetchTopHeadlinesResult(if (category == "general") null else category)
                _homeState.value = NewsUiState.Success(result.articles)
                _isOfflineMode.value = result.isOfflineFallback
                _lastUpdatedTime.value = formatCurrentTime()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _homeState.value = NewsUiState.Error("Failed to fetch news: ${e.message}")
            }
        }
    }

    fun refreshNews() {
        if (_isRefreshing.value) return
        val category = _currentCategory.value
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val result = repository.fetchTopHeadlinesResult(if (category == "general") null else category)
                if (result.articles.isNotEmpty() || _homeState.value !is NewsUiState.Success) {
                    _homeState.value = NewsUiState.Success(result.articles)
                }
                _isOfflineMode.value = result.isOfflineFallback
                _lastUpdatedTime.value = formatCurrentTime()
                _refreshEvent.tryEmit(!result.isOfflineFallback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (_homeState.value !is NewsUiState.Success) {
                    _homeState.value = NewsUiState.Error("Failed to fetch news: ${e.message}")
                }
                _refreshEvent.tryEmit(false)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun searchWithAI(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _isAiLoading.value = true
            try {
                _aiSearchState.value = repository.searchNewsWithAI(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _aiSearchState.value = "Error: ${e.message}"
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
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    private fun formatCurrentTime(): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date())
    }

    override fun onCleared() {
        super.onCleared()
        tts?.stop()
        tts?.shutdown()
    }
}
