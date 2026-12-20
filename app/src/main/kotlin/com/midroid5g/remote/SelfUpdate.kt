package com.midroid5g.remote

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from the project's GitHub releases, following the Mi5G Manager pattern:
 * check the latest release, download its APK, verify the signing certificate matches
 * the installed app's certificate, then hand the file to the system installer.
 * Nothing is ever installed silently.
 */
data class ReleaseInfo(val version: String, val apkUrl: String, val apkSize: Long)

const val RELEASES_API = "https://api.github.com/repos/al3nkboot/5g-remote-light/releases/latest"
const val UPDATE_ASSET = "Mi5G-Remote.apk"

/** Parse a GitHub latest-release JSON body; null when the shape is unexpected. */
fun parseRelease(jsonText: String): ReleaseInfo? = runCatching {
    val root = Json.parseToJsonElement(jsonText).jsonObject
    val tag = root["tag_name"]?.jsonPrimitive?.content ?: return null
    val assets = root["assets"]?.jsonArray ?: return null
    val asset = assets.map { it.jsonObject }
        .firstOrNull { it["name"]?.jsonPrimitive?.content == UPDATE_ASSET } ?: return null
    val url = asset["browser_download_url"]?.jsonPrimitive?.content ?: return null
    val size = asset["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0
    ReleaseInfo(tag.removePrefix("v"), url, size)
}.getOrNull()

/** Numeric dotted-version compare: negative, zero, or positive. Non-numeric parts count as 0. */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String) = v.trim().removePrefix("v").split('.')
        .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
        if (d != 0) return d
    }
    return 0
}

fun sha1Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

class SelfUpdater(private val context: Context) {

    suspend fun checkLatest(): ReleaseInfo = withContext(Dispatchers.IO) {
        val conn = URL(RELEASES_API).openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Mi5G-Remote")
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        try {
            if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            parseRelease(text) ?: throw IllegalStateException("unexpected release data")
        } finally {
            conn.disconnect()
        }
    }

    /** Download the release APK into cache, reporting 0..1 progress when size is known. */
    suspend fun download(release: ReleaseInfo, onProgress: (Float?) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val out = File(dir, UPDATE_ASSET)
            val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Mi5G-Remote")
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            try {
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            done += n
                            onProgress(if (release.apkSize > 0) done.toFloat() / release.apkSize else null)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            out
        }

    /**
     * Verify the downloaded file is this app signed with the same certificate as the
     * installed copy. Throws with a short reason when anything mismatches.
     */
    fun verify(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IllegalStateException("not an APK")
        if (archive.packageName != context.packageName) {
            throw IllegalStateException("package mismatch: ${archive.packageName}")
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val mine = certSha1(installed) ?: throw IllegalStateException("installed certificate unreadable")
        val theirs = certSha1(archive) ?: throw IllegalStateException("downloaded certificate unreadable")
        if (mine != theirs) throw IllegalStateException("certificate mismatch")
    }

    private fun certSha1(info: android.content.pm.PackageInfo): String? {
        val certs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION") info.signatures
        }
        return certs?.firstOrNull()?.let { sha1Hex(it.toByteArray()) }
    }

    /** Hand the verified APK to the system installer; the user confirms there. */
    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
