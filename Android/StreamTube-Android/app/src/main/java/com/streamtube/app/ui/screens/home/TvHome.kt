package com.streamtube.app.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.streamtube.app.R
import com.streamtube.app.data.model.ContentItem
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.Pager
import com.streamtube.app.ui.components.ErrorState
import com.streamtube.app.ui.components.TvRowMessage
import com.streamtube.app.ui.components.TvRowsPage
import com.streamtube.app.ui.components.TvShortsShelf
import com.streamtube.app.ui.components.TvSkeletonShelf
import com.streamtube.app.ui.components.TvVideoShelf

/*
 * TV Home, laid out like the big-screen YouTube app (see TvShelves.kt): Continue watching,
 * Recommended, Shorts, New from subscriptions, then one row per topic.
 */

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
    val fallback = continueWatching.firstOrNull() ?: forYouItems.firstOrNull { it is VideoItem && !it.isShort } as VideoItem?

    // History loads a moment after the feed: when Continue watching appears above Recommended, show it
    // instead of keeping Recommended at the top (only before the remote has been in the rows).
    LaunchedEffect(continueWatching.isNotEmpty()) {
        if (rows.current < 0 && continueWatching.isNotEmpty() && column.firstVisibleItemIndex == 1 && column.firstVisibleItemScrollOffset == 0) column.scrollToItem(0)
    }
    com.streamtube.app.ui.OnTabReselect(com.streamtube.app.ui.HomeRoute) {
        if (column.firstVisibleItemIndex == 0 && column.firstVisibleItemScrollOffset == 0) forYou.load(refresh = true)
        else column.animateScrollToItem(0)
    }

    TvRowsPage(rows, ready = continueWatching.isNotEmpty() || forYouItems.isNotEmpty(), fallbackHero = fallback) {
        row("continue") {
            if (continueWatching.isNotEmpty()) TvVideoShelf(stringResource(R.string.home_continue), continueWatching, progress)
        }
        row("recommended") {
            PagerShelf(stringResource(R.string.home_recommended), forYou, filter, progress, showError = true)
        }
        row("shorts") {
            if (shorts.size >= 3) TvShortsShelf(stringResource(R.string.nav_shorts), shorts)
        }
        row("recent") {
            PagerShelf(stringResource(R.string.home_new_from_subs), vm.pager(HomeTab.Recent), filter, progress)
        }
        topics.forEach { t ->
            row("topic-${t.labelRes}") { PagerShelf(stringResource(t.labelRes), vm.pager(t), filter, progress) }
        }
    }
}

/** A row fed by one of Home's feeds: loads when it comes into view and keeps loading as the remote goes right. */
@Composable
private fun PagerShelf(
    title: String,
    pager: Pager<ContentItem>,
    filter: com.streamtube.app.data.ContentFilter?,
    progress: Map<String, Float>,
    showError: Boolean = false,
) {
    LaunchedEffect(pager) { pager.load() }
    val state by pager.state.collectAsState()
    val videos = remember(state.items, filter) {
        (filter?.apply(state.items, allowShorts = true) ?: state.items).filterIsInstance<VideoItem>().filter { !it.isShort }
    }
    when {
        videos.isNotEmpty() -> TvVideoShelf(title, videos, progress, onMore = { pager.loadMore() })
        state.loading || (!state.loaded && state.error == null) -> TvSkeletonShelf(title)
        showError && state.error != null -> TvRowMessage {
            ErrorState(state.error.orEmpty(), onRetry = { pager.load(refresh = true) })
        }
        // An empty or failed topic row is left out.
    }
}
