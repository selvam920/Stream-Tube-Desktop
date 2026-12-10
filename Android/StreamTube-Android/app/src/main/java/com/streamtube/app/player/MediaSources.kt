package com.streamtube.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.net.Http
import java.io.ByteArrayInputStream

/** Turns a [VideoDetails] into the best ExoPlayer [MediaSource] for it. */
object MediaSources {
    val dataSourceFactory: DataSource.Factory by lazy {
        OkHttpDataSource.Factory(Http.mediaClient).setUserAgent(Http.BROWSER_UA)
    }

    /** With [cover], the item is a song (audio only, music mode): that art and the music media type. */
    fun metadata(d: VideoDetails, cover: Uri? = null): MediaMetadata = MediaMetadata.Builder()
        .setTitle(d.title)
        .setArtist(d.channelName)
        .setDisplayTitle(d.title)
        .setSubtitle(d.channelName) // the line under the title in the car and the notification
        .setArtworkUri(cover ?: Uri.parse(d.thumbnail))
        .setMediaType(if (cover != null) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
        .build()

    fun build(d: VideoDetails, audioOnly: Boolean, cover: Uri? = null): MediaSource {
        val base = MediaItem.Builder().setMediaId(d.id).setMediaMetadata(metadata(d, cover))

        if (d.isLive) {
            val hls = d.hlsUrl ?: d.dashUrl ?: throw IllegalStateException("This live stream has no playable source")
            val item = base.setUri(hls)
                .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
                .build()
            return if (d.hlsUrl != null) HlsMediaSource.Factory(dataSourceFactory).createMediaSource(item)
            else DashMediaSource.Factory(dataSourceFactory).createMediaSource(item)
        }

        val video = if (audioOnly) emptyList() else d.videoStreams.filter { it.hasIndex }
        val audio = d.audioStreams.filter { it.hasIndex }
        if (audio.isNotEmpty() && (audioOnly || video.isNotEmpty())) {
            val mpd = DashManifest.build(d.durationSec, video, audio, d.captions)
            val uri = Uri.parse("https://www.youtube.com/watch?v=${d.id}")
            val manifest = DashManifestParser().parse(uri, ByteArrayInputStream(mpd.toByteArray()))
            val item = base.setUri(uri).setMimeType(MimeTypes.APPLICATION_MPD).build()
            return DashMediaSource.Factory(dataSourceFactory).createMediaSource(manifest, item)
        }

        // Older or unusual videos: a muxed progressive stream, then YouTube's own manifests.
        d.muxedStreams.maxByOrNull { it.height }?.let { s ->
            return ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(s.url).build())
        }
        d.hlsUrl?.let { return HlsMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(it).build()) }
        d.dashUrl?.let { return DashMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(it).build()) }
        throw IllegalStateException("No playable streams were found for this video")
    }

    /**
     * A small picture-only source for the TV preview: one H.264 stream of at most 480p (the
     * decoder every box has), else the smallest muxed stream. Null for live streams and when
     * nothing fits; the preview then keeps showing the thumbnail.
     */
    fun preview(d: VideoDetails): MediaSource? {
        if (d.isLive) return null
        val small = d.videoStreams.filter { it.hasIndex && it.height in 144..480 }
        val pick = small.filter { it.codecFamily == "h264" }.maxByOrNull { it.height } ?: small.minByOrNull { it.height }
        val base = MediaItem.Builder().setMediaId("preview-" + d.id)
        if (pick != null) {
            val mpd = DashManifest.build(d.durationSec, listOf(pick), emptyList(), emptyList())
            val uri = Uri.parse("https://www.youtube.com/watch?v=${d.id}")
            val manifest = DashManifestParser().parse(uri, ByteArrayInputStream(mpd.toByteArray()))
            return DashMediaSource.Factory(dataSourceFactory).createMediaSource(manifest, base.setUri(uri).setMimeType(MimeTypes.APPLICATION_MPD).build())
        }
        return d.muxedStreams.filter { it.height > 0 }.minByOrNull { it.height }?.let { s ->
            ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(s.url).build())
        }
    }

    const val UNSET = C.TIME_UNSET
}
