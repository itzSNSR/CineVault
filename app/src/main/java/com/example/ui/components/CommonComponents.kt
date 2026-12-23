package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MovieSubject
import com.example.ui.components.CineVaultMorphLoader
import com.example.ui.theme.Appearance
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.PosterLayout
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.systemAnimationsEnabled

fun Modifier.shimmerEffect(): Modifier = composed {
    val context = LocalContext.current
    val palette = Appearance.palette
    val animate = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    val base = palette.surfaceElevated
    if (!animate) {
        return@composed background(base)
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val startOffsetX by transition.animateFloat(
        initialValue = -2 * size.width.toFloat(),
        targetValue = 2 * size.width.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )
    val highlight = if (Appearance.resolvedDark) Color(0xFF2E2E36) else Color(0xFFFFFFFF)

    background(
        brush = Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(startOffsetX, 0f),
            end = Offset(startOffsetX + size.width.toFloat(), size.height.toFloat())
        )
    ).onGloballyPositioned {
        size = it.size
    }
}

@Composable
fun DashboardShimmerScreen() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(122.dp),
                contentAlignment = Alignment.Center
            ) {
                CineVaultMorphLoader(size = 76.dp)
            }
        }

        // Shimmer Hero Banner Placeholder
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(350.dp)
                    .shimmerEffect()
            ) {
                // Bottom shading gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ObsidianDark)
                            )
                        )
                )

                // Text lines placeholders
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(80.dp)
                            .height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row {
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shimmerEffect()
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shimmerEffect()
                        )
                    }
                }
            }
        }

        // Shimmer Category Row Placeholders (3 Rows)
        items(3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                // Category Title placeholder
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .width(140.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .shimmerEffect()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Horizontal scroll of card placeholders
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(5) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .width(110.dp)
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .shimmerEffect()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(90.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .shimmerEffect()
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .shimmerEffect()
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MovieGridItem(
    movie: MovieSubject,
    modifier: Modifier = Modifier,
    showRating: Boolean = false,
    availabilityLabel: String? = null,
    onWatchLater: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val compact = Appearance.posterLayout == PosterLayout.COMPACT
    val sizedModifier = if (modifier == Modifier) {
        Modifier.width(if (compact) 92.dp else 110.dp)
    } else {
        modifier
    }
    val verticalGap = if (compact) 3.dp else 6.dp
    val hasMenu = onWatchLater != null || onShare != null
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = sizedModifier.then(
                if (hasMenu) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = { menuOpen = true }
                    )
                } else {
                    Modifier.clickable { onClick() }
                }
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Appearance.palette.surfaceElevated)
            ) {
                val optimalPosterUrl = androidx.compose.runtime.remember(movie.poster) {
                    com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 360)
                }
                val placeholderColor = androidx.compose.runtime.remember(movie.averageHue) {
                    com.example.util.ImageOptimizer.parseAverageHue(movie.averageHue)
                }
                val placeholderPainter = androidx.compose.runtime.remember(movie.blurHash, placeholderColor) {
                    com.example.util.ImageOptimizer.getBlurHashPainter(movie.blurHash, 20, 20)
                        ?: androidx.compose.ui.graphics.painter.ColorPainter(placeholderColor)
                }

                AsyncImage(
                    model = coil.request.ImageRequest.Builder(LocalContext.current)
                        .data(optimalPosterUrl)
                        .memoryCacheKey(optimalPosterUrl)
                        .diskCacheKey(optimalPosterUrl)
                        .size(width = 330, height = 480)
                        .precision(coil.size.Precision.INEXACT)
                        .crossfade(false)
                        .build(),
                    contentDescription = movie.name,
                    contentScale = ContentScale.Crop,
                    placeholder = placeholderPainter,
                    error = placeholderPainter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(verticalGap))
            Text(
                text = movie.name,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 1.dp)
            )
            if (!availabilityLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                val isReleased = availabilityLabel.equals("Released", ignoreCase = true)
                Text(
                    text = availabilityLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isReleased) Color(0xFF16A34A) else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 1.dp)
                )
            } else if (!compact && !movie.year.isNullOrBlank() && movie.year != "Not available") {
                Text(
                    text = movie.year,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 1.dp)
                )
            }
        }
        if (hasMenu) {
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = Appearance.palette.surface,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (onWatchLater != null) {
                    DropdownMenuItem(
                        text = { Text("Watch Later", color = TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.BookmarkAdd, null, tint = Appearance.accentContent, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onWatchLater()
                        }
                    )
                }
                if (onShare != null) {
                    DropdownMenuItem(
                        text = { Text("Share", color = TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.Share, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        }
                    )
                }
            }
        }
    }
}

fun formatTime(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

