package com.example.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ads.AdMobConfig
import com.example.ads.InterstitialAdManager
import com.example.ads.findActivity
import com.example.data.ArticleSortOption
import com.example.data.NewsCategories
import com.example.ui.components.AdMobBannerAd
import com.example.ui.components.ArticleCard
import com.example.ui.components.SkeletonArticleCard
import com.example.ui.components.TopicAlertsSheet
import com.example.ui.components.TrendsChart
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NewsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    interstitialAdManager: InterstitialAdManager? = null
) {
    val context = LocalContext.current
    val resolvedInterstitialManager = interstitialAdManager ?: remember { InterstitialAdManager() }

    val uiState by viewModel.homeState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOfflineMode by viewModel.isOfflineMode.collectAsStateWithLifecycle()
    val currentCategory by viewModel.currentCategory.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val lastUpdatedTime by viewModel.lastUpdatedTime.collectAsStateWithLifecycle()
    val isDarkModeOverrides by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val topicAlertSettings by viewModel.topicAlertSettings.collectAsStateWithLifecycle()
    val latestSpikes by viewModel.latestSpikes.collectAsStateWithLifecycle()
    val trendMetrics by viewModel.trendMetrics.collectAsStateWithLifecycle()
    val isCheckingTrends by viewModel.isCheckingTrends.collectAsStateWithLifecycle()
    val openAlertsRequested by viewModel.openAlertsRequested.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAlertsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openAlertsRequested) {
        if (openAlertsRequested) {
            showAlertsSheet = true
            viewModel.consumeOpenAlertsRequest()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val pullToRefreshState = rememberPullToRefreshState()

    val updatedMessage = stringResource(R.string.feed_updated_message)
    val errorMessage = stringResource(R.string.feed_refresh_error)

    LaunchedEffect(resolvedInterstitialManager) {
        resolvedInterstitialManager.loadAd(context)
    }

    LaunchedEffect(viewModel, resolvedInterstitialManager) {
        viewModel.interstitialRequests.collect {
            val activity = context.findActivity()
            if (activity != null) {
                resolvedInterstitialManager.showIfReady(activity)
            } else {
                resolvedInterstitialManager.loadAd(context)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshEvent.collect { succeeded ->
            snackbarHostState.showSnackbar(
                message = if (succeeded) updatedMessage else errorMessage,
                duration = SnackbarDuration.Short
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                ),
                actions = {
                    val isSystemDark = isSystemInDarkTheme()
                    val useDarkTheme = isDarkModeOverrides ?: isSystemDark

                    IconButton(
                        onClick = { showAlertsSheet = true },
                        modifier = Modifier.testTag("topic_alerts_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (latestSpikes.isNotEmpty()) {
                                    Badge { Text(latestSpikes.size.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (topicAlertSettings.alertsEnabled) {
                                    Icons.Filled.NotificationsActive
                                } else {
                                    Icons.Outlined.Notifications
                                },
                                contentDescription = stringResource(R.string.alerts_button_desc),
                                tint = if (topicAlertSettings.alertsEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.refreshNews() },
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.refresh_news)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.toggleDarkMode(useDarkTheme) },
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (useDarkTheme) Icons.Filled.WbSunny else Icons.Filled.DarkMode,
                            contentDescription = stringResource(R.string.toggle_theme)
                        )
                    }
                }
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.search_news_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("search_news_input"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.search_news_label)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(R.string.clear_search)
                            )
                        }
                    }
                },
                shape = MaterialTheme.shapes.medium
            )

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_filter_row"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = NewsCategories.all,
                    key = { it.key }
                ) { category ->
                    val isSelected = currentCategory.equals(category.key, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (!isSelected) {
                                viewModel.fetchNews(category.key)
                            }
                        },
                        label = { Text(stringResource(category.labelRes)) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Filled.Check else category.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("category_chip_${category.key}")
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    AssistChip(
                        onClick = { showSortMenu = true },
                        label = {
                            Text(
                                text = stringResource(
                                    R.string.sort_label,
                                    stringResource(sortOption.labelRes)
                                ),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("sort_filter_chip")
                    )

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        ArticleSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(option.labelRes)) },
                                trailingIcon = if (sortOption == option) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    viewModel.setSortOption(option)
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("sort_option_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                val formattedUpdated = lastUpdatedTime
                Text(
                    text = if (formattedUpdated != null) {
                        stringResource(R.string.updated_at_format, formattedUpdated)
                    } else {
                        stringResource(R.string.pull_to_refresh_hint)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isOfflineMode) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("home_offline_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.offline_cached_banner),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refreshNews() },
                state = pullToRefreshState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pull_to_refresh_box"),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullToRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                when (val state = uiState) {
                    is NewsUiState.Loading -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(5) {
                                SkeletonArticleCard()
                            }
                        }
                    }

                    is NewsUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.refreshNews() },
                                modifier = Modifier.testTag("retry_button")
                            ) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }

                    is NewsUiState.Success -> {
                        val displayedArticles = remember(state.articles, searchQuery, sortOption) {
                            val filtered = if (searchQuery.isBlank()) {
                                state.articles
                            } else {
                                state.articles.filter {
                                    (it.title?.contains(searchQuery, ignoreCase = true) == true) ||
                                        (it.description?.contains(searchQuery, ignoreCase = true) == true)
                                }
                            }
                            when (sortOption) {
                                ArticleSortOption.LATEST -> filtered.sortedByDescending { it.publishedAt ?: "" }
                                ArticleSortOption.OLDEST -> filtered.sortedBy { it.publishedAt ?: "" }
                                ArticleSortOption.SOURCE -> filtered.sortedBy {
                                    (it.source?.name ?: "").lowercase()
                                }
                            }
                        }

                        val listState = rememberLazyListState()

                        LaunchedEffect(listState, displayedArticles) {
                            snapshotFlow {
                                listState.layoutInfo.visibleItemsInfo
                                    .mapNotNull { info ->
                                        (info.key as? String)
                                            ?.substringBefore('_')
                                            ?.toIntOrNull()
                                            ?.plus(1)
                                    }
                                    .maxOrNull() ?: 0
                            }.collect { maxArticleViewed ->
                                if (maxArticleViewed > 0) {
                                    viewModel.onFeedArticlesViewed(maxArticleViewed)
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("news_feed_list"),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item(key = "trends_chart") {
                                TrendsChart(
                                    metrics = trendMetrics,
                                    followedTopics = topicAlertSettings.followedTopics,
                                    onToggleFollow = { topic -> viewModel.toggleFollowTopic(topic) }
                                )
                            }

                            if (displayedArticles.isEmpty()) {
                                item(key = "empty_state") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 32.dp, horizontal = 16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Newspaper,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = if (searchQuery.isNotBlank()) {
                                                stringResource(R.string.no_search_results, searchQuery)
                                            } else {
                                                stringResource(R.string.no_articles_available)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        if (searchQuery.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(12.dp))
                                            TextButton(onClick = { searchQuery = "" }) {
                                                Text(stringResource(R.string.clear_search))
                                            }
                                        }
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = displayedArticles,
                                    key = { index, article -> "${index}_${article.url}" }
                                ) { index, article ->
                                    ArticleCard(article = article, viewModel = viewModel)
                                    if (index == 0) {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        AdMobBannerAd(
                                            adUnitId = AdMobConfig.NEWS_FEED_BANNER_AD_UNIT_ID
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAlertsSheet) {
            TopicAlertsSheet(
                settings = topicAlertSettings,
                latestSpikes = latestSpikes,
                isCheckingTrends = isCheckingTrends,
                onToggleAlerts = { enabled -> viewModel.setBreakingAlertsEnabled(enabled) },
                onToggleTopic = { topic -> viewModel.toggleFollowTopic(topic) },
                onAddTopic = { topic -> viewModel.followTopic(topic) },
                onCheckTrendsNow = { viewModel.checkBreakingTrendsNow() },
                onDismiss = { showAlertsSheet = false }
            )
        }
    }
}
