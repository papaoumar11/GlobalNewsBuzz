package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.notifications.TopicTrendMetric

data class TrendData(val keyword: String, val popularity: Float, val surgePercent: Int = 0)

@Composable
fun TrendsChart(
    modifier: Modifier = Modifier,
    metrics: List<TopicTrendMetric> = emptyList(),
    followedTopics: Set<String> = emptySet(),
    onToggleFollow: ((String) -> Unit)? = null
) {
    val data = remember(metrics) {
        if (metrics.isNotEmpty()) {
            metrics.map { TrendData(it.topic, it.popularityFraction, it.surgePercent) }
        } else {
            listOf(
                TrendData("AI", 0.9f),
                TrendData("Space", 0.7f),
                TrendData("Economy", 0.5f),
                TrendData("Sports", 0.8f),
                TrendData("Tech", 1.0f)
            )
        }
    }

    var selectedIndex by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp)
            .testTag("trends_chart")
    ) {
        Text(
            text = "Top Trending Topics (24h)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val selected = selectedIndex?.let { data.getOrNull(it) }
        if (selected != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val surgeLabel = if (selected.surgePercent > 0) {
                    "+${selected.surgePercent}% Surge"
                } else {
                    "${(selected.popularity * 100).toInt()}% Share"
                }
                Text(
                    text = "${selected.keyword}: $surgeLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (onToggleFollow != null) {
                    val isFollowing = followedTopics.any { it.equals(selected.keyword, ignoreCase = true) }
                    AssistChip(
                        onClick = { onToggleFollow(selected.keyword) },
                        label = { Text(if (isFollowing) "Following" else "Follow") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isFollowing) {
                                    Icons.Filled.NotificationsActive
                                } else {
                                    Icons.Outlined.Notifications
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val defaultBarColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            val selectedBarColor = MaterialTheme.colorScheme.primary
            val axisColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(data.size) {
                        detectTapGestures { offset ->
                            val canvasWidth = size.width
                            val barSpacing = 16.dp.toPx()
                            val totalBars = data.size.coerceAtLeast(1)
                            val availableWidth = canvasWidth - (barSpacing * (totalBars - 1))
                            val barWidth = (availableWidth / totalBars).coerceAtLeast(1f)
                            val step = barWidth + barSpacing
                            if (step > 0f) {
                                val tappedIndex = (offset.x / step).toInt()
                                if (tappedIndex in data.indices) {
                                    selectedIndex = tappedIndex
                                }
                            }
                        }
                    }
            ) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                val barSpacing = 16.dp.toPx()
                val totalBars = data.size.coerceAtLeast(1)
                val availableWidth = canvasWidth - (barSpacing * (totalBars - 1))
                val barWidth = (availableWidth / totalBars).coerceAtLeast(1f)

                drawLine(
                    color = axisColor,
                    start = Offset(0f, canvasHeight),
                    end = Offset(canvasWidth, canvasHeight),
                    strokeWidth = 2.dp.toPx()
                )

                data.forEachIndexed { index, trend ->
                    val barHeight = canvasHeight * trend.popularity
                    val xPos = index * (barWidth + barSpacing)
                    val yPos = canvasHeight - barHeight
                    val color = if (selectedIndex == index) selectedBarColor else defaultBarColor

                    drawRoundRect(
                        color = color,
                        topLeft = Offset(xPos, yPos),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            data.forEach { trend ->
                Text(
                    text = trend.keyword,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
