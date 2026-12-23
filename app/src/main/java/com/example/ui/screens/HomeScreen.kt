package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CategorySection
import com.example.data.model.MovieSubject
import com.example.data.network.OttPlatform
import com.example.data.network.TmdbOttService
import com.example.data.preferences.HomeLayoutPreferences
import com.example.ui.components.DashboardShimmerScreen
import com.example.ui.components.GlassDensity
import com.example.ui.components.LiquidDots
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.MovieGridItem
import com.example.ui.glass.cineBackdropLayer
import com.example.ui.glass.rememberCineLayerBackdrop
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.CineVaultShare
import com.example.util.HomeSectionOrganizer
import com.example.util.LatestAvailability
import com.example.util.LatestAvailabilityChecker
import kotlinx.coroutines.delay

/** Height reserved under the status bar for the floating Home header. */
val HomeFloatingHeaderHeight = 58.dp

@Composable
fun HomeScreen(
    viewModel: MovieViewModel,
    listState: LazyListState = rememberLazyListState(),
    onCustomizeHome: () -> Unit = {}
) {
    val categoryMovies by viewModel.categoryMovies.collectAsState()
    val categorySections by viewModel.categorySections.collectAsState()
    val context = LocalContext.current
    val layoutRevision = HomeLayoutPreferences.revision
    val layoutConfig = remember(viewModel.activeProvider, layoutRevision) {
        HomeLayoutPreferences.getLayout(viewModel.activeProvider)
    }

    var selectedCatalogSection by remember { mutableStateOf<CategorySection?>(null) }
    var selectedOttPlatform by remember { mutableStateOf<OttPlatform?>(null) }

    val organizedSections = remember(categorySections, layoutConfig) {
        HomeSectionOrganizer.organize(categorySections, layout = layoutConfig, includeHidden = false)
    }
    val allEligibleSections = remember(categorySections) {
        HomeSectionOrganizer.organize(categorySections, layout = null, includeHidden = true)
    }

    // Share latest discovered section list with Customize Home screen for this provider.
    LaunchedEffect(allEligibleSections, viewModel.activeProvider) {
        viewModel.updateDiscoveredHomeSections(viewModel.activeProvider, allEligibleSections)
    }

    // Cached availability strictly for the "Latest" section (never blocks Home load).
    val latestAvailabilityMap = remember(viewModel.activeProvider) {
        mutableStateMapOf<String, LatestAvailability>()
    }

    val bannerMovies = remember(categorySections, categoryMovies, organizedSections) {
        val bannerSec = categorySections.firstOrNull {
            it.type.contains("BANNER", ignoreCase = true) || it.title.contains("Banner", ignoreCase = true)
        }
        val filteredBannerItems = bannerSec?.items?.filter { b ->
            b.id.isNotBlank() && b.id != "0" &&
            !b.name.contains("Diwali", ignoreCase = true) &&
            !b.name.contains("Offer", ignoreCase = true) &&
            !b.name.contains("Premium", ignoreCase = true) &&
            !b.name.contains("TV", ignoreCase = true) &&
            !b.name.contains("Join", ignoreCase = true)
        } ?: emptyList()

        when {
            filteredBannerItems.isNotEmpty() -> filteredBannerItems.take(5)
            categoryMovies.isNotEmpty() -> categoryMovies.take(5)
            organizedSections.isNotEmpty() -> organizedSections.first().section.items.take(5)
            else -> emptyList()
        }
    }

    val openCatalogSection = selectedCatalogSection
    val openOttPlatform = selectedOttPlatform
    if (openCatalogSection != null) {
        AllCatalogScreen(
            section = openCatalogSection,
            viewModel = viewModel,
            onBack = { selectedCatalogSection = null }
        )
    } else if (openOttPlatform != null) {
        OttHubScreen(
            platform = openOttPlatform,
            viewModel = viewModel,
            onBack = { selectedOttPlatform = null }
        )
    } else if (viewModel.isDashboardLoading) {
        DashboardShimmerScreen()
    } else {
        val headerTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
            HomeFloatingHeaderHeight
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .cineVaultScreenBackground(),
            contentPadding = PaddingValues(top = headerTopPadding, bottom = 112.dp)
        ) {
            // Featured hero carousel with refined horizontal margins and rounded border.
            if (bannerMovies.isNotEmpty()) {
                item(key = "hero") {
                    FeaturedHeroCarousel(
                        movies = bannerMovies,
                        viewModel = viewModel,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            // Studio / OTT platform shortcuts (MovieBox only) — clean single-layer icons.
            if (!viewModel.isAniFam && !viewModel.isCastle) {
                item(key = "ott_row") {
                    OttPlatformRow(
                        platforms = TmdbOttService.allPlatforms,
                        onPlatformClick = { platform -> selectedOttPlatform = platform }
                    )
                }
            }

            // Refined compact category tabs with comfortable touch targets.
            item(key = "category_tabs") {
                val categories by viewModel.activeCategories.collectAsState()

                LaunchedEffect(categories) {
                    if (categories.isNotEmpty() && categories.none { it.first == viewModel.selectedCategoryTab }) {
                        viewModel.loadCategoryList(categories.first().first)
                    }
                }

                if (categories.size > 1) {
                    HomeCategoryTabs(
                        categories = categories,
                        selectedId = viewModel.selectedCategoryTab,
                        onSelect = { viewModel.loadCategoryList(it) }
                    )
                }
            }

            // 1. Continue Watching (always first content section when non-empty).
            item(key = "continue_watching") {
                ContinueWatching(viewModel)
            }

            // 2..N Organized content shelves.
            if (organizedSections.isNotEmpty() && !(organizedSections.size == 1 && organizedSections.first().displayTitle.equals("Movies", ignoreCase = true))) {
                items(
                    items = organizedSections,
                    key = { "sec_${it.stableId}" }
                ) { entry ->
                    val section = entry.section
                    val uniqueSectionItems = remember(section.items) { section.items.distinctBy { it.id } }

                    // MovieBox availability check stays strictly inside Details; no Coming Soon/Released badges on Home cards.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.displayTitle,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedCatalogSection = section }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "See all",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "See all ${entry.displayTitle}",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(
                                items = uniqueSectionItems,
                                key = { idx, movie -> "${entry.stableId}_${movie.id}_$idx" }
                            ) { _, movie ->
                                MovieGridItem(
                                    movie = movie,
                                    availabilityLabel = null,
                                    onWatchLater = { viewModel.toggleWatchLater(movie) },
                                    onShare = {
                                        CineVaultShare.shareTitle(
                                            context = context,
                                            title = movie.name,
                                            year = movie.year,
                                            provider = CineVaultShare.providerForSubject(movie.id, viewModel.activeProvider),
                                            contentId = movie.id,
                                            type = if (movie.isTvShow) "series" else "movie"
                                        )
                                    }
                                ) {
                                    viewModel.selectSubject(movie)
                                }
                            }
                        }
                    }
                }
            } else {
                val singleList = if (organizedSections.size == 1) organizedSections[0].section.items else categoryMovies
                if (singleList.isNotEmpty()) {
                    val chunked = singleList.distinctBy { it.id }.chunked(3)
                    item(key = "single_spacer") { Spacer(Modifier.height(16.dp)) }
                    itemsIndexed(chunked, key = { idx, row -> "grid_${idx}_${row.firstOrNull()?.id}" }) { _, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { movie ->
                                Box(modifier = Modifier.weight(1f)) {
                                    MovieGridItem(
                                        movie = movie,
                                        modifier = Modifier.fillMaxWidth(),
                                        onWatchLater = { viewModel.toggleWatchLater(movie) },
                                        onShare = {
                                            CineVaultShare.shareTitle(
                                                context = context,
                                                title = movie.name,
                                                year = movie.year,
                                                provider = CineVaultShare.providerForSubject(movie.id, viewModel.activeProvider),
                                                contentId = movie.id
                                            )
                                        }
                                    ) {
                                        viewModel.selectSubject(movie)
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else if (allEligibleSections.isNotEmpty() && organizedSections.isEmpty()) {
                    item(key = "all_hidden_home") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "All Home sections are hidden",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Show one or more sections to see them here.",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(14.dp))
                                TextButton(onClick = onCustomizeHome) {
                                    Text("Customize Home", color = AccentContent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else {
                    item(key = "empty_feed") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 72.dp, bottom = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = "Connection issue",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (viewModel.isCastle) "CASTLE has nothing to show" else "Unable to load feed",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (viewModel.isCastle) {
                                        viewModel.feedError ?: "No content is available in this category"
                                    } else {
                                        "Check your connection or switch provider"
                                    },
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                LiquidGlassButton(
                                    text = "Retry",
                                    icon = Icons.Filled.Refresh,
                                    onClick = { viewModel.loadDashboardContent() },
                                    modifier = Modifier.height(44.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryTabs(
    categories: List<Pair<Int, String>>,
    selectedId: Int,
    onSelect: (Int) -> Unit
) {
    val palette = Appearance.palette
    val accentContent = Appearance.accentContent
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp)
    ) {
        items(categories, key = { it.first }) { cat ->
            val selected = selectedId == cat.first
            Column(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clickable { onSelect(cat.first) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = cat.second,
                    color = if (selected) palette.textPrimary else palette.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(if (selected) 20.dp else 0.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(if (selected) accentContent else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun FeaturedHeroCarousel(
    movies: List<MovieSubject>,
    viewModel: MovieViewModel,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { movies.size })
    val context = LocalContext.current
    val heroAnimationsOn = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }

    LaunchedEffect(pagerState, movies, heroAnimationsOn) {
        if (!heroAnimationsOn || movies.size <= 1) return@LaunchedEffect
        while (true) {
            delay(5000)
            val nextPage = (pagerState.currentPage + 1) % movies.size
            pagerState.animateScrollToPage(nextPage)
        }
    }

    val heroShape = RoundedCornerShape(if (Appearance.isLegacy) 10.dp else 20.dp)
    val heroBorder = if (Appearance.resolvedDark) Color.White.copy(alpha = 0.12f) else Appearance.palette.outline.copy(alpha = 0.8f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(if (Appearance.isMinimal || Appearance.isLegacy) 224.dp else 244.dp)
            .clip(heroShape)
            .border(0.75.dp, heroBorder, heroShape)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val heroMovie = movies[page]
            val heroBackdrop = rememberCineLayerBackdrop()
            val isWatchLater by remember(heroMovie.id) {
                viewModel.isFavoriteFlow(heroMovie.id)
            }.collectAsState(initial = false)

            val hasDedicatedLandscape = remember(heroMovie.backdrop, heroMovie.poster) {
                !heroMovie.backdrop.isNullOrBlank() && heroMovie.backdrop != heroMovie.poster
            }
            val optimalHeroUrl = remember(heroMovie.backdrop, heroMovie.poster) {
                val sourceUrl = heroMovie.backdrop?.ifBlank { null } ?: heroMovie.poster
                com.example.util.ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
            }
            val heroAmbient = remember(heroMovie.averageHue) {
                com.example.util.ImageOptimizer.parseAverageHue(heroMovie.averageHue)
            }
            val heroPlaceholder = remember(heroMovie.blurHash, heroAmbient) {
                com.example.util.ImageOptimizer.getBlurHashPainter(heroMovie.blurHash, 30, 20)
                    ?: androidx.compose.ui.graphics.painter.ColorPainter(heroAmbient)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { viewModel.selectSubject(heroMovie) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .cineBackdropLayer(heroBackdrop)
                ) {
                    if (hasDedicatedLandscape) {
                        AsyncImage(
                            model = coil.request.ImageRequest.Builder(context)
                                .data(optimalHeroUrl)
                                .precision(coil.size.Precision.INEXACT)
                                .crossfade(heroAnimationsOn)
                                .build(),
                            contentDescription = heroMovie.name,
                            placeholder = heroPlaceholder,
                            error = heroPlaceholder,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(0f, -0.25f),
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // Portrait-only fallback: blurred ambient background + top-focused full-width crop so faces stay intact and nothing looks blank.
                        AsyncImage(
                            model = coil.request.ImageRequest.Builder(context)
                                .data(optimalHeroUrl)
                                .precision(coil.size.Precision.INEXACT)
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(20.dp)
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f))
                        )
                        AsyncImage(
                            model = coil.request.ImageRequest.Builder(context)
                                .data(optimalHeroUrl)
                                .precision(coil.size.Precision.INEXACT)
                                .crossfade(heroAnimationsOn)
                                .build(),
                            contentDescription = heroMovie.name,
                            placeholder = heroPlaceholder,
                            error = heroPlaceholder,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(0f, -0.45f),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // Restrained lower gradient strictly for readable title & controls.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0f to Color.Transparent,
                                        0.42f to Color.Transparent,
                                        0.74f to Color.Black.copy(alpha = 0.56f),
                                        1f to Color.Black.copy(alpha = 0.86f)
                                    )
                                )
                            )
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    val validRating = heroMovie.rating?.takeIf {
                        it.isNotBlank() && it != "Not available" && it != "0" && it != "0.0"
                    }
                    val validYear = heroMovie.year?.takeIf {
                        it.isNotBlank() && it != "Not available"
                    }
                    val metaParts = remember(validYear, heroMovie.genres) {
                        buildList {
                            if (validYear != null) add(validYear)
                            if (heroMovie.genres.isNotEmpty()) addAll(heroMovie.genres.take(2))
                        }.joinToString(" · ")
                    }

                    // Title with genuine provider rating tucked on the right to save vertical space.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = heroMovie.name,
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (validRating != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = "Rating",
                                    tint = Color(0xFFF5C451),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = validRating,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (metaParts.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = metaParts,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassButton(
                            text = "Play",
                            onClick = {
                                viewModel.selectSubject(heroMovie)
                                viewModel.selectMovieDirect()
                            },
                            icon = Icons.Filled.PlayArrow,
                            backdrop = heroBackdrop,
                            modifier = Modifier.height(40.dp)
                        )
                        LiquidGlassSecondaryButton(
                            text = "Details",
                            icon = Icons.Outlined.Info,
                            onClick = { viewModel.selectSubject(heroMovie) },
                            backdrop = heroBackdrop,
                            modifier = Modifier.height(40.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        LiquidGlassIconButton(
                            icon = if (isWatchLater) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (isWatchLater) "Remove from Watch Later" else "Watch Later",
                            onClick = { viewModel.toggleWatchLater(heroMovie) },
                            tint = if (isWatchLater) AccentContent else Color.White,
                            size = 40.dp,
                            surfaceAlpha = if (Appearance.resolvedDark) GlassDensity.CONTROL_DARK else GlassDensity.CONTROL_LIGHT,
                            backdrop = heroBackdrop
                        )
                    }
                }
            }
        }
    }
}

/** Clean OTT platform shortcuts without double containers or heavy borders. */
@Composable
fun OttPlatformRow(
    platforms: List<OttPlatform>,
    onPlatformClick: (OttPlatform) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
    ) {
        items(platforms, key = { it.id }) { platform ->
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onPlatformClick(platform) },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = platform.iconRes),
                    contentDescription = platform.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }
        }
    }
}

@Composable
fun AllCatalogScreen(
    section: CategorySection? = null,
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var catalogItems by remember(section) { mutableStateOf<List<MovieSubject>>(emptyList()) }
    var isLoadingCatalog by remember(section) { mutableStateOf(false) }
    var currentPage by remember(section) { mutableStateOf(1) }
    var canLoadMore by remember(section) { mutableStateOf(true) }

    val isAniFamBrowse = remember(section, viewModel.isAniFam) {
        viewModel.isAniFam && section?.deepLink?.startsWith("anifam://browse") == true
    }

    val isMovieBoxRanking = remember(section, viewModel.isAniFam) {
        section != null && !viewModel.isAniFam && (
            section.deepLink.contains("/rank/all", ignoreCase = true) ||
            section.deepLink.contains("rank_all", ignoreCase = true) ||
            section.type.equals("RANKING", ignoreCase = true) ||
            section.type.equals("RANKING_LIST_MULTI_TAB", ignoreCase = true)
        )
    }

    LaunchedEffect(section) {
        currentPage = 1
        canLoadMore = true
        if (isAniFamBrowse && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getAniFamBrowseForSection(section, page = 1)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                }
            } catch (_: Exception) {}
            isLoadingCatalog = false
        } else if (isMovieBoxRanking && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getRankingListForSection(section)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                }
            } catch (_: Exception) {}
            isLoadingCatalog = false
        }
    }

    val displayList = remember(section, catalogItems) {
        if (catalogItems.isNotEmpty()) {
            catalogItems.distinctBy { it.id }
        } else {
            section?.items?.distinctBy { it.id } ?: emptyList()
        }
    }

    val screenTitle = section?.title?.ifBlank { "All Content" } ?: "All Content"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = screenTitle,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isLoadingCatalog) {
                Spacer(modifier = Modifier.width(10.dp))
                LiquidDots(dotSize = 5.dp)
            }
        }

        if (displayList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 100.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                if (isLoadingCatalog) {
                    LiquidDots()
                } else {
                    Text("No titles found", color = TextSecondary, fontSize = 14.sp)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (Appearance.posterLayout == PosterLayout.COMPACT) 4 else 3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = displayList,
                    key = { idx, movie -> "${movie.id}_$idx" }
                ) { index, movie ->
                    if (isAniFamBrowse && canLoadMore && !isLoadingCatalog && index >= displayList.size - 4) {
                        LaunchedEffect(displayList.size) {
                            isLoadingCatalog = true
                            try {
                                val nextPage = currentPage + 1
                                val moreItems = viewModel.getAniFamBrowseForSection(section!!, page = nextPage)
                                if (moreItems.isNotEmpty()) {
                                    currentPage = nextPage
                                    catalogItems = (catalogItems.ifEmpty { section.items } + moreItems).distinctBy { it.id }
                                } else {
                                    canLoadMore = false
                                }
                            } catch (_: Exception) {
                                canLoadMore = false
                            }
                            isLoadingCatalog = false
                        }
                    }
                    MovieGridItem(movie = movie, modifier = Modifier.fillMaxWidth()) {
                        viewModel.selectSubject(movie)
                    }
                }
            }
        }
    }
}
