package com.streamtube.app.ui.screens.home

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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.streamtube.app.R
import com.streamtube.app.data.model.ContentItem
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.Pager
import com.streamtube.app.ui.components.AppLogo
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.ErrorState
import com.streamtube.app.ui.components.OnNearEnd
import com.streamtube.app.ui.components.ShortCard
import com.streamtube.app.ui.components.VideoThumbnail
import com.streamtube.app.ui.components.rememberBranding
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos

/*
 * TV Home, laid out like the big-screen YouTube app: the focused video shown large at the top, and
 * rows of videos under it (Continue watching, Recommended, Shorts, New from subscriptions, then one
 * row per topic). Up/Down moves a whole row and the focused row always sits in the same place; each
 * row remembers where the remote was in it.
 */

private val HERO_HEIGHT = 200.dp
private val SIDE = 24.dp
private val GAP = 14.dp
private val CARD_WIDTH = 200.dp
private val SHORT_WIDTH = 104.dp
private val CARD_SHAPE = RoundedCornerShape(8.dp)

/**
 * Up/Down go row to row, onto the card the remote last left in that row. The default nearest-item
 * search picked whatever card sat above or below, and found nothing once the row above had scrolled away.
 */
internal class TvRows {
    /** Rows (by list index) that have shown videos; a row stays here after it scrolls out of view. */
    val seen = mutableSetOf<Int>()
    /** The remembered card of each row on screen now. */
    val requesters = mutableMapOf<Int, FocusRequester>()
    /** The row the remote is in, -1 before it has been in any. */
    var current = -1

    // Kept in the view model with the rest: Home leaves the screen while a video plays full screen,
    // and Back should land on the card that was played, with every row where it was.
    val column = LazyListState()
    val rowStates = HashMap<Int, LazyListState>()
    val last = mutableStateMapOf<Int, Int>()
    val firstKeys = HashMap<Int, String>()
    var hero by mutableStateOf<VideoItem?>(null)
    var playedRow = -1
    var playedLast: Map<Int, Int> = emptyMap()
}

private val LocalRows = staticCompositionLocalOf { TvRows() }
private val LocalRowIndex = staticCompositionLocalOf { 0 }

@Composable
internal fun TvHome(vm: HomeViewModel, showTopics: Boolean) {
    val c = LocalContainer.current
    val settings = LocalSettings.current
    val filter by vm.filter.collectAsState()
    val progress by vm.progress.collectAsState()
    val history by c.library.history.collectAsState(emptyList())

    val forYou = vm.pager(HomeTab.ForYou)
    LaunchedEffect(Unit) { forYou.load() }
    val forYouState by forYou.state.collectAsState()
    val forYouItems = remember(forYouState.items, filter) { filter?.apply(forYouState.items, allowShorts = true) ?: forYouState.items }
    val shorts = remember(forYouItems, settings.hideShorts) {
        if (settings.hideShorts) emptyList() else forYouItems.filterIsInstance<VideoItem>().filter { it.isShort }
    }
    // Started but not finished, newest first.
    val continueWatching = remember(history, progress) {
        history.asSequence().filter { !it.isShort && (progress[it.videoId] ?: 0f) in 0.03f..0.92f }.take(20).map { it.toVideo() }.toList()
    }
    val topics = if (showTopics) vm.tabs.filterIsInstance<HomeTab.Topic>() else emptyList()

    val rows = vm.tvRows
    val column = rows.column
    val shown = rows.hero ?: continueWatching.firstOrNull() ?: forYouItems.firstOrNull { it is VideoItem && !it.isShort } as VideoItem?
    val onFocused: (VideoItem) -> Unit = { rows.hero = it }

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

    // History loads a moment after the feed: when Continue watching appears above Recommended, show it
    // instead of keeping Recommended at the top (only before the remote has been in the rows).
    LaunchedEffect(continueWatching.isNotEmpty()) {
        if (rows.current < 0 && continueWatching.isNotEmpty() && column.firstVisibleItemIndex == 1 && column.firstVisibleItemScrollOffset == 0) column.scrollToItem(0)
    }
    // Opening Home puts the remote in the rows, not in the side rail: on the card it was on (back from
    // a video, or from another tab), else on the first row.
    val rowsReq = remember { FocusRequester() }
    val ready = continueWatching.isNotEmpty() || forYouItems.isNotEmpty()
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        delay(150)
        if (rows.current >= 0) focusRow(rows.current) else runCatching { rowsReq.requestFocus() }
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
    com.streamtube.app.ui.OnTabReselect(com.streamtube.app.ui.HomeRoute) {
        if (column.firstVisibleItemIndex == 0 && column.firstVisibleItemScrollOffset == 0) forYou.load(refresh = true)
        else column.animateScrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        TvHero(shown)
        // The focused card's row comes up under the preview, with its title showing.
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(32.dp), LocalRows provides rows) {
            LazyColumn(
                state = column,
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .onPreviewKeyEvent { e ->
                        val dir = when (e.key) { Key.DirectionDown -> 1; Key.DirectionUp -> -1; else -> 0 }
                        dir != 0 && e.type == KeyEventType.KeyDown && rows.current >= 0 && step(dir)
                    }
                    .focusRequester(rowsReq).focusGroup(),
                contentPadding = PaddingValues(bottom = 160.dp),
            ) {
                var index = 0
                fun row(key: String, content: @Composable () -> Unit) {
                    val i = index++
                    item(key) { CompositionLocalProvider(LocalRowIndex provides i, content = content) }
                }
                row("continue") {
                    if (continueWatching.isNotEmpty()) VideoShelf(
                        stringResource(R.string.home_continue), continueWatching, progress, onFocused = onFocused,
                    )
                }
                row("recommended") {
                    PagerShelf(stringResource(R.string.home_recommended), forYou, filter, progress, showError = true, onFocused = onFocused)
                }
                row("shorts") {
                    if (shorts.size >= 3) ShortsShelf(stringResource(R.string.nav_shorts), shorts, onFocused = onFocused)
                }
                row("recent") {
                    PagerShelf(stringResource(R.string.home_new_from_subs), vm.pager(HomeTab.Recent), filter, progress, onFocused = onFocused)
                }
                topics.forEach { t ->
                    row("topic-${t.labelRes}") { PagerShelf(stringResource(t.labelRes), vm.pager(t), filter, progress, onFocused = onFocused) }
                }
            }
        }
    }
}

