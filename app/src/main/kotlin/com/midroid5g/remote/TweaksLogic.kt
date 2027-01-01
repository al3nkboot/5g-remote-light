package com.midroid5g.remote

/**
 * Pure logic for the 0.5.0 «System & Tweaks» batch: error translation, launcher,
 * screensaver, DNS, process list, recording presets and advanced install flags.
 * Everything here is unit-tested without a TV; the controller only runs the
 * commands these functions build and feeds them the raw shell output.
 */

// ---------- (ج) designed error states: raw exceptions never reach the UI ----------

enum class TvError {
    NOT_CONNECTED, UNAUTHORIZED, UNREACHABLE, REFUSED, TIMEOUT, PROTECTED, REFUSED_PATH, FAILED,
}

/** Map any controller/session failure text to one honest, plain-language category. */
fun classifyError(raw: String?): TvError {
    val m = raw.orEmpty().lowercase()
    return when {
        m.isBlank() -> TvError.FAILED
        "not-connected" in m || "not connected" in m || "no session" in m -> TvError.NOT_CONNECTED
        "protected" in m -> TvError.PROTECTED
        m.trim() == "refused" -> TvError.REFUSED_PATH
        "unauthorized" in m || "not authorized" in m || "authentication failed" in m ||
            "auth failed" in m || "device unauthorized" in m -> TvError.UNAUTHORIZED
        "timed out" in m || "timeout" in m || "deadline" in m -> TvError.TIMEOUT
        "connection refused" in m || "econnrefused" in m -> TvError.REFUSED
        "unreachable" in m || "no route to host" in m || "unknownhost" in m ||
            "unknown host" in m || "failed to connect" in m || "connectexception" in m ||
            "broken pipe" in m || "connection reset" in m || "socket" in m ||
            "stream closed" in m || "eof" in m -> TvError.UNREACHABLE
        else -> TvError.FAILED
    }
}

/** The pm install failure code inside `Failure [INSTALL_FAILED_...]: ...`, when present. */
fun installFailureCode(raw: String?): String? =
    raw?.let { Regex("INSTALL_FAILED[A-Z0-9_]*").find(it)?.value }

// ---------- (أ-1) launcher manager ----------

/** A flattened component string "pkg/Class" as `cmd package ... --brief` prints it. */
fun isComponentString(value: String): Boolean {
    val t = value.trim()
    val slash = t.indexOf('/')
    return slash > 0 && slash < t.length - 1 && t.substring(0, slash).contains('.') &&
        !t.contains(' ') && !t.contains('{')
}

fun componentPackage(component: String): String = component.trim().substringBefore('/')

/** Short human form of a component: the class name without its package prefix. */
fun componentShort(component: String): String {
    val t = component.trim()
    val cls = t.substringAfter('/', t)
    val pkg = componentPackage(t)
    return if (cls.startsWith("$pkg.")) cls.removePrefix("$pkg.") else cls.removePrefix(".")
}

/** All component lines of a `--brief` query/resolve dump, in order, de-duplicated. */
fun parseBriefComponents(output: String): List<String> =
    output.lineSequence().map { it.trim() }
        .filter { isComponentString(it) }
        .distinct().toList()

/** The currently resolved default component: the last component line of a resolve dump. */
fun parseResolvedComponent(output: String): String? = parseBriefComponents(output).lastOrNull()

// ---------- (أ-2) screensaver manager ----------

/** `settings get` prints the literal "null" for an unset key. */
fun parseSettingValue(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

data class ScreensaverState(
    val enabled: Boolean = false,
    /** Flattened dream components (the setting can hold more than one; first is current). */
    val components: List<String> = emptyList(),
    val screenOffTimeoutMs: Long = 0,
    /** -1 means never; 0 means unset on this device. */
    val sleepTimeoutMs: Long = 0,
) {
    val currentComponent: String? get() = components.firstOrNull()
}

fun parseComponentsSetting(raw: String?): List<String> =
    parseSettingValue(raw)?.split(':')?.map { it.trim() }?.filter { isComponentString(it) }.orEmpty()

/** Timeout choices offered for both screensaver timeouts, in milliseconds. */
val TIMEOUT_CHOICES_MS: List<Long> =
    listOf(60_000, 300_000, 600_000, 900_000, 1_800_000, 3_600_000, -1)

// ---------- (أ-3) private DNS ----------

enum class DnsMode { OFF, AUTO, HOSTNAME }

fun parseDnsMode(modeRaw: String?, specifier: String?): Pair<DnsMode, String> = when (parseSettingValue(modeRaw)) {
    "off" -> DnsMode.OFF to ""
    "hostname" -> DnsMode.HOSTNAME to (parseSettingValue(specifier) ?: "")
    else -> DnsMode.AUTO to ""
}

/** Settings writes for a DNS change; the specifier is cleared unless a host is set. */
fun dnsSetCommands(mode: DnsMode, host: String): List<String> = when (mode) {
    DnsMode.OFF -> listOf(
        "settings put global private_dns_mode off",
        "settings delete global private_dns_specifier",
    )
    DnsMode.AUTO -> listOf(
        "settings put global private_dns_mode opportunistic",
        "settings delete global private_dns_specifier",
    )
    DnsMode.HOSTNAME -> listOf(
        "settings put global private_dns_specifier ${shellQuote(host.trim())}",
        "settings put global private_dns_mode hostname",
    )
}

/** A plausible DNS hostname: labels of letters, digits and dashes joined by dots. */
fun isValidDnsHost(host: String): Boolean {
    val h = host.trim()
    return h.length in 3..253 && h.contains('.') &&
        h.split('.').all { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '-' } }
}

