package com.vyshnav.gallery.data

import android.net.Uri
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse

/**
 * Model for grid thumbnails. Uses the system's cached MediaStore thumbnails, which is
 * much faster than decoding full-size camera photos and makes scrolling smooth.
 */
data class Thumb(val uri: Uri, val isVideo: Boolean, val version: Long)

class ThumbFetcher(
    private val data: Thumb,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val w = options.size.width.pxOrElse { DEFAULT_SIZE }
        val h = options.size.height.pxOrElse { DEFAULT_SIZE }
        val side = maxOf(w, h).coerceIn(128, 768)
        val bitmap = options.context.contentResolver.loadThumbnail(data.uri, Size(side, side), null)
        return ImageFetchResult(bitmap.asImage(), true, DataSource.DISK)
    }

    class Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbFetcher(data, options)
    }

    private companion object {
        const val DEFAULT_SIZE = 384
    }
}

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:${data.uri}:${data.version}"
}
