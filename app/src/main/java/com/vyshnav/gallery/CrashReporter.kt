package com.vyshnav.gallery

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Saves the details of a crash so they can be shown and shared on the next launch,
 * and also writes a copy to Downloads/gallery-crash.txt.
 */
object CrashReporter {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val version = runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull()
                val text = "Gallery $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
                    "Thread: ${thread.name}\n\n$sw"
                File(app.filesDir, FILE).writeText(text)
                saveToDownloads(app, text)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun saveToDownloads(context: Context, text: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "gallery-crash-${System.currentTimeMillis()}.txt")
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
    }

    fun pending(context: Context): String? {
        val f = File(context.filesDir, FILE)
        return if (f.exists()) f.readText() else null
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}

/** Plain (no Compose) screen that shows the last crash with Copy and Share buttons. */
class CrashReportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = CrashReporter.pending(this) ?: run { finish(); return }
        val text = TextView(this).apply {
            setText(report)
            setTextIsSelectable(true)
            textSize = 12f
            setPadding(40, 32, 40, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("Gallery crashed last time")
            .setView(ScrollView(this).apply { addView(text) })
            .setPositiveButton("Share") { _, _ ->
                startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report),
                        "Share crash report",
                    )
                )
                CrashReporter.clear(this)
                finish()
            }
            .setNeutralButton("Copy") { _, _ ->
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("Gallery crash", report))
                CrashReporter.clear(this)
                finish()
            }
            .setNegativeButton("Close") { _, _ ->
                CrashReporter.clear(this)
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
