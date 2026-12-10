package com.streamtube.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.MusicMode
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.ui.LocalIsTv
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay

/**
 * A song's cover art: the video's full-resolution frame, else the medium one (both 16:9 without
 * letterbox bars), cropped to the square or frame it is shown in, as the desktop app does.
 */
@Composable
fun CoverArt(id: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = "https://i.ytimg.com/vi/$id/maxresdefault.jpg",
        contentDescription = null,
        error = rememberAsyncImagePainter("https://i.ytimg.com/vi/$id/mqdefault.jpg"),
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

/** Where "Now playing" puts the cover art (or the video), inside the open player. */
@Immutable
data class MusicLayout(val wide: Boolean, val leftW: Dp, val artX: Dp, val artY: Dp, val artW: Dp, val artH: Dp)

fun musicLayout(fullW: Dp, fullH: Dp, statusTop: Dp, video: Boolean): MusicLayout {
    // Wide screens (tablets, TV, landscape) put Up next beside the art, like YouTube Music.
    // Landscape only: a portrait tablet stacks, which leaves the art room to be big.
    val wide = fullW > 560.dp && fullW > fullH * 1.1f
    val leftW = if (wide) fullW - (fullW * 0.4f).coerceIn(320.dp, 440.dp) else fullW
    val top = statusTop + 56.dp
    val maxH = (if (wide) fullH - top - 190.dp else fullH * 0.4f).coerceAtLeast(80.dp)
    val maxW = (leftW - 48.dp).coerceAtLeast(80.dp)
    val w: Dp
    val h: Dp
    if (video) {
        w = minOf(maxW, maxH * 16f / 9f); h = w * 9f / 16f
    } else {
        w = minOf(maxW, maxH); h = w
    }
    return MusicLayout(wide, leftW, (leftW - w) / 2, top, w, h)
}

/**
 * Music mode's "Now playing": the Song / Video switch, the title, the transport and what plays
 * next. The art itself is the player's video box, placed by [musicLayout].
 */
@Composable
fun NowPlaying(
    manager: PlayerManager,
    state: PlayerState,
    music: MusicMode,
    layout: MusicLayout,
    statusTop: Dp,
    dragModifier: Modifier,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    val current = state.current ?: return
    val playFocus = remember { FocusRequester() }
    // The remote starts on Play.
    LaunchedEffect(isTv) { if (isTv) { delay(350); runCatching { playFocus.requestFocus() } } }

    Box(modifier.fillMaxSize()) {
        // Top bar: close Now playing, Song / Video, leave music mode.
        Row(
            Modifier.padding(top = statusTop).width(layout.leftW).height(56.dp).then(dragModifier).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A remote closes it with Back.
            if (!isTv) IconButton(onClick = onCollapse) { Icon(Icons.Rounded.KeyboardArrowDown, "Close Now playing", Modifier.size(28.dp)) }
            else Spacer(Modifier.width(48.dp))
            // In the car only the audio loads, so there is no video to switch to.
            val car by manager.car.collectAsState()
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (!car) Row(Modifier.clip(CircleShape).background(StreamTubeTheme.extra.chip).padding(3.dp)) {
                    Segment("Song", !music.video) { manager.setMusicVideo(false) }
                    Segment("Video", music.video) { manager.setMusicVideo(true) }
                }
            }
            IconButton(onClick = { manager.setMusicMode(false) }) { Icon(Icons.Rounded.Close, "Leave music mode") }
        }

        val controls = @Composable {
            NowPlayingControls(manager, state, current, playFocus, compact = layout.wide)
        }
        if (layout.wide) {
            Column(Modifier.padding(top = layout.artY + layout.artH + 8.dp).width(layout.leftW).padding(horizontal = 32.dp)) { controls() }
            Column(Modifier.padding(start = layout.leftW).fillMaxHeight().padding(top = statusTop + 12.dp, end = 16.dp)) {
                UpNext(manager, state, Modifier.weight(1f))
            }
        } else {
            Column(Modifier.padding(top = layout.artY + layout.artH + 12.dp).fillMaxSize()) {
                Column(Modifier.padding(horizontal = 24.dp)) { controls() }
                Spacer(Modifier.height(8.dp))
                UpNext(manager, state, Modifier.weight(1f).padding(horizontal = 8.dp))
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 6.dp),
    )
}

@Composable
private fun NowPlayingControls(manager: PlayerManager, state: PlayerState, current: VideoItem, playFocus: FocusRequester, compact: Boolean) {
    val settings = LocalSettings.current
    val progress by manager.progress.collectAsState()
    var scrub by remember { mutableStateOf<Long?>(null) }
    val live = current.isLive || state.details?.isLive == true
    Text(
        current.title, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    Text(
        current.channelName, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
    if (!live) {
        Seekbar(
            positionMs = progress.positionMs, bufferedMs = progress.bufferedMs, durationMs = progress.durationMs,
            segments = if (settings.sbEnabled) state.segments else emptyList(),
            chapters = emptyList(), showThumb = true, scrubMs = scrub,
            onScrub = { scrub = it }, onSeek = { scrub = null; manager.seekTo(it) },
        )
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            val small = MaterialTheme.typography.labelSmall
            Text(Format.position(scrub ?: progress.positionMs), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(Format.position(progress.durationMs), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = if (compact) 2.dp else 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
    ) {
        TransportButton(Icons.Rounded.Shuffle, "Shuffle", enabled = state.queue.size > 2) { manager.shuffleQueue() }
        TransportButton(Icons.Rounded.SkipPrevious, "Previous", size = 36.dp) { manager.previous() }
        val playIcon = when { state.ended -> Icons.Rounded.Replay; state.isPlaying -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow }
        // A ring shows the remote's focus: the usual outline would vanish on the filled circle.
        var playFocused by remember { mutableStateOf(false) }
        Box(
            Modifier.border(3.dp, if (playFocused) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).padding(5.dp)
                .size(if (compact) 56.dp else 64.dp).focusRequester(playFocus).onFocusChanged { playFocused = it.isFocused }.clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground).clickable(indication = null, interactionSource = null) { manager.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            if (state.loading || state.buffering) CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.background, strokeWidth = 3.dp)
            else Icon(playIcon, if (state.isPlaying) "Pause" else "Play", tint = MaterialTheme.colorScheme.background, modifier = Modifier.size(36.dp))
        }
        TransportButton(Icons.Rounded.SkipNext, "Next", size = 36.dp, enabled = state.hasNext) { manager.next() }
        TransportButton(
            if (state.loop) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, if (state.loop) "Repeat one: on" else "Repeat one: off",
            tint = if (state.loop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        ) { manager.setLoop(!state.loop) }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector, desc: String, size: Dp = 26.dp, enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit,
) {
    Box(Modifier.size(52.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint.copy(alpha = if (enabled) tint.alpha else 0.38f), modifier = Modifier.size(size))
    }
}

/** What plays next: the queue (a mix or playlist), else YouTube's suggestions, as autoplay takes them. */
@Composable
private fun UpNext(manager: PlayerManager, state: PlayerState, modifier: Modifier) {
    val fromQueue = state.queue.size > 1
    val items = if (fromQueue) state.queue
    else state.details?.related.orEmpty().filterIsInstance<VideoItem>().filter { !it.isShort && !it.isLive }
    val list = rememberLazyListState()
    LaunchedEffect(fromQueue, state.queueIndex) { if (fromQueue) list.animateScrollToItem((state.queueIndex - 1).coerceAtLeast(0)) }
    Column(modifier) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text("UP NEXT", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            val from = state.queueTitle?.takeIf { fromQueue }
            if (from != null) Text(
                "Playing from $from", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(StreamTubeTheme.extra.divider))
        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (state.details == null) CircularProgressIndicator(Modifier.size(28.dp))
                else Text("Nothing up next", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
            itemsIndexed(items, key = { i, v -> "$i:${v.id}" }) { i, v ->
                val current = fromQueue && i == state.queueIndex
                SongRow(v, current) { if (fromQueue) manager.playQueueIndex(i) else manager.play(v) }
            }
        }
    }
}

@Composable
private fun SongRow(v: VideoItem, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (current) StreamTubeTheme.extra.chip else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            CoverArt(v.id, Modifier.fillMaxSize())
            if (current) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.GraphicEq, "Playing", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (v.durationSec > 0) Text(Format.duration(v.durationSec), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