/** The focused video, large: its thumbnail fading into the page on the right, its title and channel on the left. */
@Composable
private fun TvHero(video: VideoItem?) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        if (video != null) {
            val branding = rememberBranding(video)
            Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.62f)) {
                Crossfade(branding.thumbnail ?: video.thumbnail, animationSpec = tween(250), label = "hero") { url ->
                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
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

private fun heroMeta(v: VideoItem, hideViews: Boolean): String {
    val views = if (hideViews) null else if (v.isLive) Format.watching(v.viewCount) else Format.views(v.viewCount)
    if (v.isLive) return Format.meta("LIVE", views)
    val time = v.uploadedAt?.let { Format.relative(it) } ?: v.uploadedText
    val length = if (v.durationSec > 0) Format.duration(v.durationSec) else null
    return Format.meta(views, time, length)
}

/** A row fed by one of Home's feeds: loads when it comes into view and keeps loading as the remote goes right. */
@Composable
private fun PagerShelf(
    title: String,
    pager: Pager<ContentItem>,
    filter: com.streamtube.app.data.ContentFilter?,
    progress: Map<String, Float>,
    showError: Boolean = false,
    onFocused: (VideoItem) -> Unit,
) {
    LaunchedEffect(pager) { pager.load() }
    val state by pager.state.collectAsState()
    val videos = remember(state.items, filter) {
        (filter?.apply(state.items, allowShorts = true) ?: state.items).filterIsInstance<VideoItem>().filter { !it.isShort }
    }
    when {
        videos.isNotEmpty() -> VideoShelf(title, videos, progress, onMore = { pager.loadMore() }, onFocused = onFocused)
        state.loading || (!state.loaded && state.error == null) -> SkeletonShelf(title)
        showError && state.error != null -> Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ErrorState(state.error.orEmpty(), onRetry = { pager.load(refresh = true) })
        }
        // An empty or failed topic row is left out.
    }
}

@Composable
private fun VideoShelf(
    title: String,
    videos: List<VideoItem>,
    progress: Map<String, Float>,
    onMore: (() -> Unit)? = null,
    onFocused: (VideoItem) -> Unit,
) {
    Shelf(title, videos.size, key = { videos[it].id }, itemWidth = CARD_WIDTH, onMore = onMore) { i, req, focused ->
        val v = videos[i]
        TvVideoCard(v, progress[v.id] ?: 0f, req) { focused(); onFocused(v) }
    }
}

@Composable
private fun ShortsShelf(title: String, shorts: List<VideoItem>, onFocused: (VideoItem) -> Unit) {
    Shelf(title, shorts.size, key = { shorts[it].id }, itemWidth = SHORT_WIDTH) { i, req, focused ->
        val v = shorts[i]
        ShortCard(
            v, shorts,
            Modifier.width(SHORT_WIDTH)
                .then(if (req != null) Modifier.focusRequester(req) else Modifier)
                .onFocusChanged { if (it.isFocused) { focused(); onFocused(v) } },
        )
    }
}

/**
 * One row: a title over a sideways list. The remote enters the row on the card it last left (the
 * first card the first time), and the focused card stays second from the left as it moves.
 */
@Composable
private fun Shelf(
    title: String,
    count: Int,
    key: (Int) -> Any,
    itemWidth: Dp,
    onMore: (() -> Unit)? = null,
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
        onDispose { if (rows.requesters[rowIndex] === req) rows.requesters.remove(rowIndex) }
    }
    if (onMore != null) state.OnNearEnd { onMore() }
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(start = SIDE, top = 6.dp),
        )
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

/** A video in a TV row: thumbnail, two lines of title, channel and views. Focus rings and lifts it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvVideoCard(video: VideoItem, progress: Float, req: FocusRequester?, onFocused: () -> Unit) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    val branding = rememberBranding(video)
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(150), label = "card")
    val ring = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.width(CARD_WIDTH)
            .then(if (req != null) Modifier.focusRequester(req) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            // The remote's Menu key opens the video menu too (holding OK does as well).
            .onPreviewKeyEvent {
                if (it.key != Key.Menu) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyUp) actions.showVideoMenu(video)
                true
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClick = { actions.showVideoMenu(video) },
                onClick = { if (video.isShort && !s.shortsInRegularPlayer) actions.openShort(video) else actions.playVideo(video, null) },
            ),
    ) {
        VideoThumbnail(
            video,
            Modifier.fillMaxWidth().then(if (focused) Modifier.border(3.dp, ring, CARD_SHAPE) else Modifier),
            shape = CARD_SHAPE,
            thumbnailOverride = branding.thumbnail,
            progress = progress,
        )
        Text(
            branding.title ?: video.title,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
        )
        val views = if (s.hideViewCounts) null else if (video.isLive) Format.watching(video.viewCount) else Format.views(video.viewCount)
        Text(
            Format.meta(video.channelName, views),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun SkeletonShelf(title: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = SIDE, top = 6.dp))
        Row(Modifier.padding(horizontal = SIDE, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            repeat(5) {
                Column(Modifier.width(CARD_WIDTH)) {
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
