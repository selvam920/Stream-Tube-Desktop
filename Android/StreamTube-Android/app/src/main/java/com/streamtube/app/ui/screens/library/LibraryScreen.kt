package com.streamtube.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AccountCircle
import com.streamtube.app.ui.components.Avatar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.PlaylistSummary
import com.streamtube.app.data.db.SavedPlaylist
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.HideOnScrollScaffold
import com.streamtube.app.ui.components.MainTopBar
import com.streamtube.app.ui.components.NameDialog
import com.streamtube.app.ui.components.PlaylistThumb
import com.streamtube.app.ui.components.SectionHeader
import com.streamtube.app.ui.components.VideoThumbnail
import com.streamtube.app.ui.components.TvCard
import com.streamtube.app.ui.components.TvIconCard
import com.streamtube.app.ui.components.TvRowEnd
import com.streamtube.app.ui.components.TvRowMessage
import com.streamtube.app.ui.components.TvRows
import com.streamtube.app.ui.components.TvRowsPage
import com.streamtube.app.ui.components.TvShelf
import com.streamtube.app.ui.components.TvVideoShelf
import com.streamtube.app.ui.components.tvPlainFocus
import com.streamtube.app.data.db.HistoryEntry
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** The "You" tab: history, playlists, downloads and subscriptions. */
@Composable
fun LibraryScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val history by c.library.history.collectAsState(null)
    val playlists by c.library.playlists.collectAsState(emptyList())
    val saved by c.library.savedPlaylists.collectAsState(emptyList())
    val progress by c.library.progress.collectAsState(emptyMap())
    val downloads by c.downloads.downloads.collectAsState(emptyList())
    val subs by c.library.subscriptions.collectAsState(emptyList())
    val account by c.account.account.collectAsState(null)
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The rows reorder as things are watched and saved: show them from their start, like YouTube.
    val historyRow = androidx.compose.foundation.lazy.rememberLazyListState()
    val playlistRow = androidx.compose.foundation.lazy.rememberLazyListState()
    val historyHead = history?.firstOrNull()?.videoId
    androidx.compose.runtime.LaunchedEffect(historyHead) { historyRow.scrollToItem(0) }
    val playlistOrder = playlists.map { it.id }
    androidx.compose.runtime.LaunchedEffect(playlistOrder) { playlistRow.scrollToItem(0) }
    val syncing by c.accountSync.running.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val isTv = com.streamtube.app.ui.LocalIsTv.current
    val tv: LibraryTvState = androidx.lifecycle.viewmodel.compose.viewModel { LibraryTvState() }
    com.streamtube.app.ui.OnTabReselect(com.streamtube.app.ui.LibraryRoute) {
        if (isTv) tv.rows.column.animateScrollToItem(0) else listState.animateScrollToItem(0)
    }
    val refresh: () -> Unit = {
        if (!refreshing) {
            refreshing = true
            scope.launch {
                try {
                    if (account != null) c.accountSync.sync()
                    else kotlinx.coroutines.delay(400)
                } finally { refreshing = false }
            }
        }
    }

    if (isTv) TvLibrary(tv.rows, history, playlists, saved, progress, downloads.size, subs.size, account, onNewPlaylist = { creating = true })
    else HideOnScrollScaffold(header = { MainTopBar() }) { padding ->
      com.streamtube.app.ui.components.RefreshBox(refreshing || syncing, refresh, padding.calculateTopPadding(), Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            item(key = "account") { AccountHeader(account) { actions.openAccount() } }
            item(key = "history") {
                SectionHeader("History", action = "View all", onAction = { actions.openHistory() })
                val list = history.orEmpty().take(20)
                when {
                    history == null -> Spacer(Modifier.height(120.dp))
                    list.isEmpty() -> Text(
                        if (settings.saveWatchHistory) "Videos you watch will show up here." else "Watch history is paused.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    else -> LazyRow(state = historyRow, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(list, key = { it.videoId }) { h ->
                            val v = h.toVideo()
                            Column(
                                Modifier.width(160.dp).clip(RoundedCornerShape(8.dp))
                                    .combinedClickable(onClick = { actions.playVideo(v) }, onLongClick = { actions.showVideoMenu(v, fromHistory = true) })
                                    .animateItem(),
                            ) {
                                VideoThumbnail(v, Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), progress = progress[v.id] ?: 0f)
                                Row {
                                    Column(Modifier.weight(1f).padding(top = 6.dp)) {
                                        Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(
                                        Icons.Filled.MoreVert, "More actions",
                                        // A 44dp touch area around the 20dp dots.
                                        Modifier.offset(x = 8.dp, y = (-4).dp).size(44.dp).clip(CircleShape).clickable { actions.showVideoMenu(v, fromHistory = true) }.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            item(key = "playlists-header") {
                SectionHeader("Playlists", action = "New", onAction = { creating = true })
            }
            item(key = "playlists") {
                LazyRow(state = playlistRow, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(playlists, key = { "l" + it.id }) { p -> LocalPlaylistTile(p) { actions.openLocalPlaylist(p.id) } }
                    items(saved, key = { "s" + it.url }) { p -> SavedPlaylistTile(p) { actions.openPlaylist(p.url) } }
                    item(key = "new") { NewPlaylistTile { creating = true } }
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "links") {
                Column {
                    LibraryLink(Icons.Outlined.History, "History", null) { actions.openHistory() }
                    LibraryLink(Icons.Outlined.WatchLater, "Watch later", playlists.firstOrNull { it.id == AppDatabase.WATCH_LATER }?.count?.let { "$it videos" }) { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) }
                    LibraryLink(Icons.Outlined.ThumbUp, "Liked videos", playlists.firstOrNull { it.id == AppDatabase.LIKED }?.count?.let { "$it videos" }) { actions.openLocalPlaylist(AppDatabase.LIKED) }
                    LibraryLink(Icons.Outlined.Download, "Downloads", downloads.size.takeIf { it > 0 }?.let { "$it ${if (it == 1) "file" else "files"}" }) { actions.openDownloads() }
                    LibraryLink(Icons.Outlined.Subscriptions, "Subscriptions", subs.size.takeIf { it > 0 }?.let { "$it channels" }) { actions.openSubscriptionsManager() }
                    LibraryLink(Icons.Outlined.Settings, "Settings", null) { actions.openSettings() }
                }
            }
        }
      }
    }
    if (creating) NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        scope.launch {
            val id = c.library.createPlaylist(name)
            actions.toast("Created \"$name\"", "Open") { actions.openLocalPlaylist(id) }
        }
    }
}

/** The account at the top of the You tab, like YouTube's: avatar, name and handle, or a sign-in prompt. */
@Composable
private fun AccountHeader(account: com.streamtube.app.data.account.AccountInfo?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (account != null) {
            Avatar(account.avatar, 64.dp)
        } else {
            Box(Modifier.size(64.dp).clip(CircleShape).background(StreamTubeTheme.extra.chip), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AccountCircle, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(account?.name ?: "You're not signed in", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                account?.let { listOfNotNull(it.handle, "Manage account").joinToString(" · ") } ?: "Sign in to like, subscribe and comment ›",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalPlaylistTile(p: PlaylistSummary, onClick: () -> Unit) {
    Column(Modifier.width(160.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        PlaylistThumb(p.thumbnail, p.count.toLong(), Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (p.system != 0) "Private • Auto" else "Private", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SavedPlaylistTile(p: SavedPlaylist, onClick: () -> Unit) {
    Column(Modifier.width(160.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        PlaylistThumb(p.thumbnail, p.count, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.uploader, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewPlaylistTile(onClick: () -> Unit) {
    Column(Modifier.width(160.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(StreamTubeTheme.extra.chip),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Add, null, Modifier.size(32.dp)) }
        Spacer(Modifier.height(6.dp))
        Text("New playlist", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun LibraryLink(icon: ImageVector, label: String, detail: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(24.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** Keeps the TV rows of the You tab while a video plays and while another tab is open. */
class LibraryTvState : androidx.lifecycle.ViewModel() {
    internal val rows = TvRows()
}

/**
 * The You tab on TV, in rows like Home: your account and links, then History, Watch later, Liked
 * videos and Playlists. The remote starts on History; Up reaches the account row.
 */
@Composable
private fun TvLibrary(
    rows: TvRows,
    history: List<HistoryEntry>?,
    playlists: List<PlaylistSummary>,
    saved: List<SavedPlaylist>,
    progress: Map<String, Float>,
    downloads: Int,
    channels: Int,
    account: com.streamtube.app.data.account.AccountInfo?,
    onNewPlaylist: () -> Unit,
) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val watchLater by remember { c.library.playlistVideos(AppDatabase.WATCH_LATER) }.collectAsState(null)
    val liked by remember { c.library.playlistVideos(AppDatabase.LIKED) }.collectAsState(null)
    val watched = remember(history) { history.orEmpty().take(30).map { it.toVideo() } }
    val laterVideos = remember(watchLater) { watchLater.orEmpty().map { it.toVideo() } }
    val likedVideos = remember(liked) { liked.orEmpty().map { it.toVideo() } }
    val own = remember(playlists) { playlists.filter { it.system == 0 } }

    TvRowsPage(rows, ready = history != null && watchLater != null && liked != null, fallbackHero = watched.firstOrNull() ?: laterVideos.firstOrNull(), startRow = 1) {
        row("you") {
            val links = listOf<Triple<ImageVector?, String, Pair<String?, () -> Unit>>>(
                Triple(Icons.Outlined.AccountCircle, account?.name ?: "Sign in", (account?.handle ?: if (account == null) "Like, subscribe and comment" else "Manage account") to { actions.openAccount() }),
                Triple(Icons.Outlined.History, "History", "Everything you've watched" to { actions.openHistory() }),
                Triple(Icons.Outlined.Download, "Downloads", (if (downloads > 0) "$downloads ${if (downloads == 1) "file" else "files"}" else null) to { actions.openDownloads() }),
                Triple(Icons.Outlined.Subscriptions, "Subscriptions", (if (channels > 0) "$channels channels" else null) to { actions.openSubscriptionsManager() }),
                Triple(Icons.Outlined.Settings, "Settings", null to { actions.openSettings() }),
            )
            TvShelf(account?.name ?: "You", links.size, key = { links[it].second }) { i, req, focused ->
                val (icon, label, rest) = links[i]
                TvIconCard(
                    icon, label, rest.first, req, onFocused = tvPlainFocus(focused), onClick = rest.second,
                    avatar = if (i == 0) account?.avatar else null,
                )
            }
        }
        row("history") {
            if (watched.isNotEmpty()) TvVideoShelf(
                "History", watched, progress, fromHistory = true,
                end = TvRowEnd(Icons.Outlined.History, "View all") { actions.openHistory() },
            )
            else if (history != null) TvRowMessage {
                Text(
                    if (settings.saveWatchHistory) "Videos you watch will show up here." else "Watch history is paused.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        row("watch-later") {
            if (laterVideos.isNotEmpty()) TvVideoShelf(
                "Watch later", laterVideos, progress, queueTitle = "Watch later", playlistId = AppDatabase.WATCH_LATER,
                end = TvRowEnd(Icons.Outlined.WatchLater, "Open playlist") { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) },
            )
        }
        row("liked") {
            if (likedVideos.isNotEmpty()) TvVideoShelf(
                "Liked videos", likedVideos, progress, queueTitle = "Liked videos", playlistId = AppDatabase.LIKED,
                end = TvRowEnd(Icons.Outlined.ThumbUp, "Open playlist") { actions.openLocalPlaylist(AppDatabase.LIKED) },
            )
        }
        row("playlists") {
            val count = own.size + saved.size + 1
            TvShelf("Playlists", count, key = { i -> if (i < own.size) "l" + own[i].id else if (i < own.size + saved.size) "s" + saved[i - own.size].url else "new" }) { i, req, focused ->
                val onFocused = tvPlainFocus(focused)
                when {
                    i < own.size -> own[i].let { p ->
                        TvCard(p.name, "${p.count} videos", req, onFocused, onClick = { actions.openLocalPlaylist(p.id) }) { m ->
                            PlaylistThumb(p.thumbnail, p.count.toLong(), m)
                        }
                    }
                    i < own.size + saved.size -> saved[i - own.size].let { p ->
                        TvCard(p.name, p.uploader, req, onFocused, onClick = { actions.openPlaylist(p.url) }) { m ->
                            PlaylistThumb(p.thumbnail, p.count, m)
                        }
                    }
                    else -> TvIconCard(Icons.Outlined.Add, "New playlist", null, req, onFocused, onClick = onNewPlaylist)
                }
            }
        }
    }
}
