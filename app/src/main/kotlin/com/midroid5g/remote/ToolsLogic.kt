package com.midroid5g.remote

import tv.cleanyour.core.model.RawShell
import tv.cleanyour.core.model.ShellLine

/** Pure parsing and safety rules for the atvTools-style features; unit-tested without a TV. */

data class TvApp(
    val pkg: String,
    val label: String,
    val apkPath: String,
    val sizeBytes: Long,
    val system: Boolean,
    val enabled: Boolean,
)

data class TvFile(val name: String, val path: String, val isDir: Boolean, val sizeBytes: Long)

data class DeviceInfo(
    val model: String = "",
    val android: String = "",
    val storageUsed: Long = 0,
    val storageTotal: Long = 0,
    val ramUsed: Long = 0,
    val ramTotal: Long = 0,
    val cpuPercent: Int = -1,
    val netDown: Long = 0,
    val netUp: Long = 0,
    val uptimeSec: Long = 0,
)

@OptIn(RawShell::class)
fun shell(text: String): ShellLine = ShellLine(text)

/** Single-quote a value for the TV shell; embedded quotes are closed, escaped, reopened. */
fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

/** Packages whose disable/uninstall can break the TV; blocked in the UI and controller. */
val CRITICAL_PACKAGES = setOf(
    "android",
    "com.android.systemui",
    "com.android.settings",
    "com.android.tv.settings",
    "com.android.shell",
    "com.android.packageinstaller",
    "com.google.android.packageinstaller",
    "com.android.permissioncontroller",
    "com.google.android.permissioncontroller",
    "com.google.android.tvlauncher",
    "com.android.tv.launcher",
    "com.google.android.leanbacklauncher",
    "com.android.launcher3",
    "com.android.providers.settings",
    "com.android.providers.media",
    "com.android.providers.downloads",
    "com.android.externalstorage",
    "com.android.bluetooth",
    "com.android.networkstack",
)

fun isCriticalPackage(pkg: String): Boolean =
    pkg in CRITICAL_PACKAGES || pkg.startsWith("com.android.providers.") ||
        pkg.startsWith("com.android.inputmethod")

/** `pm list packages -f` lines: package:/path/to/base.apk=com.example.app */
fun parsePackagePaths(output: String): List<Pair<String, String>> =
    output.lineSequence().mapNotNull { line ->
        val t = line.trim().removePrefix("package:")
        val eq = t.lastIndexOf('=')
        if (eq <= 0 || eq == t.length - 1) null else t.substring(eq + 1) to t.substring(0, eq)
    }.toList()

fun parsePackageNames(output: String): Set<String> =
    output.lineSequence().map { it.trim().removePrefix("package:") }.filter { it.contains('.') }.toSet()

/** Lines of `pkg|size` from the batch stat script. */
fun parseSizes(output: String): Map<String, Long> =
    output.lineSequence().mapNotNull { line ->
        val p = line.trim().split('|')
        if (p.size == 2) p[1].toLongOrNull()?.let { p[0] to it } else null
    }.toMap()

/** Lines of `D|size|/full/path` or `F|size|/full/path` from the listing script. */
fun parseFileList(output: String): List<TvFile> =
    output.lineSequence().mapNotNull { line ->
        val p = line.trim().split('|', limit = 3)
        if (p.size != 3 || (p[0] != "D" && p[0] != "F")) null
        else TvFile(
            name = p[2].substringAfterLast('/').ifBlank { p[2] },
            path = p[2],
            isDir = p[0] == "D",
            sizeBytes = p[1].toLongOrNull() ?: 0,
        )
    }.filter { it.name != "." && it.name != ".." }
        .sortedWith(compareByDescending<TvFile> { it.isDir }.thenBy { it.name.lowercase() }).toList()

/** Requested runtime permissions with granted state, from `dumpsys package`. */
fun parsePermissions(output: String): List<Pair<String, Boolean>> {
    val out = LinkedHashMap<String, Boolean>()
    var inRuntime = false
    for (raw in output.lineSequence()) {
        val line = raw.trim()
        when {
            line.startsWith("runtime permissions:") -> inRuntime = true
            line.endsWith(":") && !line.contains('=') -> inRuntime = false
            inRuntime && line.contains(": granted=") -> {
                val name = line.substringBefore(':').trim()
                if (name.contains('.')) out[name] = line.contains("granted=true")
            }
        }
    }
    return out.entries.map { it.key to it.value }
}

fun parseDf(output: String): Pair<Long, Long> {
    // Filesystem 1K-blocks Used Available Use% Mounted on  (toybox df -k)
    val line = output.lineSequence().drop(1).firstOrNull { it.isNotBlank() } ?: return 0L to 0L
    val cols = line.trim().split(Regex("\\s+"))
    if (cols.size < 4) return 0L to 0L
    val total = (cols[1].toLongOrNull() ?: 0) * 1024
    val used = (cols[2].toLongOrNull() ?: 0) * 1024
    return used to total
}

fun parseMemInfo(output: String): Pair<Long, Long> {
    var total = 0L
    var available = 0L
    for (line in output.lineSequence()) {
        when {
            line.startsWith("MemTotal:") -> total = line.filter { it.isDigit() }.toLongOrNull() ?: 0
            line.startsWith("MemAvailable:") -> available = line.filter { it.isDigit() }.toLongOrNull() ?: 0
        }
    }
    return (total - available).coerceAtLeast(0) * 1024 to total * 1024
}

/** Busy percent between two /proc/stat cpu lines; -1 when unknown. */
fun cpuPercent(first: String, second: String): Int {
    fun parse(s: String): Pair<Long, Long>? {
        val nums = s.trim().removePrefix("cpu").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (nums.size < 5) return null
        val idle = nums[3] + nums[4]
        return idle to nums.sum()
    }
    val a = parse(first) ?: return -1
    val b = parse(second) ?: return -1
    val totalDelta = b.second - a.second
    if (totalDelta <= 0) return -1
    val busy = totalDelta - (b.first - a.first)
    return (busy * 100 / totalDelta).toInt().coerceIn(0, 100)
}

fun parseNetDev(output: String): Pair<Long, Long> {
    var down = 0L
    var up = 0L
    for (line in output.lineSequence()) {
        val t = line.trim()
        if (!t.contains(':') || t.startsWith("Inter") || t.startsWith("face")) continue
        val name = t.substringBefore(':').trim()
        if (name == "lo") continue
        val nums = t.substringAfter(':').trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (nums.size >= 9) { down += nums[0]; up += nums[8] }
    }
    return down to up
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

fun formatUptime(sec: Long): String {
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return if (d > 0) "${d}d ${h}h ${m}m" else "${h}h ${m}m"
}

/** A safe staging file name for RemotePath segments (letters, digits, dot, dash, underscore). */
fun stagingName(original: String): String {
    val clean = original.substringAfterLast('/').map { if (it.isLetterOrDigit() || it in "._-") it else '_' }
        .joinToString("").trim('.', '_', '-').take(60)
    return clean.ifBlank { "file.bin" }.let { if (it.first().isLetterOrDigit()) it else "f$it" }
}
