package com.arflix.tv.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.arflix.tv.R
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.data.model.CollectionGroupKind
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.TmdbImageSizing
import com.arflix.tv.util.Constants
import com.arflix.tv.ui.screens.details.formatEpisodeAirDateLabel
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.testTag

/**
 * Media card component for rows/grids.
 * Arctic Fuse 2 style:
 * - Large landscape cards with solid pink/magenta focus border
 * - Transform-based focus (graphicsLayer) via `ArvioFocusableSurface`
 * - No layout size changes on focus (no width/height scaling)
 * - Uses `ArvioSkin` for consistent styling
 */

private val missingArtworkBrush = Brush.linearGradient(
    colors = listOf(
        BackgroundElevated,
        BackgroundCard
    )
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MediaCard(
    item: MediaItem,
    width: Dp = 280.dp,  // Arctic Fuse 2: larger cards by default
    isLandscape: Boolean = true,
    logoImageUrl: String? = null,
    // Collection tiles supply a separate focus-state image (animated GIF)
    // that swaps in when the card is focused, so the row stays static
    // when idle and only the hovered tile animates.
    focusImageUrl: String? = null,
    enableFocusedImageSwap: Boolean = true,
    animateFocus: Boolean = true,
    showLogoImage: Boolean = true,
    raiseOnFocus: Boolean = true,
    showProgress: Boolean = false,
    showTitle: Boolean = true,
    showSubtitle: Boolean = true,
    titleMaxLines: Int = 1,
    titleMinLines: Int = 1,
    subtitleMaxLines: Int = 1,
    isFocusedOverride: Boolean = false,
    focusedScale: Float = 1.045f,
    enableSystemFocus: Boolean = true,
    onFocused: () -> Unit = {},
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    artworkPainter: Painter? = null,
    artworkHeight: Dp? = null,
    /** The artwork fills the height the parent gives the card (a parent that animates the size). */
    fillArtworkHeight: Boolean = false,
) {
    // If this is a placeholder card, show skeleton only
    if (item.isPlaceholder) {
        PlaceholderCard(
            width = width,
            isLandscape = isLandscape,
            showTitle = showTitle,
            showSubtitle = showSubtitle,
            modifier = modifier
        )
        return
    }

    var isFocused by remember { mutableStateOf(false) }
    val visualFocused = isFocusedOverride || isFocused
    val isMobile = LocalDeviceType.current.isTouchDevice()

    val aspectRatio = if (isLandscape) 16f / 9f else 2f / 3f
    // Landscape cards should prefer wide artwork/backdrops.
    // Poster art is portrait and looks cropped in 16:9 cards, so only use it as fallback.
    // Guard empty/blank URLs — TMDB items with no posterPath AND no backdropPath
    // produce image="" in toMediaItem(). Passing "" to Coil throws
    // "Unable to create a fetcher that supports: " and the card stays dark forever.
    // With this guard, cards with no image simply show the surface background color.
    // Collection tiles (services/franchises/genres) encode the focus-state
    // image as `item.backdrop` and the static cover as `item.image`. Swap
    // between them based on focus so the row is calm while idle and only the
    // hovered tile animates its GIF. Regular media items keep the existing
    // behavior (landscape uses backdrop art, poster uses image).
    val isCollectionTile = item.status?.startsWith("collection:") == true
    val isChannelLogo = item.status?.startsWith("iptv:") == true
    val channelPicture = rememberChannelPicture(item)
    val isProviderLogo = item.status?.startsWith("collection:collection_service_") == true &&
        item.image.startsWith("https://image.tmdb.org/")
    val continueWatchingArtwork = item.episodeStill
        ?.takeIf { showProgress && isLandscape && it.isNotBlank() }
    val baseImageUrl = if (isCollectionTile) {
        item.image.takeIf { it.isNotBlank() } ?: item.backdrop?.takeIf { it.isNotBlank() }
    } else if (isLandscape) {
        (continueWatchingArtwork ?: item.backdrop ?: item.image).takeIf { it.isNotBlank() }
    } else {
        item.image.takeIf { it.isNotBlank() }
    }
    val explicitFocusUrl = focusImageUrl?.takeIf { it.isNotBlank() }
    val collectionFocusUrl = if (isCollectionTile) {
        item.backdrop?.takeIf { it.isNotBlank() && it != item.image }
    } else null
    val isSportsCollectionTile = item.status?.startsWith("collection:sports_collection:") == true
    val showCollectionTitleOverlay = isCollectionTile && showTitle && !isSportsCollectionTile
    val isGenreCollectionTile = item.collectionGroup == CollectionGroupKind.GENRE
    // The profile's own poster service (issue #1209) replaces TMDB artwork on title cards;
    // Continue Watching episode stills and collection/channel tiles keep their own art.
    val customPosterUrl = if (!isCollectionTile && !isChannelLogo && artworkPainter == null &&
        continueWatchingArtwork == null) {
        CustomPosters.urlFor(item, isLandscape)
    } else null
    val rawImageUrl = customPosterUrl ?: if (visualFocused && enableFocusedImageSwap) {
        explicitFocusUrl ?: collectionFocusUrl ?: baseImageUrl
    } else {
        baseImageUrl
    }
    val shape = rememberArvioCardShape(ArvioSkin.radius.md)

    val jumpBorderWidth = 2.5.dp

    val context = LocalContext.current
    val density = LocalDensity.current
    val overlayBrush: Brush? = null  // Gradient removed per user feedback
    val imageRequest = remember(rawImageUrl, item.backdrop, width, aspectRatio, isMobile, isChannelLogo, isCollectionTile, artworkPainter != null) {
        if (rawImageUrl == null || artworkPainter != null) return@remember null
        val widthPx = with(density) { width.roundToPx() }
        val heightPx = (widthPx / aspectRatio).toInt().coerceAtLeast(1)
        // Collection tiles and channel logos keep their own artwork rules.
        val imageUrl = if (isCollectionTile || isChannelLogo || rawImageUrl == customPosterUrl) {
            rawImageUrl
        } else {
            TmdbImageSizing.forSlot(
                rawImageUrl,
                widthPx,
                heightPx,
                TmdbImageSizing.cardArtworkKind(rawImageUrl, item.backdrop, isLandscape)
            )
        }
        val cacheKey = "$imageUrl|${widthPx}x$heightPx" + if (isChannelLogo) "|channel-logo" else ""
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(widthPx, heightPx)
            .scale(if (isChannelLogo) Scale.FIT else Scale.FILL)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .memoryCacheKey(cacheKey)
            .placeholderMemoryCacheKey(cacheKey)
            .crossfade(if (isMobile && !isChannelLogo) 250 else 0)
            .build()
    }
    var channelLogoFailed by remember(imageRequest) { mutableStateOf(false) }
    var artworkIsOpaque by remember(imageRequest) { mutableStateOf(false) }
    // TV: artwork from disk/network fades in instead of popping (phones use Coil's crossfade).
    val artworkFade = com.arflix.tv.ui.theme.rememberNetworkImageFade(imageRequest)
    // Performance: Removed context/density from keys
    val effectiveLogoImageUrl = logoImageUrl.takeIf { showLogoImage && !isChannelLogo }
    val logoRequest = remember(effectiveLogoImageUrl, isMobile) {
        val logoWidthPx = with(density) { 220.dp.roundToPx() }.coerceAtLeast(1)
        val logoHeightPx = with(density) { 64.dp.roundToPx() }.coerceAtLeast(1)
        if (effectiveLogoImageUrl.isNullOrBlank()) {
            null
        } else {
            val cacheKey = "$effectiveLogoImageUrl|${logoWidthPx}x$logoHeightPx"
            ImageRequest.Builder(context)
                .data(effectiveLogoImageUrl)
                .size(logoWidthPx, logoHeightPx)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .memoryCacheKey(cacheKey)
                .placeholderMemoryCacheKey(cacheKey)
                .crossfade(if (isMobile) 200 else 0)
                .build()
        }
    }

    Column(
        modifier = modifier
            .width(width)
            .zIndex(if (visualFocused && raiseOnFocus) 1f else 0f)
    ) {
        ArvioFocusableSurface(
            modifier = Modifier
                .fillMaxWidth()
                .then(when {
                    fillArtworkHeight -> Modifier.fillMaxHeight()
                    artworkHeight != null -> Modifier.height(artworkHeight)
                    else -> Modifier.aspectRatio(aspectRatio)
                }),
            shape = shape,
            backgroundColor = ArvioSkin.colors.surface,
            outlineColor = ArvioSkin.colors.focusOutline,
            outlineWidth = jumpBorderWidth,
            showRestBorder = true,
            focusedScale = focusedScale,
            pressedScale = com.arflix.tv.ui.theme.Motion.PRESSED_SCALE,
            focusedTransformOriginX = 0.5f,
            animateFocus = animateFocus,
            enableSystemFocus = enableSystemFocus,
            isFocusedOverride = isFocusedOverride,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusChanged = {
                isFocused = it
                if (it) onFocused()
            },
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
                // Channel logos can be transparent: never leave placeholder text behind them.
                if (!artworkIsOpaque && artworkPainter == null && channelPicture == null) Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (isChannelLogo) Modifier.background(ArvioSkin.colors.surface)
                              else Modifier.background(missingArtworkBrush)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!isProviderLogo && (!isChannelLogo || imageRequest == null || channelLogoFailed) &&
                        !(showCollectionTitleOverlay && item.status?.startsWith("collection:custom_") == true)) {
                        Text(
                            text = item.title,
                            style = ArvioSkin.typography.cardTitle,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
                if (channelPicture != null) {
                    ChannelPictureCard(item, channelPicture, Modifier.fillMaxSize())
                } else if (artworkPainter != null) {
                    Image(artworkPainter, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = if (isChannelLogo || isProviderLogo) ContentScale.Fit else ContentScale.Crop,
                        onError = {
                            artworkIsOpaque = false
                            if (isChannelLogo) channelLogoFailed = true
                            // A missing custom poster falls back to the TMDB artwork.
                            customPosterUrl?.let(CustomPosters::markFailed)
                        },
                        onSuccess = {
                            if (isChannelLogo) channelLogoFailed = false
                            // Keep the fallback behind transparent artwork and crossfades.
                            val opaque = !isMobile && !isChannelLogo &&
                                it.result.drawable.opacity == android.graphics.PixelFormat.OPAQUE
                            if (isMobile || !artworkFade.onSuccess(it.result) { artworkIsOpaque = opaque }) {
                                artworkIsOpaque = opaque
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                            .then(if (isMobile) Modifier else artworkFade.modifier)
                            .then(
                            if (isProviderLogo) Modifier.padding(horizontal = width * 0.22f,
                                vertical = if (isMobile) (width / aspectRatio) * 0.18f else 24.dp)
                            else if (isChannelLogo) Modifier.padding(
                                horizontal = width * 0.1f,
                                vertical = (width / aspectRatio) * 0.12f
                            ) else Modifier
                        ),
                    )
                }
                if (overlayBrush != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(overlayBrush)
                    )
                }

                if (showCollectionTitleOverlay && isMobile && !isProviderLogo) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                        .padding(horizontal = 10.dp, vertical = 12.dp)) {
                        Text(item.title, color = Color.White, fontSize = 14.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                if (showCollectionTitleOverlay && !isMobile) {
                    Box(
                        modifier = Modifier
                            .align(if (isGenreCollectionTile) Alignment.BottomStart else Alignment.TopStart)
                            .padding(
                                start = 12.dp,
                                end = 12.dp,
                                top = if (isGenreCollectionTile) 12.dp else 12.dp,
                                bottom = if (isGenreCollectionTile) 14.dp else 12.dp
                            )
                            .clip(RoundedCornerShape(if (isGenreCollectionTile) 12.dp else 10.dp))
                            .background(
                                Color.Black.copy(alpha = if (visualFocused) {
                                    if (isGenreCollectionTile) 0.72f else 0.62f
                                } else {
                                    if (isGenreCollectionTile) 0.58f else 0.52f
                                })
                            )
                            .border(
                                width = if (visualFocused) {
                                    if (isGenreCollectionTile) 1.dp else 1.5.dp
                                } else {
                                    1.dp
                                },
                                color = Color.White.copy(alpha = if (visualFocused) 0.9f else 0.28f),
                                shape = RoundedCornerShape(if (isGenreCollectionTile) 12.dp else 10.dp)
                            )
                            .padding(
                                horizontal = if (isGenreCollectionTile) 12.dp else 10.dp,
                                vertical = if (isGenreCollectionTile) 8.dp else 7.dp
                            )
                    ) {
                        Text(
                            text = item.title,
                            style = ArvioSkin.typography.cardTitle.copy(
                                fontSize = when {
                                    isGenreCollectionTile && isLandscape -> 18.sp
                                    isLandscape -> 15.sp
                                    else -> 14.sp
                                },
                                // "Disney+" is cut short when its plus sign is laid out right-to-left.
                                textDirection = androidx.compose.ui.text.style.TextDirection.Content
                            ),
                            color = Color.White.copy(alpha = 0.98f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Official logo/art overlay is only used on landscape cards.
                // Poster layout should stay image-first on TV, otherwise the
                // clearlogo crowds the poster art and looks double-stamped.
                // Collection tiles already embed their own branding, so they
                // stay logo-free in both layouts.
                if (logoRequest != null && isLandscape && !isCollectionTile) {
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = stringResource(R.string.component_media_logo, item.title),
                        contentScale = ContentScale.Fit,
                        alignment = if (isLandscape) Alignment.BottomStart else Alignment.BottomCenter,
                        modifier = Modifier
                            .align(if (isLandscape) Alignment.BottomStart else Alignment.BottomCenter)
                            .fillMaxWidth(if (isLandscape) 0.6f else 0.74f)
                            // A landscape card's logo grows with the card: about a third of its height.
                            .height(if (isLandscape) (width * (9f / 16f) * 0.42f).coerceIn(48.dp, 84.dp) else 42.dp)
                            .padding(
                                start = if (isLandscape) 12.dp else 0.dp,
                                end = if (isLandscape) 0.dp else 8.dp,
                                bottom = if (isLandscape) 14.dp else 12.dp
                            )
                    )
                }

                // Subtle green watched badge
                if (item.isWatched) {
                    WatchedBadge(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(bottom = 6.dp, end = 6.dp)
                            .testTag("media_watched_${item.mediaType}_${item.id}")
                    )
                }

                // Subtle playback progress bar for Continue Watching.
                if (
                    showProgress && item.showPlaybackProgress && !item.isWatched &&
                    item.progress in 1 until Constants.WATCHED_THRESHOLD
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.progress / 100f)
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = 0.92f))
                        )
                    }
                }

                // ── Continue Watching badges ──
                if (showProgress) {
                    // A narrow poster cannot hold both top badges in full, so the right one is shortened too.
                    val compactBadges = !isLandscape && width < CONTINUE_WATCHING_FULL_BADGE_MIN_WIDTH
                    // Top-right: time remaining or "New Episode" badge
                    val topRightLabel = item.timeRemainingMinutes?.let { timeRemainingBadgeLabel(it, compactBadges) }
                        ?: if (item.mediaType == MediaType.TV && item.progress == 0 && !item.isWatched) {
                            stringResource(
                                if (compactBadges) R.string.component_badge_new_episode_short
                                else R.string.component_badge_new_episode
                            )
                        } else null
                    if (topRightLabel != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(ArvioSkin.spacing.x2)
                                .background(
                                    color = ArvioSkin.colors.surfaceRaised.copy(alpha = 0.85f),
                                    shape = rememberArvioCardShape(ArvioSkin.radius.sm),
                                )
                                .padding(horizontal = ArvioSkin.spacing.x2, vertical = ArvioSkin.spacing.x1),
                        ) {
                            Text(
                                text = topRightLabel,
                                style = ArvioSkin.typography.badge,
                                color = ArvioSkin.colors.textPrimary,
                            )
                        }
                    }

                    // Top-left: episodes remaining for TV shows
                    if (item.mediaType == MediaType.TV && item.totalEpisodes != null && item.totalEpisodes > 0) {
                        val epsRemaining = item.totalEpisodes - (item.watchedEpisodes ?: 0)
                        if (epsRemaining > 0) {
                            val epsLabel = if (isLandscape) {
                                if (epsRemaining == 1) stringResource(R.string.component_ep_left_one)
                                else stringResource(R.string.component_eps_left, epsRemaining)
                            } else {
                                epsRemaining.toString()
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(ArvioSkin.spacing.x2)
                                    .background(
                                        color = ArvioSkin.colors.surfaceRaised.copy(alpha = 0.62f),
                                        shape = rememberArvioCardShape(ArvioSkin.radius.sm),
                                    )
                                    .padding(horizontal = ArvioSkin.spacing.x2, vertical = ArvioSkin.spacing.x1),
                            ) {
                                Text(
                                    text = epsLabel,
                                    style = ArvioSkin.typography.badge,
                                    color = ArvioSkin.colors.textPrimary,
                                )
                            }
                        }
                    }

                    // Season/episode marker, right-aligned with top-right badge.
                    val nextEpisode = item.nextEpisode
                    if (!item.isWatched && item.mediaType == MediaType.TV && nextEpisode != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = ArvioSkin.spacing.x2,
                                    bottom = 14.dp
                                )
                                .background(
                                    color = ArvioSkin.colors.surfaceRaised.copy(alpha = 0.70f),
                                    shape = rememberArvioCardShape(ArvioSkin.radius.sm),
                                )
                                .padding(horizontal = ArvioSkin.spacing.x2, vertical = ArvioSkin.spacing.x1),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.component_season_episode_marker,
                                    nextEpisode.displaySeason ?: nextEpisode.seasonNumber,
                                    nextEpisode.displayEpisode ?: nextEpisode.episodeNumber
                                ),
                                style = ArvioSkin.typography.badge,
                                color = ArvioSkin.colors.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        if (showTitle && !showCollectionTitleOverlay) {
            Spacer(modifier = Modifier.height(ArvioSkin.spacing.x2))

            Text(
                text = item.title,
                // Phone cards sit on a solid background, so the title needs no shadow.
                style = if (isMobile) ArvioSkin.typography.cardTitle.copy(
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ) else ArvioSkin.typography.cardTitle.copy(
                    shadow = androidx.compose.ui.graphics.Shadow(
                        color = androidx.compose.ui.graphics.Color.Black,
                        offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                        blurRadius = 6f
                    )
                ),
                color = if (visualFocused) {
                    ArvioSkin.colors.textPrimary
                } else {
                    ArvioSkin.colors.textPrimary.copy(alpha = 0.85f)
                },
                maxLines = titleMaxLines,
                minLines = titleMinLines.coerceIn(1, titleMaxLines),
                overflow = TextOverflow.Ellipsis,
            )

            if (showSubtitle) {
                // Standardized metadata format: "{type} · {year}" (e.g. "Movie · 2024").
                // Falls back to explicit subtitle only when type/year are both missing.
                val tvSeriesLabel = stringResource(R.string.component_label_tv_series)
                val movieLabel = stringResource(R.string.movie)
                val mediaLabel = stringResource(R.string.component_label_media)
                val subtitle = remember(item.subtitle, item.releaseDate, item.year, item.mediaType, isMobile, tvSeriesLabel, movieLabel, mediaLabel) {
                    val typeLabel = when (item.mediaType) {
                        MediaType.TV -> tvSeriesLabel
                        MediaType.MOVIE -> movieLabel
                        else -> mediaLabel
                    }
                    val year = item.releaseDate?.takeIf { it.isNotBlank() }
                        ?: item.year.takeIf { it.isNotBlank() }
                    val dateLabel = if (isMobile && year != null) formatEpisodeAirDateLabel(year) ?: year else year
                    // Rows already say "Movies" or "Shows", so phones show only the date there.
                    if (dateLabel != null) mobileAwareCardSubtitle(isMobile, typeLabel, dateLabel)
                    // "Movie" and "TV Series" are stored in English; the label says the same.
                    else item.subtitle.takeUnless { it.isBlank() || it == "Movie" || it == "TV Series" } ?: typeLabel
                }
                val cardRating = rememberMobileCardRating(item, enabled = isMobile)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = subtitle,
                    style = ArvioSkin.typography.caption.copy(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = androidx.compose.ui.graphics.Color.Black,
                            offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                            blurRadius = 4f
                        )
                    ),
                    color = ArvioSkin.colors.textMuted.copy(alpha = 0.85f),
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (cardRating != null) Modifier.weight(1f, fill = false) else Modifier,
                )
                // Phones: the score sits next to the date. An IMDb score carries the IMDb badge;
                // a TMDB vote (only when IMDb has none) keeps the small gold star.
                if (cardRating != null && cardRating.isImdb) {
                    androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                    androidx.compose.foundation.layout.Box(Modifier.testTag("media_card_rating")) {
                        ImdbSvgRatingBadge(
                            rating = cardRating.value,
                            imageLoader = LocalContext.current.imageLoader,
                            ratingFontSize = 11,
                            logoWidth = 22.dp,
                            logoHeight = 11.dp,
                        )
                    }
                } else if (cardRating != null) {
                    Text(
                        text = "  \u2605 ${cardRating.value}",
                        style = ArvioSkin.typography.caption,
                        color = androidx.compose.ui.graphics.Color(0xFFF5C518),
                        maxLines = 1,
                        modifier = Modifier.testTag("media_card_rating"),
                    )
                }
                }
            }
        }
    }
}

