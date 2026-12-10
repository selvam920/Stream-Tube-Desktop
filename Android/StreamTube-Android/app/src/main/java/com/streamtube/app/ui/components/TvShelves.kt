package com.streamtube.app.ui.components

import android.view.LayoutInflater
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.streamtube.app.R
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.MediaSources
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The TV pages (Home, Subscriptions, You), laid out like the big-screen YouTube app: the focused
 * video shown large at the top, and rows of cards under it. Up/Down moves a whole row and the
 * focused row always sits in the same place; each row remembers where the remote was in it.
 * After a moment on a video, the top plays it without sound.
 */

private val HERO_HEIGHT = 200.dp
private val SIDE = 24.dp
private val GAP = 14.dp
internal val TV_CARD_WIDTH = 200.dp
private val SHORT_WIDTH = 104.dp
private val CARD_SHAPE = RoundedCornerShape(8.dp)
private const val PREVIEW_DELAY_MS = 2_000L

/**
 * Where the remote is on a TV page. Kept in the page's view model: the page stays put while a video
 * plays full screen, and Back should land on the card that was played, with every row where it was.
 *
 * Up/Down go row to row, onto the card the remote last left in that row. The default nearest-item
 * search picked whatever card sat above or below, and found nothing once the row above had scrolled away.
 */
internal class TvRows {
    /** Rows (by list index) that have shown cards; a row stays here after it scrolls out of view. */
    val seen = mutableSetOf<Int>()
    /** The remembered card of each row on screen now. */
    val requesters = mutableMapOf<Int, FocusRequester>()
    /** The row the remote is in, -1 before it has been in any. */
    var current = -1

    val column = LazyListState()
    val rowStates = HashMap<Int, LazyListState>()
    val last = mutableStateMapOf<Int, Int>()
    val firstKeys = HashMap<Int, String>()
    /** The video shown at the top: the last one the remote was on. */
    var hero by mutableStateOf<VideoItem?>(null)
    /** The video card the remote is on now (null on a Short, a playlist or a link), for the preview. */
    var focusedVideo by mutableStateOf<VideoItem?>(null)
    /** The remote is in the rows (not in the side rail or a menu). */
    var inRows by mutableStateOf(false)
    var playedRow = -1
    var playedLast: Map<Int, Int> = emptyMap()
}

private val LocalRows = staticCompositionLocalOf { TvRows() }
private val LocalRowIndex = staticCompositionLocalOf { 0 }

/** Builds the rows of a [TvRowsPage]: every entry is one row (its list index is its row number). */
internal class TvRowsScope(private val list: LazyListScope) {
    private var index = 0
    fun row(key: Any, content: @Composable () -> Unit) {
        val i = index++
        list.item(key) { CompositionLocalProvider(LocalRowIndex provides i, content = content) }
    }
}

/**
 * A TV page: the preview at the top and [rows] under it. Opening the page puts the remote on the
 * card it was on, else on the first row from [startRow] that has cards. [ready] says the rows have
 * something to focus.
 */
