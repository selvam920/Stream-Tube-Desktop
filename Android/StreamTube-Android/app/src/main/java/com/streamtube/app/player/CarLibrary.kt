package com.streamtube.app.player

import android.content.Context
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.streamtube.app.AppContainer
import com.streamtube.app.R
import com.streamtube.app.data.SearchFilter
import com.streamtube.app.data.model.VideoItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * What Android Auto (and a car's own media centre) can browse and play. The car is music mode
 * only, so the tree is short and every item is a song: Now playing (the queue), Recently
 * watched, Playlists (the user's own and saved YouTube ones), and the latest from Subscriptions,
 * plus search and voice requests ("play … on Stream Tube"). Picking a song plays it with the
 * rest of its list queued after it, audio only.
 */
internal class CarLibrary(private val context: Context, private val c: AppContainer) : MediaLibrarySession.Callback {
    /** The songs each list showed last, to queue the rest of the list after the one picked. */
    private val lists = ConcurrentHashMap<String, List<VideoItem>>()
    private val titles = ConcurrentHashMap<String, String>()
    /** Car controllers connected now (Android Auto can connect more than one). */
    private val cars = ConcurrentHashMap.newKeySet<MediaSession.ControllerInfo>()

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (isCar(controller)) {
            cars += controller
            c.player.setCarConnected(true)
        }
        return super.onConnect(session, controller)
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        if (cars.remove(controller) && cars.isEmpty()) c.player.setCarConnected(false)
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        // Plain lists, both for folders and songs: easiest to read at a glance.
        val extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        val root = LibraryParams.Builder().setExtras(extras).build()
        return Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, context.getString(R.string.app_name)), root))
    }

    override fun onGetItem(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val (parent, id) = split(mediaId)
        val v = lists[parent]?.firstOrNull { it.id == id }
        return Futures.immediateFuture(
            if (v != null) LibraryResult.ofItem(song(parent, v), null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        )
    }

    override fun onGetChildren(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
        page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
        val items: List<MediaItem> = when {
            parentId == ROOT -> listOf(
                folder(QUEUE, R.string.car_now_playing), folder(HISTORY, R.string.car_recent),
                folder(PLAYLISTS, R.string.car_playlists), folder(SUBSCRIPTIONS, R.string.car_subscriptions),
            )
            parentId == QUEUE -> {
                val s = c.player.state.value
                songs(QUEUE, s.queueTitle ?: context.getString(R.string.car_now_playing), s.queue, keepAll = true)
            }
            parentId == HISTORY -> songs(HISTORY, context.getString(R.string.car_recent), c.db.history().recent(LIMIT).map { it.toVideo() })
            parentId == SUBSCRIPTIONS -> songs(SUBSCRIPTIONS, context.getString(R.string.car_subscriptions), c.db.feed().latest(LIMIT).map { it.toVideo(null) })
            parentId == PLAYLISTS -> {
                val own = c.db.playlists().summaries().first().filter { it.count > 0 }
                    .map { folder(PLAYLIST + it.id, it.name, ArtworkProvider.imageFor(context, it.thumbnail)) }
                val saved = c.db.playlists().saved().first()
                    .map { folder(SAVED + it.url, it.name, ArtworkProvider.imageFor(context, it.thumbnail)) }
                own + saved
            }
            parentId.startsWith(PLAYLIST) -> {
                val id = parentId.removePrefix(PLAYLIST).toLongOrNull() ?: -1
                val name = c.db.playlists().allPlaylists().firstOrNull { it.id == id }?.name ?: context.getString(R.string.car_playlist)
                songs(parentId, name, c.db.playlists().videosList(id).map { it.toVideo() })
            }
            parentId.startsWith(SAVED) -> {
                val p = c.youtube.playlist(parentId.removePrefix(SAVED))
                songs(parentId, p.name, p.items)
            }
            else -> emptyList()
        }
        LibraryResult.ofItemList(paged(items, page, pageSize), params)
    }

    override fun onSearch(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        c.scope.launch {
            val n = runCatching { search(query).size }.getOrDefault(0)
            session.notifySearchResultChanged(browser, query, n, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String,
        page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
        val key = SEARCH + query
        val found = lists[key] ?: search(query)
        LibraryResult.ofItemList(paged(found.map { song(key, it) }, page, pageSize), params)
    }

    /**
     * Items a controller asks to play. Most carry one of this library's ids; a voice request
     * ("play … on Stream Tube") carries only its words, so it becomes the first search result.
     */
    override fun onAddMediaItems(
        mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        val query = mediaItems.singleOrNull()?.takeIf { it.mediaId.isBlank() }?.requestMetadata?.searchQuery
        if (query.isNullOrBlank()) return Futures.immediateFuture(mediaItems)
        return async {
            search(query).firstOrNull()?.let { mutableListOf(song(SEARCH + query, it)) } ?: mutableListOf()
        }
    }

    /** Plays what a controller set, as music: the picked song with the rest of its list after it. */
    fun play(items: List<MediaItem>, startIndex: Int) {
        val item = items.getOrNull(startIndex) ?: items.firstOrNull() ?: return
        val (parent, id) = split(item.mediaId)
        if (id.isBlank()) return
        val index = if (parent == QUEUE) c.player.state.value.queue.indexOfFirst { it.id == id } else -1
        if (index >= 0) {
            // Already queued: jump to it, keeping the queue as it is.
            c.player.playQueueIndex(index)
        } else {
            val list = lists[parent].orEmpty()
            val video = list.firstOrNull { it.id == id }
                ?: VideoItem(id = id, title = item.mediaMetadata.title?.toString().orEmpty(), channelName = item.mediaMetadata.artist?.toString().orEmpty())
            if (list.size > 1) c.player.play(video, list, titles[parent]) else c.player.play(video)
        }
        // After play(): its load starts from the audio-only setting, and this makes it audio only
        // before the stream is built, also for a controller that isn't a car (the Assistant).
        c.player.startCarMusic()
    }

    private suspend fun search(query: String): List<VideoItem> {
        // YouTube Music's songs first; plain video search when that finds nothing.
        val songs = runCatching { c.youtube.search(query, SearchFilter.Music).items.filterIsInstance<VideoItem>() }.getOrDefault(emptyList())
        val found = songs.ifEmpty { c.youtube.search(query, SearchFilter.Videos).items.filterIsInstance<VideoItem>() }
            .filter(::playable)
        lists[SEARCH + query] = found
        titles[SEARCH + query] = query
        return found
    }

    /** Shorts and upcoming premieres aren't songs; the queue is shown as it is. */
    private fun songs(parent: String, title: String, videos: List<VideoItem>, keepAll: Boolean = false): List<MediaItem> {
        val shown = if (keepAll) videos else videos.filter(::playable)
        lists[parent] = shown
        titles[parent] = title
        return shown.map { song(parent, it) }
    }

    private fun playable(v: VideoItem) = !v.isShort && !v.isUpcoming

    private fun folder(id: String, @StringRes title: Int) = folder(id, context.getString(title))

    private fun folder(id: String, title: String, art: android.net.Uri? = null) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(if (id.startsWith(PLAYLIST) || id.startsWith(SAVED)) MediaMetadata.MEDIA_TYPE_PLAYLIST else MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            .apply { art?.let(::setArtworkUri) }
            .build()
    ).build()

    /** A song: title, channel and the cover art, served through the app so the car can show it. */
    private fun song(parent: String, v: VideoItem) = MediaItem.Builder().setMediaId(parent + SEP + v.id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(v.title).setArtist(v.channelName).setIsBrowsable(false).setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setArtworkUri(ArtworkProvider.coverFor(context, v.id))
            .apply { if (v.durationSec > 0) setDurationMs(v.durationSec * 1000) }
            .build()
    ).build()

    private fun <T> async(block: suspend () -> T): ListenableFuture<T> {
        val f = SettableFuture.create<T>()
        c.scope.launch {
            try { f.set(block()) } catch (e: Throwable) { f.setException(e) }
        }
        return f
    }

    private fun paged(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> =
        ImmutableList.copyOf(if (pageSize <= 0 || pageSize == Int.MAX_VALUE) items else items.drop(page * pageSize).take(pageSize))

    private fun split(mediaId: String): Pair<String, String> {
        val i = mediaId.lastIndexOf(SEP)
        return if (i < 0) "" to mediaId else mediaId.substring(0, i) to mediaId.substring(i + 1)
    }

    private fun isCar(controller: MediaSession.ControllerInfo) = controller.packageName in CAR_PACKAGES

    companion object {
        const val ROOT = "root"
        const val QUEUE = "queue"
        const val HISTORY = "history"
        const val PLAYLISTS = "playlists"
        const val SUBSCRIPTIONS = "subscriptions"
        const val PLAYLIST = "playlist:"
        const val SAVED = "saved:"
        const val SEARCH = "search:"
        const val SEP = "|"
        private const val LIMIT = 100
        /** Android Auto, and the media centre of cars running Android Automotive. */
        private val CAR_PACKAGES = setOf("com.google.android.projection.gearhead", "com.android.car.media", "com.google.android.carassistant")
    }
}