/**
 * "{type} · {date}", e.g. "Movie · 13 Nov 2026". The date is always English, while the type
 * follows the app language. In a right-to-left language the Hebrew/Arabic type makes the line
 * right-to-left, and the bidi algorithm then splits the date's leading day off its month and
 * year ("Nov 2026 13"). A left-to-right mark before the date makes the day follow a
 * left-to-right character, so the whole date stays one run in its own order. It is invisible,
 * and left-to-right languages are unaffected.
 */
internal fun mediaCardSubtitle(typeLabel: String, dateLabel: String): String = "$typeLabel · \u200E$dateLabel"

/** Phones drop the type and keep the quieter date line; TV keeps "{type} · {date}". */
/** The best score a card already carries (IMDb, else TMDB), as "7.4"; null when it has none. */
internal fun mobileCardRating(vararg candidates: String?): String? = candidates.asSequence()
    .mapNotNull { it?.trim()?.substringBefore('/')?.replace(',', '.')?.toFloatOrNull() }
    .firstOrNull { it > 0f && it <= 10f }
    ?.let { String.format(java.util.Locale.US, "%.1f", it) }

internal fun mobileAwareCardSubtitle(isMobile: Boolean, typeLabel: String, dateLabel: String): String =
    if (isMobile) dateLabel else mediaCardSubtitle(typeLabel, dateLabel)

