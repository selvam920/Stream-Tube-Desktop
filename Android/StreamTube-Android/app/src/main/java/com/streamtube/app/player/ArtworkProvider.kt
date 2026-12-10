package com.streamtube.app.player

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import android.util.Log
import com.streamtube.app.data.net.Http
import okhttp3.Request

/**
 * Serves cover art to Android Auto, whose screen only reads content:// images. A song's cover
 * is YouTube's largest thumbnail (maxresdefault, then mqdefault when a video has none), as Now
 * playing shows it; other images must be YouTube's own. Each image is kept in the cache.
 */
class ArtworkProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val urls = uri.getQueryParameter(VIDEO)?.let { id ->
            if (!VIDEO_ID.matches(id)) throw FileNotFoundException("Not a video id")
            listOf("https://i.ytimg.com/vi/$id/maxresdefault.jpg", "https://i.ytimg.com/vi/$id/mqdefault.jpg")
        } ?: uri.getQueryParameter(IMAGE)?.let { url ->
            val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
            if (!url.startsWith("https://") || ALLOWED_HOSTS.none { host == it || host.endsWith(".$it") }) throw FileNotFoundException("Not a YouTube image")
            listOf(url)
        } ?: throw FileNotFoundException("No image")

        val dir = File(context!!.cacheDir, "artwork").apply { mkdirs() }
        val file = File(dir, Integer.toHexString(urls.first().hashCode()) + ".img")
        if (!file.exists() || file.length() == 0L) {
            trim(dir)
            val tmp = File(dir, file.name + ".part")
            val ok = urls.any { url ->
                runCatching { download(url, tmp) }.onFailure { Log.w(TAG, "Cover art failed: $url", it) }.getOrDefault(false)
            }
            if (!ok || !tmp.renameTo(file)) {
                tmp.delete()
                throw FileNotFoundException("Couldn't load the image")
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Through the app's own client, so the proxy and IPv4-only settings apply here too. */
    private fun download(url: String, to: File): Boolean {
        val request = Request.Builder().url(url).header("User-Agent", Http.BROWSER_UA).build()
        Http.client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return false
            r.body.byteStream().use { input -> to.outputStream().use { input.copyTo(it) } }
        }
        return to.length() > 0
    }

    /** Keeps the newest images only, so the car's lists don't grow the cache without end. */
    private fun trim(dir: File) {
        val files = dir.listFiles()?.filter { it.name.endsWith(".img") } ?: return
        if (files.size < MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES / 2).forEach { it.delete() }
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val TAG = "ArtworkProvider"
        private const val VIDEO = "v"
        private const val IMAGE = "u"
        private const val MAX_FILES = 400
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{6,20}")
        private val ALLOWED_HOSTS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com")

        private fun base(context: Context) = Uri.Builder().scheme("content").authority(context.packageName + ".artwork").appendPath("image")

        /** A video's cover art, as Now playing shows it. */
        fun coverFor(context: Context, videoId: String): Uri = base(context).appendQueryParameter(VIDEO, videoId).build()

        /** Any YouTube image (a playlist's thumbnail), or null when it isn't one. */
        fun imageFor(context: Context, imageUrl: String?): Uri? =
            imageUrl?.takeIf { it.startsWith("https://") }?.let { base(context).appendQueryParameter(IMAGE, it).build() }
    }
}