@Composable
internal fun TvRowsPage(
    rows: TvRows,
    ready: Boolean,
    fallbackHero: VideoItem?,
    startRow: Int = 0,
    banner: @Composable ColumnScope.() -> Unit = {},
    content: TvRowsScope.() -> Unit,
) {
    val c = LocalContainer.current
    val column = rows.column
    val scope = rememberCoroutineScope()

    /** Puts the remote on [target]'s remembered card, scrolling the row back into view first if needed. */
    fun focusRow(target: Int) {
        val req = rows.requesters[target]
        if (req != null && runCatching { req.requestFocus() }.isSuccess) return
        scope.launch {
            column.scrollToItem(target)
            withFrameNanos { }
            rows.requesters[target]?.let { r -> runCatching { r.requestFocus() } }
        }
    }
    fun step(dir: Int): Boolean {
        val target = (if (dir > 0) rows.seen.filter { it > rows.current }.minOrNull() else rows.seen.filter { it < rows.current }.maxOrNull())
            ?: return false
        focusRow(target)
        return true
    }

    /** The row the remote goes to on entering the rows: the one it was in, else the first from [startRow]. */
    fun entryRow(): Int? = if (rows.current >= 0) rows.current else rows.seen.filter { it >= startRow }.minOrNull() ?: rows.seen.minOrNull()

    // Opening the page puts the remote in the rows, not in the side rail.
    val rowsReq = remember { FocusRequester() }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        delay(150)
        val target = entryRow()
        if (target != null) focusRow(target) else runCatching { rowsReq.requestFocus() }
    }
    // Back from a video: the closed player hands focus to the first card it finds, so put the remote
    // back on the card that was played.
    val playingId = c.player.state.collectAsState().value.current?.id
    LaunchedEffect(playingId) {
        if (playingId != null) {
            // Noted as the video starts: the focus Android hands out on the way back overwrites both.
            if (rows.current >= 0) { rows.playedRow = rows.current; rows.playedLast = rows.last.toMap() }
            return@LaunchedEffect
        }
        val row = rows.playedRow.takeIf { it >= 0 } ?: return@LaunchedEffect
        rows.playedRow = -1
        delay(100)
        rows.last.putAll(rows.playedLast)
        rows.current = row
        withFrameNanos { }
        focusRow(row)
    }

    // The preview plays only while the remote is on a video in the rows, the page is in front and no
    // video is playing.
    val settings = LocalSettings.current
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val previewing = rows.focusedVideo?.takeIf { settings.tvPreview && rows.inRows && resumed && playingId == null }

    Column(Modifier.fillMaxSize()) {
        TvHero(rows.hero ?: fallbackHero, previewing)
        banner()
        // The focused card's row comes up under the preview, with its title showing.
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(32.dp), LocalRows provides rows) {
            LazyColumn(
                state = column,
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .onPreviewKeyEvent { e ->
                        val dir = when (e.key) { Key.DirectionDown -> 1; Key.DirectionUp -> -1; else -> 0 }
                        dir != 0 && e.type == KeyEventType.KeyDown && rows.current >= 0 && step(dir)
                    }
                    .onFocusChanged { rows.inRows = it.hasFocus }
                    // Coming in from the side rail (or back from a video), go to the remembered card of
                    // the remembered row, not whichever card happens to sit next to where focus was.
                    .focusProperties {
                        onEnter = {
                            // Not before the rows have loaded: the remote would land on whichever row
                            // happened to be there first. Once ready, the page brings it in itself.
                            if (!ready) cancelFocusChange()
                            else entryRow()?.let { rows.requesters[it] }?.let { req -> runCatching { req.requestFocus() } }
                        }
                    }
                    .focusRequester(rowsReq).focusGroup(),
                contentPadding = PaddingValues(bottom = 160.dp),
            ) { TvRowsScope(this).content() }
        }
    }
}

/** The focused video, large: its thumbnail (or its muted preview) fading into the page on the right, its title and channel on the left. */
@Composable
private fun TvHero(video: VideoItem?, preview: VideoItem?) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        if (video != null) {
            val branding = rememberBranding(video)
            Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.62f).clipToBounds()) {
                Crossfade(branding.thumbnail ?: video.thumbnail, animationSpec = tween(250), label = "hero") { url ->
                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                if (preview != null && preview.id == video.id) HeroPreview(preview)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg, 0.45f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to bg)))
            }
        }
        Column(Modifier.padding(start = SIDE, top = 18.dp).width(420.dp)) {
            AppLogo()
            Spacer(Modifier.height(16.dp))
            if (video != null) {
                val c = LocalContainer.current
                val s = LocalSettings.current
                val branding = rememberBranding(video)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val avatar = video.channelAvatar ?: c.youtube.knownAvatar(video.channelUrl)
                    if (avatar != null && !s.hideChannelAvatars) { Avatar(avatar, 22.dp); Spacer(Modifier.width(8.dp)) }
                    Text(video.channelName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    branding.title ?: video.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(heroMeta(video, s.hideViewCounts), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.home_tv_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
            }
        }
    }
}

/**
 * Plays [video] without sound over the thumbnail, after a moment on its card, like the big-screen
 * YouTube app. Its own small player: the real one (and its history and queue) is never touched. Any
 * failure leaves the thumbnail showing.
 */
@Composable
private fun HeroPreview(video: VideoItem) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply { volume = 0f; repeatMode = Player.REPEAT_MODE_OFF }
    }
    var showing by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { showing = true }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) showing = false }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { showing = false }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    LaunchedEffect(video.id) {
        // A new card: the last video's picture goes at once, the thumbnail shows until this one plays.
        showing = false
        player.stop()
        player.clearMediaItems()
        if (video.isLive || video.isShort || video.isUpcoming) return@LaunchedEffect
        delay(PREVIEW_DELAY_MS)
        val details = runCatching { c.youtube.video(video.id) }.getOrNull() ?: return@LaunchedEffect
        val source = runCatching { MediaSources.preview(details) }.getOrNull() ?: return@LaunchedEffect
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }
    val alpha by animateFloatAsState(if (showing) 1f else 0f, tween(400), label = "preview")
    AndroidView(
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(false)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                clipChildren = true
                clipToPadding = true
                this.player = player
            }
        },
        onRelease = { it.player = null },
        // Zoomed to fill the box, so the picture is bigger than the view: clip it to the box.
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha; clip = true },
    )
}

