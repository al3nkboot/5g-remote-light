package com.midroid5g.remote

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Real app names and icons read from each TV app's own APK, cached on the phone.
 * The first fetch pulls APKs over ADB and is slow; afterwards labels and icons load
 * instantly from cache. Any failure keeps the graceful fallback (known name or
 * package name, letter avatar) and is retried on a later visit.
 */
class AppMetaCache(context: Context) {
    private val dir = File(context.filesDir, "appmeta").apply { mkdirs() }
    private val indexFile = File(dir, "labels.txt")
    private val pm: PackageManager = context.packageManager

    fun iconFile(pkg: String): File = File(dir, stagingName(pkg) + ".png")

    /** Cached labels keyed by package, read from disk. */
    fun load(): Map<String, AppMeta> = runCatching {
        if (!indexFile.exists()) emptyMap()
        else indexFile.readLines().mapNotNull(::decodeAppMeta).associateBy { it.pkg }
    }.getOrDefault(emptyMap())

    private fun save(all: Map<String, AppMeta>) {
        runCatching { indexFile.writeText(all.values.joinToString("\n", transform = ::encodeAppMeta)) }
    }

    /**
     * Fill in real labels/icons for [apps], calling [onProgress] with the enriched
     * list as entries resolve (cached first, then fetched one by one). APKs larger
     * than [MAX_APK_BYTES] are skipped so one huge app cannot stall the list.
     */
    suspend fun enrich(
        apps: List<TvApp>,
        tools: ToolsController,
        onProgress: (List<TvApp>) -> Unit,
    ) {
        val cache = load().toMutableMap()
        var current = apps.map { app ->
            val meta = cache[app.pkg]
            if (metaIsFresh(meta, app)) app.copy(label = meta!!.label) else app
        }
        onProgress(current)
        var dirty = false
        for (app in apps) {
            if (metaIsFresh(cache[app.pkg], app) && iconFile(app.pkg).exists()) continue
            if (app.sizeBytes <= 0 || app.sizeBytes > MAX_APK_BYTES) continue
            val meta = runCatching { fetch(app, tools) }.getOrNull() ?: continue
            cache[app.pkg] = meta
            dirty = true
            current = current.map { if (it.pkg == app.pkg) it.copy(label = meta.label) else it }
            onProgress(current)
        }
        if (dirty) save(cache)
    }

    private suspend fun fetch(app: TvApp, tools: ToolsController): AppMeta? {
        val bytes = tools.downloadApk(app)
        return withContext(Dispatchers.IO) {
            val tmp = File(dir, "fetch.apk")
            try {
                tmp.writeBytes(bytes)
                val info = pm.getPackageArchiveInfo(tmp.absolutePath, 0) ?: return@withContext null
                if (info.packageName != app.pkg) return@withContext null
                val appInfo = info.applicationInfo ?: return@withContext null
                appInfo.sourceDir = tmp.absolutePath
                appInfo.publicSourceDir = tmp.absolutePath
                val label = pm.getApplicationLabel(appInfo).toString().trim()
                if (label.isBlank() || label == app.pkg) return@withContext null
                runCatching {
                    val bitmap = drawableToBitmap(pm.getApplicationIcon(appInfo))
                    iconFile(app.pkg).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                AppMeta(app.pkg, label, app.sizeBytes)
            } finally {
                tmp.delete()
            }
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val size = 144
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        const val MAX_APK_BYTES = 64L * 1024 * 1024
    }
}