// ---------- (أ-4) process monitor ----------

data class TvProcess(
    val pid: Int,
    val user: String,
    val cpuPercent: Float?,
    val memPercent: Float?,
    val name: String,
) {
    /** App processes report their package name; only those can be force-stopped by name. */
    val isPackage: Boolean get() = name.contains('.') && !name.contains('/') && !name.contains(' ')
}

/**
 * Parse `ps` output defensively. Preferred form (requested explicitly):
 * `PID USER %CPU %MEM NAME`. Fallback: toybox default `USER PID PPID VSZ RSS WCHAN ADDR S NAME`.
 * Lines that match neither are skipped, never guessed.
 */
fun parsePs(output: String): List<TvProcess> {
    val out = mutableListOf<TvProcess>()
    for (raw in output.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("PID") || line.startsWith("USER")) continue
        val t = line.split(Regex("\\s+"))
        val rich = if (t.size >= 5) {
            val pid = t[0].toIntOrNull()
            val cpu = t[2].toFloatOrNull()
            val mem = t[3].toFloatOrNull()
            if (pid != null && cpu != null && mem != null && !t[1].contains('.')) {
                TvProcess(pid, t[1], cpu, mem, t.drop(4).joinToString(" "))
            } else null
        } else null
        val plain = if (rich == null && t.size >= 9) {
            val pid = t[1].toIntOrNull()
            if (pid != null) TvProcess(pid, t[0], null, null, t.drop(8).joinToString(" ")) else null
        } else null
        (rich ?: plain)?.let { out += it }
    }
    return out.sortedWith(compareByDescending<TvProcess> { it.cpuPercent ?: -1f }.thenBy { it.name })
}

// ---------- (د) files: storage roots and the delete guard ----------

/** Roots shown in the file manager: internal storage plus every USB volume under /storage. */
fun storageRoots(storageEntries: List<String>): List<String> {
    val usb = storageEntries.map { it.trim() }
        .filter { it.isNotEmpty() && it != "emulated" && it != "self" && !it.contains('/') && !it.contains(' ') }
        .sorted()
        .map { "/storage/$it" }
    return listOf("/sdcard") + usb
}

/** Deletion stays inside user storage: /sdcard or a mounted /storage volume, never a root itself. */
fun deleteAllowed(path: String): Boolean =
    (path.startsWith("/sdcard/") && path.length > "/sdcard/".length) ||
        (path.startsWith("/storage/") && path.removePrefix("/storage/").contains('/'))

/** A single safe path segment typed by the user (folder or file name). */
fun isSafeSegment(name: String): Boolean {
    val n = name.trim()
    return n.isNotEmpty() && n != "." && n != ".." && !n.contains('/') && !n.contains('\\')
}

// ---------- (هـ) advanced install ----------

data class InstallOptions(
    val replace: Boolean = true,
    val allowDowngrade: Boolean = false,
    val grantAll: Boolean = false,
) {
    /** The plain streaming install path is used only for the default option set. */
    val isDefault: Boolean get() = this == InstallOptions()
}

fun installFlags(options: InstallOptions): String = buildString {
    if (options.replace) append(" -r")
    if (options.allowDowngrade) append(" -d")
    if (options.grantAll) append(" -g")
}

fun pmInstallCommand(options: InstallOptions, devicePath: String): String =
    "pm install${installFlags(options)} ${shellQuote(devicePath)}"

// ---------- (و) recording ----------

enum class RecordPreset(val size: String?, val bitRate: Int?) {
    ORIGINAL(null, null),
    P1080("1920x1080", 12_000_000),
    P720("1280x720", 6_000_000),
}

/** The screenrecord line for a preset; the 180-second cap always applies. */
fun recordCommand(preset: RecordPreset, devicePath: String): String = buildString {
    append("screenrecord --time-limit 180")
    preset.size?.let { append(" --size $it") }
    preset.bitRate?.let { append(" --bit-rate $it") }
    append(" ${shellQuote(devicePath)}")
}

/** mm:ss for the recording elapsed indicator. */
fun formatElapsed(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

// ---------- (أ) tweaks summary shown on the tools rows ----------

data class TweaksSummary(
    val homeComponent: String? = null,
    val homeLabel: String? = null,
    val screensaver: ScreensaverState? = null,
    val dnsMode: DnsMode? = null,
    val dnsHost: String = "",
)
