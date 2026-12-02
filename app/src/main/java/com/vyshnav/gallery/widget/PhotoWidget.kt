package com.vyshnav.gallery.widget

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.vyshnav.gallery.ExternalViewerActivity
import com.vyshnav.gallery.MainActivity
import com.vyshnav.gallery.R
import kotlin.concurrent.thread

/** Home screen widget that shows a random photo from your library and changes every half hour. */
class PhotoWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        thread {
            try {
                ids.forEach { update(context, manager, it) }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_SHUFFLE) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PhotoWidget::class.java))
            onUpdate(context, manager, ids)
        }
    }

    private fun hasPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED)
    }

    private fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_photo)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val shuffle = Intent(context, PhotoWidget::class.java).setAction(ACTION_SHUFFLE)
        views.setOnClickPendingIntent(
            R.id.widget_shuffle,
            PendingIntent.getBroadcast(context, 1, shuffle, flags),
        )

        val uri = if (hasPermission(context)) randomPhoto(context) else null
        val bitmap = uri?.let {
            runCatching { context.contentResolver.loadThumbnail(it, Size(640, 640), null) }.getOrNull()
        }
        if (uri != null && bitmap != null) {
            views.setImageViewBitmap(R.id.widget_image, bitmap)
            views.setViewVisibility(R.id.widget_empty, View.GONE)
            val open = Intent(context, ExternalViewerActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setDataAndType(uri, "image/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            views.setOnClickPendingIntent(R.id.widget_image, PendingIntent.getActivity(context, widgetId, open, flags))
        } else {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            views.setOnClickPendingIntent(R.id.widget_image, PendingIntent.getActivity(context, widgetId, open, flags))
        }
        manager.updateAppWidget(widgetId, views)
    }

    private fun randomPhoto(context: Context): android.net.Uri? {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val ids = ArrayList<Long>()
        runCatching {
            context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { c ->
                while (c.moveToNext()) ids += c.getLong(0)
            }
        }
        if (ids.isEmpty()) return null
        return ContentUris.withAppendedId(collection, ids.random())
    }

    companion object {
        const val ACTION_SHUFFLE = "com.vyshnav.gallery.widget.SHUFFLE"
    }
}