private fun heroMeta(v: VideoItem, hideViews: Boolean): String {
    val views = if (hideViews) null else if (v.isLive) Format.watching(v.viewCount) else Format.views(v.viewCount)
    if (v.isLive) return Format.meta("LIVE", views)
    val time = v.uploadedAt?.let { Format.relative(it) } ?: v.uploadedText
    val length = if (v.durationSec > 0) Format.duration(v.durationSec) else null
    return Format.meta(views, time, length)
}

/** A card at the end of a row that opens something (the channel, the whole playlist). */
internal class TvRowEnd(val icon: ImageVector, val label: String, val avatar: String? = null, val onClick: () -> Unit)

/**
 * A row of videos. With [queueTitle], OK plays the row as a queue (a playlist); [playlistId] and
 * [fromHistory] give the video menu its playlist or history actions.
 */
@Composable
internal fun TvVideoShelf(
    title: String,
    videos: List<VideoItem>,
    progress: Map<String, Float>,
    onMore: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    queueTitle: String? = null,
    playlistId: Long? = null,
    fromHistory: Boolean = false,
    end: TvRowEnd? = null,
) {
    val rows = LocalRows.current
    val count = videos.size + if (end != null) 1 else 0
    TvShelf(title, count, key = { if (it < videos.size) videos[it].id else "end" }, itemWidth = TV_CARD_WIDTH, onMore = onMore, leading = leading) { i, req, focused ->
        if (i < videos.size) {
            val v = videos[i]
            TvVideoCard(v, progress[v.id] ?: 0f, req, queue = if (queueTitle != null) videos else null, queueTitle, playlistId, fromHistory) {
                focused(); rows.hero = v; rows.focusedVideo = v
            }
        } else if (end != null) {
            TvIconCard(end.icon, end.label, null, req, onFocused = { focused(); rows.focusedVideo = null }, onClick = end.onClick, avatar = end.avatar)
        }
    }
}

@Composable
internal fun TvShortsShelf(title: String, shorts: List<VideoItem>) {
    val rows = LocalRows.current
    TvShelf(title, shorts.size, key = { shorts[it].id }, itemWidth = SHORT_WIDTH) { i, req, focused ->
        val v = shorts[i]
        ShortCard(
            v, shorts,
            Modifier.width(SHORT_WIDTH)
                .then(if (req != null) Modifier.focusRequester(req) else Modifier)
                .onFocusChanged { if (it.isFocused) { focused(); rows.hero = v; rows.focusedVideo = null } },
        )
    }
}

/**
 * One row: a title over a sideways list. The remote enters the row on the card it last left (the
 * first card the first time), and the focused card stays second from the left as it moves. Cards
 * that are not videos call [TvRows.focusedVideo] off through [item]'s `focused`.
 */
@Composable
internal fun TvShelf(
    title: String,
    count: Int,
    key: (Int) -> Any,
    itemWidth: Dp = TV_CARD_WIDTH,
    onMore: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    item: @Composable (index: Int, req: FocusRequester?, focused: () -> Unit) -> Unit,
) {
    val rows = LocalRows.current
    val rowIndex = LocalRowIndex.current
    val state: LazyListState = remember(rows, rowIndex) { rows.rowStates.getOrPut(rowIndex) { LazyListState() } }
    val last = (rows.last[rowIndex] ?: 0).let { if (it > count - 1) 0 else it }
    // A refreshed row (or a newly watched video at the front of Continue watching) starts again from its first card.
    val firstKey = if (count > 0) key(0).toString() else null
    LaunchedEffect(firstKey) {
        val seenFirst = rows.firstKeys[rowIndex]
        if (firstKey != null && firstKey != seenFirst) {
            if (seenFirst != null) { rows.last[rowIndex] = 0; state.scrollToItem(0) }
            rows.firstKeys[rowIndex] = firstKey
        }
    }
    val req = remember { FocusRequester() }
    DisposableEffect(rows, rowIndex, req) {
        rows.seen += rowIndex
        rows.requesters[rowIndex] = req
        onDispose {
            if (rows.requesters[rowIndex] === req) rows.requesters.remove(rowIndex)
        }
    }
    if (onMore != null) state.OnNearEnd { onMore() }
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        TvShelfTitle(title, leading)
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(SIDE + itemWidth + GAP)) {
            LazyRow(
                state = state,
                contentPadding = PaddingValues(horizontal = SIDE, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(GAP),
                modifier = Modifier.fillMaxWidth().focusGroup(),
            ) {
                items(count, key = key) { i -> item(i, if (i == last) req else null) { rows.last[rowIndex] = i; rows.current = rowIndex } }
            }
        }
    }
}

