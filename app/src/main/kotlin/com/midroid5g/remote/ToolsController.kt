package com.midroid5g.remote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.cleanyour.core.model.BlobRef
import tv.cleanyour.core.model.RemoteDir
import tv.cleanyour.core.model.RemotePath
import tv.cleanyour.core.model.Sha256
import tv.cleanyour.core.session.ExecSpec
import tv.cleanyour.core.session.InstallOutcome
import tv.cleanyour.core.session.TvSession
import java.io.File
import java.security.MessageDigest

/**
 * atvTools-style operations over the existing ADB session. Every destructive action is
 * confirmed in the UI first; critical system packages are refused here as well.
 */
class ToolsController(private val context: Context, private val remote: RemoteController) {

    private fun session(): TvSession =
        remote.sessionOrNull() ?: throw IllegalStateException("not-connected")

    private suspend fun exec(text: String, timeoutMs: Long = 30_000): String {
        val r = session().exec(shell(text), ExecSpec(timeoutMs = timeoutMs, idleTimeoutMs = timeoutMs))
        val out = (r.stdout + if (r.stderr.isNotBlank()) "\n" + r.stderr else "").trim()
        if (r.exit != 0 && out.isNotBlank() && out.contains("Failure", ignoreCase = true)) {
            throw IllegalStateException(out.take(300))
        }
        return out
    }

    // ---- files staged through /data/local/tmp/cleanyourtv (RemotePath vocabulary) ----

    private suspend fun stageDir() = exec("mkdir -p /data/local/tmp/cleanyourtv")

    private fun blobOf(file: File): BlobRef {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return BlobRef(Sha256(hex), file.length(), file.absolutePath)
    }

