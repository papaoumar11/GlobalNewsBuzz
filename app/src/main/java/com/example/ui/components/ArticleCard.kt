package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.SentimentDissatisfied
import androidx.compose.material.icons.filled.SentimentNeutral
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.api.Article
import com.example.api.ArticleSentiment
import com.example.security.SecurityUtils
import com.example.viewmodel.MainViewModel
import kotlin.math.ceil
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleCard(
    article: Article,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val favoriteUrls by viewModel.favoriteUrls.collectAsStateWithLifecycle()
    val isFavorite = favoriteUrls.contains(article.url)
    val translatedArticles by viewModel.translatedArticles.collectAsStateWithLifecycle()
    val translatingUrls by viewModel.translatingUrls.collectAsStateWithLifecycle()

    val displayArticle = translatedArticles[article.url] ?: article
    val isTranslating = translatingUrls.contains(article.url)

    val speakingUrl by viewModel.speakingUrl.collectAsStateWithLifecycle()
    val isSpeaking = speakingUrl == article.url

    val articleSummaries by viewModel.articleSummaries.collectAsStateWithLifecycle()
    val summarizingUrls by viewModel.summarizingUrls.collectAsStateWithLifecycle()

    val summary = articleSummaries[article.url]
    val isSummarizing = summarizingUrls.contains(article.url)
    val articleSentiments by viewModel.articleSentiments.collectAsStateWithLifecycle()
    val analyzingSentimentUrls by viewModel.analyzingSentimentUrls.collectAsStateWithLifecycle()
    val sentiment = articleSentiments[article.url]
    val isAnalyzingSentiment = analyzingSentimentUrls.contains(article.url)

    var showSummary by remember { mutableStateOf(false) }
    var showReaderSheet by remember { mutableStateOf(false) }

    var showLanguageMenu by remember { mutableStateOf(false) }
    val languages = listOf("Spanish", "French", "German", "Japanese", "Arabic")
    val context = LocalContext.current
    val safeArticleUri = remember(displayArticle.url) { SecurityUtils.sanitizeWebUrl(displayArticle.url) }
    val safeShareUrl = remember(displayArticle.url) { SecurityUtils.sanitizeShareUrl(displayArticle.url) }
    val safeImageUrl = remember(displayArticle.urlToImage) {
        SecurityUtils.sanitizeWebUrl(displayArticle.urlToImage)?.toString()
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { showReaderSheet = true }
            .testTag("article_card"),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            if (!safeImageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = safeImageUrl,
                    contentDescription = displayArticle.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                )
            }

            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = displayArticle.source?.name ?: "News",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = displayArticle.title ?: "No Title",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (sentiment != null) {
                        SentimentTag(sentiment = sentiment)
                    } else if (isAnalyzingSentiment) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("article_sentiment_loading")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp
                                )
                                Text(
                                    text = stringResource(R.string.sentiment_analyzing),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (!displayArticle.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = displayArticle.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val wordCount = (displayArticle.content ?: displayArticle.description ?: "")
                    .split("\\s+".toRegex())
                    .count { it.isNotBlank() }
                val readingTimeMin = max(1, ceil(wordCount / 200.0).toInt())

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!displayArticle.publishedAt.isNullOrBlank()) {
                        Text(
                            text = displayArticle.publishedAt.take(10),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "$readingTimeMin min read",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        IconButton(
                            onClick = {
                                if (!isSummarizing) {
                                    if (summary == null) {
                                        viewModel.summarizeArticle(article)
                                        showSummary = true
                                    } else {
                                        showSummary = !showSummary
                                    }
                                }
                            },
                            modifier = Modifier.testTag("article_summarize_button")
                        ) {
                            if (isSummarizing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = "AI Summarize",
                                    tint = if (summary != null && showSummary) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { if (!isTranslating) showLanguageMenu = true },
                            modifier = Modifier.testTag("article_translate_button")
                        ) {
                            if (isTranslating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Translate,
                                    contentDescription = "Translate",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showLanguageMenu,
                            onDismissRequest = { showLanguageMenu = false }
                        ) {
                            languages.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang) },
                                    onClick = {
                                        showLanguageMenu = false
                                        viewModel.translateArticle(article, lang)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            val shareText = safeShareUrl ?: (displayArticle.title ?: "")
                            if (shareText.isNotBlank()) {
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                    type = "text/plain"
                                }
                                val shareIntent = Intent.createChooser(sendIntent, null)
                                runCatching { context.startActivity(shareIntent) }
                            }
                        },
                        enabled = safeShareUrl != null || !displayArticle.title.isNullOrBlank(),
                        modifier = Modifier.testTag("article_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { viewModel.speakArticle(article) },
                        modifier = Modifier.testTag("article_speak_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read Aloud",
                            tint = if (isSpeaking) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    IconButton(
                        onClick = { viewModel.toggleFavorite(displayArticle, isFavorite) },
                        modifier = Modifier.testTag("article_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Outlined.FavoriteBorder
                            },
                            contentDescription = "Favorite",
                            tint = if (isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                AnimatedVisibility(visible = showSummary && summary != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ai_summary_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = summary ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showReaderSheet) {
        ModalBottomSheet(
            onDismissRequest = { showReaderSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("article_reader_sheet")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayArticle.source?.name ?: "News",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { showReaderSheet = false }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.article_close)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = displayArticle.title ?: "No Title",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (sentiment != null) {
                        SentimentTag(sentiment = sentiment)
                    } else if (viewModel.hasGeminiApiKey() && !isAnalyzingSentiment) {
                        AssistChip(
                            onClick = { viewModel.analyzeSentimentForArticle(article) },
                            label = { Text(stringResource(R.string.sentiment_analyze_action)) },
                            modifier = Modifier.testTag("reader_analyze_sentiment_button")
                        )
                    }
                }

                if (!displayArticle.publishedAt.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = displayArticle.publishedAt.take(10),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                val bodyText = displayArticle.content?.takeIf { it.isNotBlank() }
                    ?: displayArticle.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.article_no_content)
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(20.dp))

                if (safeArticleUri != null) {
                    Button(
                        onClick = {
                            val browserIntent = Intent(Intent.ACTION_VIEW, safeArticleUri).apply {
                                addCategory(Intent.CATEGORY_BROWSABLE)
                            }
                            runCatching { context.startActivity(browserIntent) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_full_article_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.article_open_browser))
                    }
                }
            }
        }
    }
}

@Composable
fun SentimentTag(
    sentiment: ArticleSentiment,
    modifier: Modifier = Modifier
) {
    val labelText = when (sentiment) {
        ArticleSentiment.POSITIVE -> stringResource(R.string.sentiment_positive)
        ArticleSentiment.NEGATIVE -> stringResource(R.string.sentiment_negative)
        ArticleSentiment.NEUTRAL -> stringResource(R.string.sentiment_neutral)
    }
    val containerColor = when (sentiment) {
        ArticleSentiment.POSITIVE -> MaterialTheme.colorScheme.tertiaryContainer
        ArticleSentiment.NEGATIVE -> MaterialTheme.colorScheme.errorContainer
        ArticleSentiment.NEUTRAL -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (sentiment) {
        ArticleSentiment.POSITIVE -> MaterialTheme.colorScheme.onTertiaryContainer
        ArticleSentiment.NEGATIVE -> MaterialTheme.colorScheme.onErrorContainer
        ArticleSentiment.NEUTRAL -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val icon = when (sentiment) {
        ArticleSentiment.POSITIVE -> Icons.Filled.SentimentSatisfied
        ArticleSentiment.NEGATIVE -> Icons.Filled.SentimentDissatisfied
        ArticleSentiment.NEUTRAL -> Icons.Filled.SentimentNeutral
    }
    val semanticsLabel = stringResource(R.string.sentiment_tag_desc, labelText)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        modifier = modifier
            .semantics { contentDescription = semanticsLabel }
            .testTag("article_sentiment_tag_${sentiment.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}