@Composable
private fun TvShelfTitle(title: String, leading: (@Composable () -> Unit)?) {
    Row(Modifier.padding(start = SIDE, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A card in a TV row: a 16:9 picture, a title and a line under it. Focus rings and lifts it; OK
 * opens it, holding OK (or the remote's Menu key) calls [onMenu].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvCard(
    title: String,
    subtitle: String?,
    req: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onMenu: (() -> Unit)? = null,
    picture: @Composable (Modifier) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(150), label = "card")
    val ring = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.width(TV_CARD_WIDTH)
            .then(if (req != null) Modifier.focusRequester(req) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .onPreviewKeyEvent {
                if (it.key != Key.Menu || onMenu == null) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyUp) onMenu()
                true
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .combinedClickable(interactionSource = null, indication = null, onLongClick = onMenu, onClick = onClick),
    ) {
        picture(Modifier.fillMaxWidth().then(if (focused) Modifier.border(3.dp, ring, CARD_SHAPE) else Modifier))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
        )
        if (subtitle != null) Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** A video in a TV row: thumbnail, two lines of title, channel and views. */
@Composable
internal fun TvVideoCard(
    video: VideoItem,
    progress: Float,
    req: FocusRequester?,
    queue: List<VideoItem>? = null,
    queueTitle: String? = null,
    playlistId: Long? = null,
    fromHistory: Boolean = false,
    onFocused: () -> Unit,
) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    val branding = rememberBranding(video)
    val views = if (s.hideViewCounts) null else if (video.isLive) Format.watching(video.viewCount) else Format.views(video.viewCount)
    TvCard(
        title = branding.title ?: video.title,
        subtitle = Format.meta(video.channelName, views),
        req = req,
        onFocused = onFocused,
        onClick = {
            if (video.isShort && !s.shortsInRegularPlayer) actions.openShort(video) else actions.playVideo(video, queue, queueTitle)
        },
        onMenu = { actions.showVideoMenu(video, playlistId, fromHistory) },
    ) { m -> VideoThumbnail(video, m, shape = CARD_SHAPE, thumbnailOverride = branding.thumbnail, progress = progress) }
}

/** A card with an icon (or a picture, such as an avatar) in place of a thumbnail: a link or "New playlist". */
@Composable
internal fun TvIconCard(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    req: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    avatar: String? = null,
) {
    TvCard(title, subtitle, req, onFocused, onClick) { m ->
        Box(m.aspectRatio(16f / 9f).background(StreamTubeTheme.extra.chip, CARD_SHAPE), contentAlignment = Alignment.Center) {
            when {
                avatar != null -> Avatar(avatar, 64.dp)
                icon != null -> Icon(icon, null, Modifier.size(36.dp))
            }
        }
    }
}

/** For the cards of [TvShelf] that are not videos: notes the card and stops any preview. */
@Composable
internal fun tvPlainFocus(focused: () -> Unit): () -> Unit {
    val rows = LocalRows.current
    return { focused(); rows.focusedVideo = null }
}

@Composable
internal fun TvSkeletonShelf(title: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        TvShelfTitle(title, null)
        Row(Modifier.padding(horizontal = SIDE, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            repeat(5) {
                Column(Modifier.width(TV_CARD_WIDTH)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(StreamTubeTheme.extra.skeleton, CARD_SHAPE))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.9f).height(12.dp).background(StreamTubeTheme.extra.skeleton, RoundedCornerShape(4.dp)))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(width = 110.dp, height = 10.dp).background(StreamTubeTheme.extra.skeleton, RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}

/** A message in place of the rows (nothing here yet, an error), centred under the preview. */
@Composable
internal fun TvRowMessage(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

/**
 * Scrolls a list so the focused item sits [lead] from its start, instead of the default "just
 * enough to show it", which left the focused card at the screen edge.
 */
@Composable
private fun rememberPivot(lead: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { lead.toPx() }
    return remember(px) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - px
        }
    }
}