    /** Copy a picked document into cache so the session can stream it; returns file and name. */
    suspend fun copyPicked(uri: Uri): Pair<File, String> = withContext(Dispatchers.IO) {
        var name = "file.bin"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i)?.let { name = it }
        }
        val dir = File(context.cacheDir, "tools").apply { mkdirs() }
        val out = File(dir, stagingName(name))
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("cannot read picked file")
        out to name
    }

    suspend fun installApk(file: File, onProgress: (Long, Long) -> Unit): String {
        val blob = withContext(Dispatchers.IO) { blobOf(file) }
        return when (val r = session().installStream(blob, blob.size) { onProgress(it, blob.size) }) {
            InstallOutcome.Installed -> "installed"
            is InstallOutcome.Failed -> throw IllegalStateException("${r.code} ${r.detail}".trim())
        }
    }

    suspend fun uploadToDownloads(file: File, displayName: String, onProgress: (Long, Long) -> Unit) {
        stageDir()
        val blob = withContext(Dispatchers.IO) { blobOf(file) }
        val staged = stagingName(displayName)
        session().push(blob, RemotePath(RemoteDir.TMP, listOf(staged))) { onProgress(it, blob.size) }
        exec(
            "mkdir -p /sdcard/Download && mv /data/local/tmp/cleanyourtv/${shellQuote(staged)} " +
                "/sdcard/Download/${shellQuote(displayName)}",
        )
    }

    suspend fun listFiles(dir: String): List<TvFile> {
        val q = shellQuote(dir)
        val out = exec(
            "for f in $q/* $q/.[!.]*; do [ -e \"\$f\" ] || continue; " +
                "if [ -d \"\$f\" ]; then echo \"D|0|\$f\"; else echo \"F|\$(stat -c %s \"\$f\" 2>/dev/null)|\$f\"; fi; done",
            timeoutMs = 60_000,
        )
        return parseFileList(out)
    }

    suspend fun deleteRemote(path: String) {
        require(path.startsWith("/sdcard/") && path.length > 9) { "refused" }
        exec("rm -rf ${shellQuote(path)}", timeoutMs = 60_000)
    }

    /** Pull any TV file (staged through tmp) into memory, capped. */
    suspend fun downloadRemote(path: String, maxBytes: Long = 200L * 1024 * 1024): ByteArray {
        stageDir()
        val staged = stagingName(path)
        exec("cp ${shellQuote(path)} /data/local/tmp/cleanyourtv/${shellQuote(staged)}", timeoutMs = 120_000)
        return session().pull(RemotePath(RemoteDir.TMP, listOf(staged)), maxBytes)
    }

    // ---- tools ----

    suspend fun clearCaches() {
        exec("pm trim-caches 1000000000000", timeoutMs = 60_000)
    }

    suspend fun screenshot(): ByteArray {
        stageDir()
        exec("screencap -p /data/local/tmp/cleanyourtv/mi5g-shot.png", timeoutMs = 30_000)
        return session().pull(RemotePath(RemoteDir.TMP, listOf("mi5g-shot.png")), 32L * 1024 * 1024)
    }

    private var recordPid: String? = null
    val recording = MutableStateFlow(false)

    suspend fun startRecording() {
        stageDir()
        val out = exec(
            "rm -f /data/local/tmp/cleanyourtv/mi5g-record.mp4; " +
                "screenrecord --time-limit 180 /data/local/tmp/cleanyourtv/mi5g-record.mp4 >/dev/null 2>&1 & echo \$!",
        )
        recordPid = out.lineSequence().lastOrNull { it.trim().all(Char::isDigit) }?.trim()
        recording.value = true
    }

    suspend fun stopRecording(): ByteArray {
        val pid = recordPid
        if (pid != null) exec("kill -INT $pid; sleep 2; kill $pid 2>/dev/null; echo done", timeoutMs = 30_000)
        recording.value = false
        recordPid = null
        return session().pull(RemotePath(RemoteDir.TMP, listOf("mi5g-record.mp4")), 512L * 1024 * 1024)
    }

    /** Rotate the TV display; some TVs ignore this or reset it after reboot. */
    suspend fun setRotation(rotation: TvRotation) {
        exec(rotationCommand(rotation))
    }

    suspend fun reboot() = session().reboot()

    suspend fun powerOff() {
        runCatching { exec("reboot -p", timeoutMs = 10_000) }
    }

    // ---- apps ----

    suspend fun listApps(): List<TvApp> {
        val paths = parsePackagePaths(exec("pm list packages -f", timeoutMs = 60_000))
        val system = parsePackageNames(exec("pm list packages -s", timeoutMs = 60_000))
        val disabled = parsePackageNames(exec("pm list packages -d", timeoutMs = 60_000))
        val sizes = parseSizes(
            exec(
                "pm list packages -f | while IFS= read -r l; do p=\${l#package:}; apk=\${p%=*}; pkg=\${p##*=}; " +
                    "echo \"\$pkg|\$(stat -c %s \"\$apk\" 2>/dev/null)\"; done",
                timeoutMs = 120_000,
            ),
        )
        val labels = mapOf(
            "com.google.android.youtube.tv" to "YouTube", "com.netflix.ninja" to "Netflix",
            "net.mbc.shahidTV" to "Shahid", "com.teamsmart.videomanager.tv" to "SmartTube",
            "com.amazon.amazonvideo.livingroom" to "Prime Video", "com.disney.disneyplus" to "Disney Plus",
            "com.android.vending" to "Google Play", "com.android.settings" to "Settings",
            "com.google.android.tvlauncher" to "TV Launcher",
        )
        return paths.map { (pkg, path) ->
            TvApp(pkg, labels[pkg] ?: pkg, path, sizes[pkg] ?: 0, pkg in system, pkg !in disabled)
        }.sortedBy { it.label.lowercase() }
    }

    suspend fun launchApp(pkg: String) {
        exec("monkey -p ${shellQuote(pkg)} -c android.intent.category.LAUNCHER 1", timeoutMs = 30_000)
    }

    suspend fun uninstallApp(app: TvApp) {
        require(!app.system && !isCriticalPackage(app.pkg)) { "protected" }
        val out = exec("pm uninstall ${shellQuote(app.pkg)}", timeoutMs = 60_000)
        if (!out.contains("Success")) throw IllegalStateException(out.take(300).ifBlank { "uninstall failed" })
    }

    suspend fun forceStop(pkg: String) = exec("am force-stop ${shellQuote(pkg)}")

    suspend fun clearData(pkg: String) {
        val out = exec("pm clear ${shellQuote(pkg)}", timeoutMs = 60_000)
        if (!out.contains("Success")) throw IllegalStateException(out.take(300).ifBlank { "clear failed" })
    }

    suspend fun setEnabled(app: TvApp, enabled: Boolean) {
        require(!isCriticalPackage(app.pkg)) { "protected" }
        val out = if (enabled) exec("pm enable ${shellQuote(app.pkg)}")
        else exec("pm disable-user --user 0 ${shellQuote(app.pkg)}")
        if (out.contains("Exception") || out.contains("Error")) throw IllegalStateException(out.take(300))
    }

    suspend fun permissions(pkg: String): List<Pair<String, Boolean>> =
        parsePermissions(exec("dumpsys package ${shellQuote(pkg)}", timeoutMs = 60_000))

    suspend fun setPermission(pkg: String, permission: String, grant: Boolean) {
        val verb = if (grant) "grant" else "revoke"
        exec("pm $verb ${shellQuote(pkg)} ${shellQuote(permission)}")
    }

    suspend fun downloadApk(app: TvApp): ByteArray = downloadRemote(app.apkPath)

    suspend fun clearAppCache(pkg: String) {
        val out = exec(clearCacheCommand(pkg), timeoutMs = 60_000)
        if (!out.contains("Success")) {
            throw IllegalStateException(out.take(300).ifBlank { "cache clear failed" })
        }
    }

    /**
     * Run one action over a selection, sequentially with per-app outcomes.
     * Critical system packages are skipped for freeze/unfreeze and reported by name;
     * failures are reported by name and never stop the rest of the batch.
     */
    suspend fun batch(apps: List<TvApp>, action: BatchAction): BatchResult {
        val (eligible, protectedApps) = partitionBatch(apps, action)
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (app in eligible) {
            runCatching {
                when (action) {
                    BatchAction.Freeze -> setEnabled(app, false)
                    BatchAction.Unfreeze -> setEnabled(app, true)
                    BatchAction.ClearCache -> clearAppCache(app.pkg)
                }
            }.onSuccess { done += app.label }
                .onFailure { failed += app.label }
        }
        return BatchResult(done, protectedApps.map { it.label }, failed)
    }

    // ---- shell ----

    private var shellJob: Job? = null
    private val mutableShellOutput = MutableStateFlow("")
    val shellOutput: StateFlow<String> = mutableShellOutput.asStateFlow()
    val shellRunning = MutableStateFlow(false)

    fun runShell(command: String, scope: kotlinx.coroutines.CoroutineScope) {
        if (command.isBlank() || shellRunning.value) return
        shellRunning.value = true
        mutableShellOutput.value += "\n$ $command\n"
        shellJob = scope.launch {
            try {
                val r = session().exec(
                    shell(command),
                    ExecSpec(timeoutMs = 120_000, idleTimeoutMs = 120_000, stdoutCap = 512 * 1024),
                )
                val text = (r.stdout + if (r.stderr.isNotBlank()) r.stderr else "").trimEnd()
                mutableShellOutput.value += (if (text.isBlank()) "(no output)" else text) + "\n[exit ${r.exit}]\n"
            } catch (e: Exception) {
                mutableShellOutput.value += "[${e.message ?: "error"}]\n"
            } finally {
                shellRunning.value = false
            }
        }
    }

    fun stopShell() {
        shellJob?.cancel()
        shellRunning.value = false
        mutableShellOutput.value += "[stopped]\n"
    }

    fun clearShell() { mutableShellOutput.value = "" }

    // ---- device info ----

    suspend fun deviceInfo(): DeviceInfo {
        val props = exec(
            "echo MODEL=\$(getprop ro.product.model); echo ANDROID=\$(getprop ro.build.version.release); " +
                "echo UPTIME=\$(cut -d' ' -f1 /proc/uptime)",
        )
        fun prop(key: String) = props.lineSequence()
            .firstOrNull { it.startsWith("$key=") }?.substringAfter('=')?.trim().orEmpty()
        val (storageUsed, storageTotal) = parseDf(exec("df -k /data"))
        val (ramUsed, ramTotal) = parseMemInfo(exec("cat /proc/meminfo"))
        val cpu1 = exec("head -1 /proc/stat")
        delay(600)
        val cpu2 = exec("head -1 /proc/stat")
        val (down, up) = parseNetDev(exec("cat /proc/net/dev"))
        return DeviceInfo(
            model = prop("MODEL"),
            android = prop("ANDROID"),
            storageUsed = storageUsed,
            storageTotal = storageTotal,
            ramUsed = ramUsed,
            ramTotal = ramTotal,
            cpuPercent = cpuPercent(cpu1, cpu2),
            netDown = down,
            netUp = up,
            uptimeSec = prop("UPTIME").toDoubleOrNull()?.toLong() ?: 0,
        )
    }
}