/** Narrower posters show the short Continue Watching badges ("Neu", "25 Min."); the full ones overlap there. */
private val CONTINUE_WATCHING_FULL_BADGE_MIN_WIDTH = 140.dp

/** Remaining time for the Continue Watching badge, e.g. "25min left", or "25m" when [compact]. */
@Composable
internal fun timeRemainingBadgeLabel(totalMinutes: Int, compact: Boolean): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0 -> stringResource(
            if (compact) R.string.component_time_left_minutes_short else R.string.component_time_left_minutes,
            minutes
        )
        minutes == 0 -> stringResource(
            if (compact) R.string.component_time_left_hours_short else R.string.component_time_left_hours,
            hours
        )
        else -> stringResource(
            if (compact) R.string.component_time_left_hours_minutes_short else R.string.component_time_left_hours_minutes,
            hours,
            minutes
        )
    }
}

/**
 * Placeholder card shown while Continue Watching data loads.
 * Displays a skeleton animation to indicate loading state.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaceholderCard(
    width: Dp,
    isLandscape: Boolean,
    showTitle: Boolean = true,
    showSubtitle: Boolean = true,
    modifier: Modifier = Modifier
) {
    val aspectRatio = if (isLandscape) 16f / 9f else 2f / 3f
    val shape = rememberArvioCardShape(ArvioSkin.radius.md)

    Column(
        modifier = modifier.width(width)
    ) {
        // Card skeleton
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(shape)
        ) {
            SkeletonBox(
                modifier = Modifier.fillMaxSize()
            )
        }

        if (showTitle) {
            Spacer(modifier = Modifier.height(ArvioSkin.spacing.x2))

            // Title skeleton
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(rememberArvioCardShape(ArvioSkin.radius.sm))
            )

            if (showSubtitle) {
                Spacer(modifier = Modifier.height(4.dp))

                // Subtitle skeleton
                SkeletonBox(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(12.dp)
                        .clip(rememberArvioCardShape(ArvioSkin.radius.sm))
                )
            }
        }
    }
}

/**
 * Poster-style media card (portrait orientation).
 * Phase 5: Added proper image sizing and shimmer placeholder.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PosterCard(
    item: MediaItem,
    width: Dp = 140.dp,
    isFocusedOverride: Boolean = false,
    enableSystemFocus: Boolean = true,
    onFocused: () -> Unit = {},
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    useWhiteBorder: Boolean = true,
) {
    if (item.isPlaceholder) {
        PlaceholderCard(
            width = width,
            isLandscape = false,
            showTitle = false,
            modifier = modifier
        )
        return
    }

    var isFocused by remember { mutableStateOf(false) }
    val visualFocused = isFocusedOverride || isFocused

    val shape = rememberArvioCardShape(ArvioSkin.radius.md)
    val outlineColor = if (useWhiteBorder) ArvioSkin.colors.focusOutline else ArvioSkin.colors.accent

    val context = LocalContext.current
    val density = LocalDensity.current
    val aspectRatio = 2f / 3f
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val posterUrl = item.image.takeIf { it.isNotBlank() }
    val imageRequest = remember(posterUrl, width, isMobile) {
        if (posterUrl == null) return@remember null
        val widthPx = with(density) { width.roundToPx() }
        val heightPx = (widthPx / aspectRatio).toInt().coerceAtLeast(1)
        val cacheKey = "$posterUrl|${widthPx}x$heightPx"
        ImageRequest.Builder(context)
            .data(posterUrl)
            .size(widthPx, heightPx)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .memoryCacheKey(cacheKey)
            .placeholderMemoryCacheKey(cacheKey)
            .crossfade(if (isMobile) 250 else 0)
            .build()
    }

    Column(modifier = modifier.width(width)) {
        ArvioFocusableSurface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio),
            shape = shape,
            backgroundColor = ArvioSkin.colors.surface,
            outlineColor = outlineColor,
            enableSystemFocus = enableSystemFocus,
            isFocusedOverride = isFocusedOverride,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusChanged = {
                isFocused = it
                if (it) onFocused()
            },
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(missingArtworkBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.title,
                        style = ArvioSkin.typography.cardTitle,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
                if (imageRequest != null) {
                    val posterFade = com.arflix.tv.ui.theme.rememberNetworkImageFade(imageRequest)
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        onSuccess = { if (!isMobile) posterFade.onSuccess(it.result) },
                        modifier = Modifier.fillMaxSize().then(if (isMobile) Modifier else posterFade.modifier),
                    )
                }
            }
        }

        // Only show title and year when focused
        if (visualFocused) {
            Spacer(modifier = Modifier.height(ArvioSkin.spacing.x1))

            Text(
                text = item.title,
                style = ArvioSkin.typography.caption.copy(
                    shadow = androidx.compose.ui.graphics.Shadow(
                        color = androidx.compose.ui.graphics.Color.Black,
                        offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                        blurRadius = 4f
                    )
                ),
                color = ArvioSkin.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.year.isNotBlank()) {
                Text(
                    text = item.year,
                    style = ArvioSkin.typography.caption.copy(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = androidx.compose.ui.graphics.Color.Black,
                            offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                            blurRadius = 4f
                        )
                    ),
                    color = ArvioSkin.colors.textMuted.copy(alpha = 0.65f),
                )
            }
        }
    }
}

/**
 * Wide focused card that shows backdrop art and plays the trailer inline.
 * Used in TV card rows: the focused item expands to this wider landscape format
 * while other items in the row keep their normal width. The trailer starts
 * after [trailerDelayMs] (same setting as the hero backdrop trailer).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FeaturedMediaCard(
    item: MediaItem,
    width: Dp,
    height: Dp,
    trailerKey: String?,
    trailerDelayMs: Long,
    trailerVolume: Float,
    onClick: () -> Unit,
    // The expanded size, so the artwork size does not change while [width] animates.
    artworkWidth: Dp = width,
    autoplayNotBeforeMs: Long? = null,
    // False while the card folds shut after focus moved on: no outline on two cards at once.
    isFocused: Boolean = true,
) {
    val density = LocalDensity.current
    val imageUrl = remember(item.backdrop, item.image, artworkWidth, density) {
        (item.backdrop ?: item.image).takeIf { it.isNotBlank() }?.let { url ->
            TmdbImageSizing.forSlot(
                url,
                with(density) { artworkWidth.roundToPx() },
                with(density) { (artworkWidth * (9f / 16f)).roundToPx() },
                TmdbImageSizing.Kind.BACKDROP
            )
        }
    }

    val shape = rememberArvioCardShape(ArvioSkin.radius.md)
    // Remaining focus delay, fixed when the card opens so recompositions don't restart it.
    val startDelayMs = remember(item.id, item.mediaType, trailerKey) {
        autoplayNotBeforeMs?.let { (it - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L) }
            ?: trailerDelayMs
    }
    // The player is mounted only once expansion has reached its final size.
    val expanded = kotlin.math.abs(width.value - artworkWidth.value) < 0.5f

    ArvioFocusableSurface(
        modifier = Modifier.size(width, height).testTag("home_trailer_card_${item.mediaType}_${item.id}"),
        shape = shape,
        backgroundColor = BackgroundElevated,
        outlineColor = ArvioSkin.colors.focusOutline,
        outlineWidth = 2.5.dp,
        focusedScale = 1f,
        pressedScale = com.arflix.tv.ui.theme.Motion.PRESSED_SCALE,
        animateFocus = false,
        enableSystemFocus = false,
        isFocusedOverride = isFocused,
        onClick = onClick,
    ) { _ ->
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (trailerKey != null && expanded) {
            TrailerPlayer(
                youtubeKey = trailerKey,
                delayMs = startDelayMs,
                volume = trailerVolume,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Bottom gradient so title text is readable over the backdrop/trailer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.85f)
                    )
                )
        )
        Text(
            text = item.title,
            style = ArvioSkin.typography.cardTitle,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, end = if (item.isWatched) 36.dp else 10.dp, top = 8.dp, bottom = 8.dp)
        )
        if (item.isWatched) {
            WatchedBadge(
                Modifier.align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = 10.dp)
                    .testTag("featured_watched_${item.mediaType}_${item.id}"),
                size = 18.dp
            )
        }
    }
}

/** The green tick on a watched title. Every card that shows a title draws this one. */
@Composable
fun WatchedBadge(modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Box(
        modifier = modifier
            .size(size)
            .background(color = ArvioSkin.colors.watchedGreen.copy(alpha = 0.2f), shape = CircleShape)
            .border(width = 1.dp, color = ArvioSkin.colors.watchedGreen, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null,
            tint = ArvioSkin.colors.watchedGreen,
            modifier = Modifier.size(size * (8f / 14f))
        )
    }
}
