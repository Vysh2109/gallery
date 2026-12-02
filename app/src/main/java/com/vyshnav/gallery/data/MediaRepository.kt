package com.vyshnav.gallery.data

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import android.provider.MediaStore.MediaColumns
import android.util.Log
import androidx.core.content.ContextCompat

class MediaRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    fun permissionState(): PermissionState {
        fun granted(p: String) =
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

        return if (Build.VERSION.SDK_INT >= 33) {
            when {
                granted(Manifest.permission.READ_MEDIA_IMAGES) ||
                    granted(Manifest.permission.READ_MEDIA_VIDEO) -> PermissionState.FULL
                Build.VERSION.SDK_INT >= 34 &&
                    granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> PermissionState.PARTIAL
                else -> PermissionState.DENIED
            }
        } else {
            if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) PermissionState.FULL
            else PermissionState.DENIED
        }
    }

    /** Reads every photo and video. [trashed] = true returns only the "Recently deleted" items. */
    fun query(trashed: Boolean): List<MediaItem> {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val imagesBase = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val videosBase = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val projection = arrayOf(
            BaseColumns._ID,
            MediaColumns.DISPLAY_NAME,
            MediaColumns.MIME_TYPE,
            FileColumns.MEDIA_TYPE,
            MediaColumns.DATE_TAKEN,
            MediaColumns.DATE_MODIFIED,
            MediaColumns.DATE_ADDED,
            MediaColumns.SIZE,
            MediaColumns.WIDTH,
            MediaColumns.HEIGHT,
            MediaColumns.DURATION,
            MediaColumns.BUCKET_ID,
            MediaColumns.BUCKET_DISPLAY_NAME,
            MediaColumns.RELATIVE_PATH,
            MediaColumns.IS_FAVORITE,
            MediaColumns.DATE_EXPIRES,
        )
        val selection = "${FileColumns.MEDIA_TYPE}=${FileColumns.MEDIA_TYPE_IMAGE} OR " +
            "${FileColumns.MEDIA_TYPE}=${FileColumns.MEDIA_TYPE_VIDEO}"
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaColumns.DATE_MODIFIED} DESC")
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }

        val out = ArrayList<MediaItem>()
        try {
            resolver.query(collection, projection, args, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                val iName = c.getColumnIndexOrThrow(MediaColumns.DISPLAY_NAME)
                val iMime = c.getColumnIndexOrThrow(MediaColumns.MIME_TYPE)
                val iType = c.getColumnIndexOrThrow(FileColumns.MEDIA_TYPE)
                val iTaken = c.getColumnIndexOrThrow(MediaColumns.DATE_TAKEN)
                val iMod = c.getColumnIndexOrThrow(MediaColumns.DATE_MODIFIED)
                val iAdded = c.getColumnIndexOrThrow(MediaColumns.DATE_ADDED)
                val iSize = c.getColumnIndexOrThrow(MediaColumns.SIZE)
                val iW = c.getColumnIndexOrThrow(MediaColumns.WIDTH)
                val iH = c.getColumnIndexOrThrow(MediaColumns.HEIGHT)
                val iDur = c.getColumnIndexOrThrow(MediaColumns.DURATION)
                val iBucket = c.getColumnIndexOrThrow(MediaColumns.BUCKET_ID)
                val iBucketName = c.getColumnIndexOrThrow(MediaColumns.BUCKET_DISPLAY_NAME)
                val iPath = c.getColumnIndexOrThrow(MediaColumns.RELATIVE_PATH)
                val iFav = c.getColumnIndexOrThrow(MediaColumns.IS_FAVORITE)
                val iExp = c.getColumnIndexOrThrow(MediaColumns.DATE_EXPIRES)

                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val isVideo = c.getInt(iType) == FileColumns.MEDIA_TYPE_VIDEO
                    val modified = c.getLong(iMod) * 1000L
                    val added = c.getLong(iAdded) * 1000L
                    val takenRaw = c.getLong(iTaken)
                    val taken = when {
                        takenRaw > 0 -> takenRaw
                        modified > 0 -> modified
                        else -> added
                    }
                    out += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(if (isVideo) videosBase else imagesBase, id),
                        name = c.getString(iName) ?: "",
                        mimeType = c.getString(iMime) ?: if (isVideo) "video/*" else "image/*",
                        isVideo = isVideo,
                        dateTaken = taken,
                        dateModified = if (modified > 0) modified else taken,
                        size = c.getLong(iSize),
                        width = c.getInt(iW),
                        height = c.getInt(iH),
                        duration = c.getLong(iDur),
                        bucketId = c.getLong(iBucket),
                        bucketName = c.getString(iBucketName) ?: "Internal storage",
                        relativePath = c.getString(iPath) ?: "",
                        isFavorite = c.getInt(iFav) == 1,
                        dateExpires = c.getLong(iExp) * 1000L,
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("Gallery", "MediaStore query failed", e)
        }
        return out
    }

    fun registerObserver(listener: () -> Unit): ContentObserver {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                listener()
            }
        }
        resolver.registerContentObserver(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer
        )
        resolver.registerContentObserver(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer
        )
        return observer
    }

    fun unregister(observer: ContentObserver) = resolver.unregisterContentObserver(observer)

    fun trashRequest(uris: List<Uri>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(resolver, uris, trash).intentSender

    fun deleteRequest(uris: List<Uri>): IntentSender =
        MediaStore.createDeleteRequest(resolver, uris).intentSender

    fun favoriteRequest(uris: List<Uri>, favorite: Boolean): IntentSender =
        MediaStore.createFavoriteRequest(resolver, uris, favorite).intentSender
}
