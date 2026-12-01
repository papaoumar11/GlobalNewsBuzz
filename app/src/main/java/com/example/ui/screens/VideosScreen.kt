package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R

data class VideoItem(
    val id: Int,
    val title: String,
    val author: String,
    val imageUrl: String,
    val likesCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen() {
    val videos = remember {
        listOf(
            VideoItem(1, "Breaking News: AI Breakthrough", "@tech_news", "https://images.unsplash.com/photo-1620712943543-bcc4688e7485?q=80&w=1000", 1240),
            VideoItem(2, "Market Update: Global Trends", "@finance_daily", "https://images.unsplash.com/photo-1611974789855-9c2a0a7236a3?q=80&w=1000", 850),
            VideoItem(3, "SpaceX Latest Launch Highlights", "@space_exploration", "https://images.unsplash.com/photo-1517976487492-5750f3195933?q=80&w=1000", 2400),
            VideoItem(4, "Tech Review: Next Gen Gadgets", "@gadget_guru", "https://images.unsplash.com/photo-1498049794561-7780e7231661?q=80&w=1000", 1500),
            VideoItem(5, "Climate Summit Key Moments", "@earth_matters", "https://images.unsplash.com/photo-1470071131384-001b85755536?q=80&w=1000", 3000)
        )
    }

    var likedVideoIds by remember { mutableStateOf(emptySet<Int>()) }
    val pagerState = rememberPagerState(pageCount = { videos.size })
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val video = videos[page]
            val isLiked = likedVideoIds.contains(video.id)
            VideoPlayerItem(
                video = video,
                isLiked = isLiked,
                onToggleLike = {
                    likedVideoIds = if (isLiked) {
                        likedVideoIds - video.id
                    } else {
                        likedVideoIds + video.id
                    }
                },
                onShare = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, "${video.title} — ${video.author}")
                        type = "text/plain"
                    }
                    runCatching { context.startActivity(Intent.createChooser(sendIntent, null)) }
                }
            )
        }

        TopAppBar(
            title = { Text("News Shorts", color = Color.White, fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )
    }
}

@Composable
fun VideoPlayerItem(
    video: VideoItem,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onShare: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = video.imageUrl,
            contentDescription = video.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = 0.8f
        )

        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier
                .size(80.dp)
                .align(Alignment.Center)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
                .padding(end = 72.dp)
        ) {
            Text(
                text = video.author,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = video.title,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val displayLikes = video.likesCount + if (isLiked) 1 else 0
            VideoActionItem(
                icon = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                text = displayLikes.toString(),
                contentDescription = if (isLiked) {
                    stringResource(R.string.videos_unlike)
                } else {
                    stringResource(R.string.videos_like)
                },
                tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                onClick = onToggleLike
            )
            Spacer(modifier = Modifier.height(16.dp))
            VideoActionItem(
                icon = Icons.Default.Share,
                text = stringResource(R.string.videos_share),
                contentDescription = stringResource(R.string.videos_share),
                tint = Color.White,
                onClick = onShare
            )
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun VideoActionItem(
    icon: ImageVector,
    text: String,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall
        )
    }
}