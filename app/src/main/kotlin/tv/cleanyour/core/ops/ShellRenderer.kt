package tv.cleanyour.core.ops

import tv.cleanyour.core.model.PACKAGE_RE
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.model.TvKeyEvent

// Extracted from Mi5G TV ShellRenderer: only the remote lines (key events, mouse mode,
// text input, app launch/list). The debloat/launcher/module renderers stay in Mi5G TV.
@OptIn(tv.cleanyour.core.model.RawShell::class)
object ShellRenderer {
    const val MAX_INPUT_TEXT_LEN = 500
    const val MAX_MOUSE_COORD = 16_384
    private const val PM = "pm"
    private const val AM = "am"
    const val PLAY_STORE = "com.android.vending"

    fun keyEventLine(key: TvKeyEvent): ShellLine =
        ShellLine(ShellTokens.line(listOf("input", "keyevent", key.keyCode.toString())))

    fun keyLongPressLine(key: TvKeyEvent): ShellLine =
        ShellLine(ShellTokens.line(listOf("input", "keyevent", "--longpress", key.keyCode.toString())))

    private fun mouseLine(vararg argv: String): ShellLine =
        ShellLine(ShellTokens.line(listOf("input", "mouse") + argv.toList()))

    private fun mouseCoord(value: Int): String {
        require(value in 0..MAX_MOUSE_COORD) { "mouse coordinate out of range" }
        return value.toString()
    }

    fun mouseMoveLine(x: Int, y: Int): ShellLine =
        mouseLine("motionevent", "MOVE", mouseCoord(x), mouseCoord(y))

    fun mouseTapLine(x: Int, y: Int): ShellLine =
        mouseLine("tap", mouseCoord(x), mouseCoord(y))

    fun mouseDragLine(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): ShellLine {
        require(durationMs in 100..5_000) { "mouse drag duration out of range" }
        return mouseLine("draganddrop", mouseCoord(x1), mouseCoord(y1), mouseCoord(x2), mouseCoord(y2), durationMs.toString())
    }

    fun mouseLongPressLine(x: Int, y: Int): ShellLine =
        mouseLine("swipe", mouseCoord(x), mouseCoord(y), mouseCoord(x), mouseCoord(y), "600")

    fun displaySizeLine(): ShellLine = ShellLine(ShellTokens.line(listOf("wm", "size")))

    fun parseDisplaySize(output: String): Pair<Int, Int>? =
        Regex("""(\d{3,5})x(\d{3,5})""").findAll(output)
            .mapNotNull { m ->
                val w = m.groupValues[1].toIntOrNull(); val h = m.groupValues[2].toIntOrNull()
                if (w != null && h != null && w in 320..MAX_MOUSE_COORD && h in 240..MAX_MOUSE_COORD) w to h else null
            }.lastOrNull()

    fun escapeInputText(raw: String): String {
        val trimmed = raw.trim('\r', '\n')
        require(trimmed.isNotBlank() && trimmed.length <= MAX_INPUT_TEXT_LEN) { "input text must be 1 to $MAX_INPUT_TEXT_LEN characters" }
        val sb = StringBuilder()
        for (c in trimmed) {
            when {
                c == ' ' || c == '\t' -> sb.append("%s")
                c == '\'' -> {}
                c in '!'..'~' -> sb.append(c)
                else -> {}
            }
        }
        val token = sb.toString()
        require(token.isNotEmpty() && ShellTokens.isSafeToken(token)) { "input text has no printable ASCII characters" }
        return token
    }

    fun inputTextLine(raw: String): ShellLine =
        ShellLine(ShellTokens.line(listOf("input", "text", escapeInputText(raw))))

    fun launchPackageLine(pkg: String): ShellLine {
        require(PACKAGE_RE.matches(pkg)) { "invalid package name" }
        return ShellLine(ShellTokens.line(listOf("monkey", "-p", pkg, "-c", "android.intent.category.LEANBACK_LAUNCHER", "1")))
    }

    fun parsePackageList(output: String): List<String> = output.lineSequence()
        .map { it.trim().removePrefix("package:") }
        .filter { PACKAGE_RE.matches(it) }
        .distinct().toList()

    fun listThirdPartyPackagesLine(): ShellLine =
        ShellLine(ShellTokens.line(listOf(PM, "list", "packages", "-3")))

    fun openPlayStoreLines(): List<ShellLine> = listOf(
        ShellLine(ShellTokens.line(listOf(AM, "start", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.APP_MARKET"))),
        ShellLine(ShellTokens.line(listOf("monkey", "-p", PLAY_STORE, "-c", "android.intent.category.LEANBACK_LAUNCHER", "1"))),
    )
}
