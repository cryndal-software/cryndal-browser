/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.webkit.CookieManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.media.MediaCandidate
import com.cryndal.browser.media.MediaFinder
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal object MediaImageCache {
    val thumbCache = LruCache<String, Bitmap>(28)
    val fullCache = LruCache<String, Bitmap>(8)
}

@Composable
fun MediaImageViewerDialog(
    photos: List<MediaCandidate>,
    initialIndex: Int,
    pageUrl: String,
    queuedUrls: Set<String>,
    isIncognito: Boolean,
    onDownload: (MediaCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(photos.isEmpty()) {
        if (photos.isEmpty()) currentOnDismiss()
    }
    if (photos.isEmpty()) return
    val safeStart = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { photos.size })
    val scope = rememberCoroutineScope()
    var currentZoomScale by remember { mutableFloatStateOf(1f) }
    var resetSignal by remember { mutableLongStateOf(0L) }
    val isZoomed = currentZoomScale > 1.03f
    val currentPhoto = photos[pagerState.currentPage.coerceIn(0, photos.lastIndex)]
    val isQueued = currentPhoto.url in queuedUrls

    LaunchedEffect(pagerState.currentPage) {
        currentZoomScale = 1f
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("media_image_viewer_dialog")
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isZoomed,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = photos[page]
                ZoomableGalleryPage(
                    item = item,
                    referer = pageUrl,
                    isIncognito = isIncognito,
                    isActivePage = page == pagerState.currentPage,
                    resetSignal = resetSignal,
                    onScaleChanged = { scale ->
                        if (page == pagerState.currentPage) {
                            currentZoomScale = scale
                        }
                    }
                )
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photos.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MediaFinder.titleFor("photo", currentPhoto.label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val host = remember(currentPhoto.url) {
                        try { Uri.parse(currentPhoto.url).host.orEmpty() } catch (_: Exception) { "" }
                    }
                    val badge = remember(currentPhoto.url) { MediaFinder.badgeFor(currentPhoto.url, "photo") }
                    Text(
                        text = if (host.isNotEmpty()) "$badge · $host" else badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isZoomed) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { resetSignal++ }
                            .testTag("viewer_zoom_reset")
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fx", currentZoomScale),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("viewer_close_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.cd_close),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Bottom control bar: prev, zoom/reset, next, download
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .align(Alignment.BottomCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            if (pagerState.currentPage > 0) {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            }
                        },
                        enabled = pagerState.currentPage > 0,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            disabledContainerColor = Color.White.copy(alpha = 0.05f),
                            disabledContentColor = Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.testTag("viewer_prev_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = Lang.t("আগের ছবি"),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            if (pagerState.currentPage < photos.lastIndex) {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        enabled = pagerState.currentPage < photos.lastIndex,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            disabledContainerColor = Color.White.copy(alpha = 0.05f),
                            disabledContentColor = Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.testTag("viewer_next_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_forward),
                            contentDescription = Lang.t("পরের ছবি"),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (isZoomed) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { resetSignal++ }
                                .padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = Lang.t("জুম রিসেট"),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = { onDownload(currentPhoto) },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isQueued) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isQueued) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    modifier = Modifier.testTag("viewer_download_button")
                ) {
                    Icon(
                        painter = painterResource(if (isQueued) R.drawable.ic_check else R.drawable.ic_download),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(Lang.t("ডাউনলোড"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ZoomableGalleryPage(
    item: MediaCandidate,
    referer: String,
    isIncognito: Boolean,
    isActivePage: Boolean,
    resetSignal: Long,
    onScaleChanged: (Float) -> Unit
) {
    val thumbFallback = remember(item.url, isIncognito) {
        if (isIncognito) null else MediaImageCache.thumbCache.get(item.url)
    }
    var loadFailed by remember(item.url) { mutableStateOf(false) }

    val fullBitmap by produceState<Bitmap?>(
        initialValue = if (isIncognito) null else MediaImageCache.fullCache.get(item.url),
        key1 = item.url,
        key2 = isIncognito
    ) {
        if (value == null) {
            loadFailed = false
            val loaded = withContext(Dispatchers.IO) {
                loadMediaImageBitmap(item.url, referer, isIncognito, maxDim = 1800)?.also { bmp ->
                    if (!isIncognito) MediaImageCache.fullCache.put(item.url, bmp)
                }
            }
            if (loaded == null && thumbFallback == null) {
                loadFailed = true
            }
            value = loaded
        }
    }

    var scale by remember(item.url) { mutableFloatStateOf(1f) }
    var offset by remember(item.url) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val currentOnScaleChanged by rememberUpdatedState(onScaleChanged)

    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            scale = 1f
            offset = Offset.Zero
            currentOnScaleChanged(1f)
        }
    }

    LaunchedEffect(resetSignal) {
        if (resetSignal > 0L) {
            scale = 1f
            offset = Offset.Zero
            currentOnScaleChanged(1f)
        }
    }

    fun clampOffset(raw: Offset, targetScale: Float): Offset {
        if (targetScale <= 1.01f || containerSize.width <= 0 || containerSize.height <= 0) {
            return Offset.Zero
        }
        val maxX = ((targetScale - 1f) * containerSize.width) / 2f
        val maxY = ((targetScale - 1f) * containerSize.height) / 2f
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(item.url) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (scale > 1.25f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val target = 2.5f
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val delta = (center - tap) * (target - 1f)
                            scale = target
                            offset = clampOffset(delta, target)
                        }
                        onScaleChanged(scale)
                    }
                )
            }
            .pointerInput(item.url) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2 || scale > 1.03f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                            val nextOffset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                clampOffset(offset + panChange, nextScale)
                            }
                            scale = if (nextScale <= 1.02f) 1f else nextScale
                            offset = nextOffset
                            onScaleChanged(scale)
                            if (pressedCount >= 2 || scale > 1.03f) {
                                event.changes.forEach { ch ->
                                    if (ch.positionChanged()) ch.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val displayBmp = fullBitmap ?: thumbFallback
        if (displayBmp != null) {
            Image(
                bitmap = displayBmp.asImageBitmap(),
                contentDescription = MediaFinder.titleFor("photo", item.label),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
            if (fullBitmap == null) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp)
                )
            }
        } else if (loadFailed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_image),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = Lang.t("ছবি লোড করা যায়নি"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun MediaInlineAudioPlayer(
    audios: List<MediaCandidate>,
    activeIndex: Int,
    togglePlayPauseSignal: Int,
    pageUrl: String,
    isIncognito: Boolean,
    isQueued: Boolean,
    onSelectIndex: (Int) -> Unit,
    onPlayingStateChange: (Boolean) -> Unit,
    onOpenFullPlayer: (MediaCandidate) -> Unit,
    onDownload: (MediaCandidate) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val safeIndex = activeIndex.coerceIn(0, audios.lastIndex.coerceAtLeast(0))
    val current = audios.getOrNull(safeIndex) ?: return

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekFraction by remember { mutableFloatStateOf(0f) }

    val httpFactory = remember {
        DefaultHttpDataSource.Factory().apply {
            setUserAgent(
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
            )
            setAllowCrossProtocolRedirects(false)
            setKeepPostFor302Redirects(true)
            setConnectTimeoutMs(12_000)
            setReadTimeoutMs(15_000)
        }
    }

    val exoPlayer = remember(context, httpFactory) {
        val dsFactory = DefaultDataSource.Factory(context, httpFactory)
        val renderersFactory = NextRenderersFactory(context).apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }
        val extractorsFactory = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dsFactory, extractorsFactory)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    val currentSafeIndex by rememberUpdatedState(safeIndex)
    val currentLastIndex by rememberUpdatedState(audios.lastIndex)
    val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)
    val currentOnPlayingStateChange by rememberUpdatedState(onPlayingStateChange)

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    hasError = false
                } else if (state == Player.STATE_ENDED) {
                    val idx = currentSafeIndex
                    if (idx < currentLastIndex) {
                        currentOnSelectIndex(idx + 1)
                    } else {
                        isPlaying = false
                        currentOnPlayingStateChange(false)
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                currentOnPlayingStateChange(playing)
            }

            override fun onPlayerError(error: PlaybackException) {
                hasError = true
                isBuffering = false
                isPlaying = false
                currentOnPlayingStateChange(false)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            currentOnPlayingStateChange(false)
        }
    }

    LaunchedEffect(current.url, pageUrl, isIncognito) {
        hasError = false
        isBuffering = true
        durationMs = 0L
        positionMs = 0L
        val headers = withContext(Dispatchers.IO) {
            HashMap<String, String>().apply {
                if (pageUrl.startsWith("http")) put("Referer", pageUrl)
                if (!isIncognito && current.url.startsWith("http")) {
                    val cookie = try { CookieManager.getInstance().getCookie(current.url).orEmpty() } catch (_: Exception) { "" }
                    if (cookie.isNotEmpty()) put("Cookie", cookie)
                }
                put("Accept", "*/*")
            }
        }
        httpFactory.setDefaultRequestProperties(headers)
        val builder = MediaItem.Builder().setUri(current.url)
        MediaFinder.inferPlayerMime(current.url)?.let { builder.setMimeType(it) }
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(togglePlayPauseSignal) {
        if (togglePlayPauseSignal > 0) {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            } else {
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0L)
                }
                exoPlayer.play()
            }
        }
    }

    LaunchedEffect(exoPlayer, current.url, isPlaying) {
        if (!isDraggingSeek) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
        }
        while (isPlaying) {
            delay(350L)
            if (!isDraggingSeek) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d > 0L) durationMs = d
            }
        }
    }

    val badge = remember(current.url) { MediaFinder.badgeFor(current.url, "audio") }
    val title = MediaFinder.titleFor("audio", current.label)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("media_inline_audio_player")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.primary,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_audiotrack),
                            contentDescription = null,
                            tint = cs.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (hasError) {
                            Lang.t("অডিও প্লে করা যায়নি")
                        } else if (durationMs > 0L) {
                            "$badge · ${formatMediaMs(positionMs)} / ${formatMediaMs(durationMs)}"
                        } else {
                            "$badge · ${Lang.t("অডিও চলছে")}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasError) cs.error else cs.onPrimaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { onDownload(current) },
                    modifier = Modifier.testTag("audio_mini_download")
                ) {
                    Icon(
                        painter = painterResource(if (isQueued) R.drawable.ic_check else R.drawable.ic_download),
                        contentDescription = Lang.t("ডাউনলোড"),
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { onOpenFullPlayer(current) },
                    modifier = Modifier.testTag("audio_mini_full_player")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_fullscreen),
                        contentDescription = Lang.t("পূর্ণ প্লেয়ার"),
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("audio_mini_close")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.cd_close),
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Seekbar + transport controls
            val progress = when {
                isDraggingSeek -> dragSeekFraction
                durationMs > 0L -> (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                else -> 0f
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (audios.size > 1) {
                    IconButton(
                        onClick = { if (safeIndex > 0) onSelectIndex(safeIndex - 1) },
                        enabled = safeIndex > 0,
                        modifier = Modifier.testTag("audio_mini_prev")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = Lang.t("আগের"),
                            tint = cs.onPrimaryContainer.copy(alpha = if (safeIndex > 0) 1f else 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                exoPlayer.seekTo(0L)
                            }
                            exoPlayer.play()
                        }
                    },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary
                    ),
                    modifier = Modifier.testTag("audio_mini_play_pause")
                ) {
                    if (isBuffering && !hasError) {
                        CircularProgressIndicator(
                            color = cs.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                            contentDescription = Lang.t(if (isPlaying) "বিরতি" else "প্লে"),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (audios.size > 1) {
                    IconButton(
                        onClick = { if (safeIndex < audios.lastIndex) onSelectIndex(safeIndex + 1) },
                        enabled = safeIndex < audios.lastIndex,
                        modifier = Modifier.testTag("audio_mini_next")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_forward),
                            contentDescription = Lang.t("পরের"),
                            tint = cs.onPrimaryContainer.copy(alpha = if (safeIndex < audios.lastIndex) 1f else 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Slider(
                    value = progress,
                    onValueChange = { frac ->
                        isDraggingSeek = true
                        dragSeekFraction = frac
                    },
                    onValueChangeFinished = {
                        if (durationMs > 0L) {
                            val targetMs = (dragSeekFraction * durationMs).toLong().coerceIn(0L, durationMs)
                            exoPlayer.seekTo(targetMs)
                            positionMs = targetMs
                        }
                        isDraggingSeek = false
                    },
                    enabled = durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = cs.primary,
                        activeTrackColor = cs.primary,
                        inactiveTrackColor = cs.onPrimaryContainer.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .testTag("audio_mini_seekbar")
                )
            }
        }
    }
}

private fun formatMediaMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
