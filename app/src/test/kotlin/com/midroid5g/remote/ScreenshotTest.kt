package com.midroid5g.remote

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding as padLayout
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.cleanyour.core.flows.RemoteConnection
import tv.cleanyour.core.flows.RemoteMode
import tv.cleanyour.core.flows.RemoteState
import tv.cleanyour.core.flows.RemoteTab
import tv.cleanyour.core.model.ConnectionState
import tv.cleanyour.core.model.Endpoint
import tv.cleanyour.core.model.TvId
import tv.cleanyour.core.session.BootOutcome
import tv.cleanyour.core.session.ExecResult
import tv.cleanyour.core.session.ExecSpec
import tv.cleanyour.core.session.InstallOutcome
import tv.cleanyour.core.session.PushResult
import tv.cleanyour.core.session.SessionHold
import tv.cleanyour.core.session.TvIdentity
import tv.cleanyour.core.session.TvSession
import tv.cleanyour.core.session.TvSession as Session
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.model.BlobRef
import tv.cleanyour.core.model.RemotePath
import java.io.File
import java.util.Locale

/**
 * Simulated screenshots of the 0.5.0 screens on the JVM (Robolectric + Compose test), the same
 * approach the other Mi5G apps use: no device, no emulator. A fake ADB session answers the
 * read-only shell lines the screens send, so each screen renders its real designed state.
 * Every screen is saved Arabic RTL and English, at 100% and 200% font, in the app's only
 * (dark) theme. PNGs land in build/shots/0.5.0 for the delivery branch.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w411dp-h891dp-xhdpi")
class ScreenshotTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // ---------- fake ADB session: answers the shell lines the screens read ----------

    private val homeComponents = """
        priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
        com.google.android.tvlauncher/.HomeActivity
        com.gathin.tvhome/.MainActivity
        com.midroid.mi5gtv/.MainActivity
    """.trimIndent()

    private val resolveHome = """
        priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
        com.google.android.tvlauncher/.HomeActivity
    """.trimIndent()

    private val packages = """
        package:/data/app/~~a1==/com.google.android.youtube.tv-x1/base.apk=com.google.android.youtube.tv
        package:/data/app/~~a2==/com.netflix.ninja-x2/base.apk=com.netflix.ninja
        package:/data/app/~~a3==/net.mbc.shahidTV-x3/base.apk=net.mbc.shahidTV
        package:/data/app/~~a4==/com.teamsmart.videomanager.tv-x4/base.apk=com.teamsmart.videomanager.tv
        package:/system/app/YouTubeMusic/YouTubeMusic.apk=com.google.android.youtube.tv.music
        package:/system/app/TVLauncher/TVLauncher.apk=com.google.android.tvlauncher
        package:/system/app/Settings/Settings.apk=com.android.settings
        package:/data/app/~~a5==/com.midroid.mi5gtv-x5/base.apk=com.midroid.mi5gtv
    """.trimIndent()

    private val systemPackages = """
        package:com.google.android.youtube.tv.music
        package:com.google.android.tvlauncher
        package:com.android.settings
    """.trimIndent()

    private val disabledPackages = "package:com.google.android.youtube.tv.music"

    private val sizes = """
        com.google.android.youtube.tv|48234496
        com.netflix.ninja|96468992
        net.mbc.shahidTV|31981568
        com.teamsmart.videomanager.tv|18874368
        com.google.android.youtube.tv.music|24117248
        com.google.android.tvlauncher|7549747
        com.android.settings|12582912
        com.midroid.mi5gtv|46981010
    """.trimIndent()

    private val ps = """
        PID USER %CPU %MEM NAME
        812 system 18.4 9.7 com.netflix.ninja
        1044 u0_a38 9.1 6.2 com.google.android.youtube.tv
        733 mediaserver 4.6 2.1 /system/bin/mediaserver
        1290 u0_a52 2.3 3.8 net.mbc.shahidTV
        512 root 0.9 1.2 com.google.android.tvlauncher
        2087 u0_a61 0.2 1.1 com.android.settings
    """.trimIndent()

    private val storageList = """
        D|0|/storage/emulated
        D|0|/storage/self
        D|0|/storage/1234-ABCD
    """.trimIndent()

    private val sdcardList = """
        D|0|/sdcard/Android
        D|0|/sdcard/DCIM
        D|0|/sdcard/Download
        D|0|/sdcard/Movies
        F|46981010|/sdcard/Mi5G-TV-3.1.1.apk
        F|24576|/sdcard/notes.txt
    """.trimIndent()

    private fun answer(cmd: String): String = when {
        cmd.startsWith("pm list packages -f | while") -> sizes
        cmd == "pm list packages -f" -> packages
        cmd == "pm list packages -s" -> systemPackages
        cmd == "pm list packages -d" -> disabledPackages
        cmd.startsWith("cmd package query-activities") -> homeComponents
        cmd.startsWith("cmd package resolve-activity") -> resolveHome
        cmd.startsWith("cmd package query-services") ->
            "com.android.dreams.basic/.BasicDreams\ncom.android.dreams.phototable/.PhotoTable"
        cmd == "settings get secure screensaver_enabled" -> "1"
        cmd == "settings get secure screensaver_components" ->
            "com.android.dreams.basic/.BasicDreams:com.android.dreams.phototable/.PhotoTable"
        cmd == "settings get system screen_off_timeout" -> "900000"
        cmd == "settings get secure sleep_timeout" -> "1800000"
        cmd == "settings get global private_dns_mode" -> "hostname"
        cmd == "settings get global private_dns_specifier" -> "dns.google"
        cmd.startsWith("ps -A") -> ps
        cmd.startsWith("for f in ") -> {
            val dir = cmd.substringAfter("for f in '").substringBefore("'")
            java.io.File("/tmp/answer.log").appendText("dir=[$dir]\n")
            when (dir) { "/storage" -> storageList; "/sdcard" -> sdcardList; else -> "" }
        }
        else -> ""
    }

    private class FakeSession(private val respond: (String) -> String) : Session {
        override val tvId = TvId("a1b2c3d4e5f60718")
        override val identity = TvIdentity(tvId, "4F2A", "mibox4", "Mi TV 4S", 30, true, emptySet(), 1024 * 1024)
        override val state: StateFlow<ConnectionState> = MutableStateFlow(
            ConnectionState.Connected(Endpoint.PlainTcp("192.168.1.42", 5555), emptySet(), 1024 * 1024),
        )
        override suspend fun exec(line: ShellLine, spec: ExecSpec): ExecResult =
            ExecResult(0, respond(line.text), "", false, 4)
        override fun lines(line: ShellLine, spec: ExecSpec) = flowOf(respond(line.text))
        override suspend fun push(src: BlobRef, dest: RemotePath, onProgress: (Long) -> Unit): PushResult =
            PushResult(0, 0, null)
        override suspend fun pull(src: RemotePath, maxBytes: Long): ByteArray = ByteArray(0)
        override suspend fun installStream(apk: BlobRef, size: Long, onProgress: (Long) -> Unit): InstallOutcome =
            InstallOutcome.Installed
        override suspend fun reboot() {}
        override suspend fun awaitBoot(timeoutMs: Long): BootOutcome = BootOutcome.Timeout
        override fun hold(): SessionHold = object : SessionHold { override fun close() {} }
        override suspend fun close() {}
    }

    private fun wire(remote: RemoteController, tvName: String) {
        val cls = RemoteController::class.java
        cls.getDeclaredField("session").apply { isAccessible = true }.set(remote, FakeSession(::answer))
        val flow = cls.getDeclaredField("mutableState").apply { isAccessible = true }.get(remote) as MutableStateFlow<RemoteState>
        flow.value = RemoteState(tvName = tvName, connection = RemoteConnection.Connected)
    }

    // ---------- the frame the app puts around a screen (bottom bar of the TV tab) ----------

    private enum class Tab(val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
        Remote(R.string.tab_remote, CytIcons.Remote),
        Tools(R.string.tab_tools, CytIcons.Wrench),
        Apps(R.string.tab_apps, CytIcons.Grid),
        Shell(R.string.tab_shell, CytIcons.Terminal),
        Info(R.string.tab_info, CytIcons.Info),
    }

    @Composable
    private fun AppFrame(selected: Tab, content: @Composable () -> Unit) {
        Scaffold(bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == selected, onClick = {},
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        }) { padding -> Box(Modifier.fillMaxSize().padLayout(padding)) { content() } }
    }

    @Composable
    private fun ShotTheme(fontScale: Float, content: @Composable () -> Unit) {
        // The app's own dark scheme (MainActivity's fallback when Material You is not available).
        val scheme = darkColorScheme(primary = Color(0xFFD4A72C), onPrimary = Color(0xFF241A00))
        val d = LocalDensity.current
        MaterialTheme(colorScheme = scheme) {
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
    }

    // ---------- capture ----------

    private fun save(name: String, bitmap: Bitmap) {
        val dir = File(System.getProperty("shots.dir") ?: "build/shots/0.5.0").apply { mkdirs() }
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drawWindow(name: String) {
        compose.waitForIdle()
        var bmp: Bitmap? = null
        compose.activityRule.scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val b = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(b))
            bmp = b
        }
        save(name, bmp!!)
    }

    private fun drawDialog(name: String) {
        compose.waitForIdle()
        var bmp: Bitmap? = null
        Espresso.onView(ViewMatchers.isRoot()).inRoot(RootMatchers.isDialog()).check { view, _ ->
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            bmp = b
        }
        save(name, bmp!!)
    }

    private fun clickText(text: String) {
        compose.waitForIdle()
        compose.onAllNodesWithText(text)[0].performClick()
        compose.waitForIdle()
    }

    private fun registryOwner(): ActivityResultRegistryOwner {
        val reg = compose.activity.activityResultRegistry
        return object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = reg
        }
    }

    private fun configured(english: Boolean, fontScale: Float = 1f): Context {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration)
        val loc = if (english) Locale.US else Locale.forLanguageTag("ar")
        config.setLocale(loc)
        config.setLayoutDirection(loc)
        config.fontScale = fontScale
        val c = app.createConfigurationContext(config)
        c.resources.displayMetrics.scaledDensity = c.resources.displayMetrics.density * fontScale
        return c
    }

    // ---------- the screens ----------

    private enum class Shot(val id: String) {
        Tools("1_tools"), Remote("2_remote"), Launcher("3_launcher"), Screensaver("4_screensaver"),
        Dns("5_dns"), Processes("6_processes"), Files("7_files"),
    }

    @Test
    fun captureAll() {
        val remote = RemoteController(ApplicationProvider.getApplicationContext())
        wire(remote, "Mi TV 4S")
        val tools = ToolsController(ApplicationProvider.getApplicationContext(), remote)
        val remoteState = RemoteState(
            tvName = "Mi TV 4S", connection = RemoteConnection.Connected, mode = RemoteMode.Buttons,
            tab = RemoteTab.Remote,
        )

        var english by mutableStateOf(false)
        var fontScale by mutableStateOf(1f)
        var shot by mutableStateOf(Shot.Tools)

        val registryOwner = registryOwner()
        compose.setContent {
            val ctx = remember(english, fontScale) { configured(english, fontScale) }
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalContext provides ctx,
                LocalConfiguration provides ctx.resources.configuration,
                LocalLayoutDirection provides if (english) LayoutDirection.Ltr else LayoutDirection.Rtl,
            ) {
                ShotTheme(fontScale) {
                    when (shot) {
                        Shot.Tools -> AppFrame(Tab.Tools) { ToolsScreen(tools) }
                        Shot.Remote -> AppFrame(Tab.Remote) {
                            RemoteScreen(remoteState, onIntent = {}, onBack = {}, showTabs = false)
                        }
                        Shot.Launcher -> AppFrame(Tab.Tools) { LauncherScreen(tools, onBack = {}) }
                        Shot.Screensaver -> AppFrame(Tab.Tools) { ScreensaverScreen(tools, onBack = {}) }
                        Shot.Dns -> AppFrame(Tab.Tools) { DnsScreen(tools, onBack = {}) }
                        Shot.Processes -> AppFrame(Tab.Tools) { ProcessesScreen(tools, onBack = {}) }
                        Shot.Files -> AppFrame(Tab.Tools) { FilesScreen(tools, onBack = {}) }
                    }
                }
            }
        }

        for (en in listOf(false, true)) {
            english = en
            Locale.setDefault(if (en) Locale.US else Locale.forLanguageTag("ar"))
            val lang = if (en) "en" else "ar"
            for (scale in listOf(1f, 2f)) {
                fontScale = scale
                val px = if (scale == 1f) "100" else "200"
                for (s in Shot.entries) {
                    shot = s
                    compose.waitForIdle()
                    drawWindow("${lang}_${px}_${s.id}")
                }
            }
        }
    }

    /** The two designed dialogs: install options and recording options (opened from Tools). */
    @Test
    fun captureDialogsAr() = captureDialogs(english = false)

    @Test
    @Config(qualifiers = "en-rUS-ldltr-w411dp-h891dp-xhdpi")
    fun captureDialogsEn() = captureDialogs(english = true)

    private fun captureDialogs(english: Boolean) {
        val remote = RemoteController(ApplicationProvider.getApplicationContext())
        wire(remote, "Mi TV 4S")
        val tools = ToolsController(ApplicationProvider.getApplicationContext(), remote)

        var fontScale by mutableStateOf(1f)
        val registryOwner = registryOwner()
        val lang = if (english) "en" else "ar"
        Locale.setDefault(if (english) Locale.US else Locale.forLanguageTag("ar"))

        compose.setContent {
            val ctx = remember(fontScale) { configured(english, fontScale) }
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalContext provides ctx,
                LocalConfiguration provides ctx.resources.configuration,
                LocalLayoutDirection provides if (english) LayoutDirection.Ltr else LayoutDirection.Rtl,
            ) {
                ShotTheme(fontScale) {
                    AppFrame(Tab.Tools) { ToolsScreen(tools) }
                }
            }
        }
        compose.waitForIdle()

        for (scale in listOf(1f, 2f)) {
            fontScale = scale
            // The dialog window takes its density from the activity resources, not LocalDensity.
            compose.activityRule.scenario.onActivity { a ->
                a.resources.configuration.fontScale = scale
                a.resources.displayMetrics.scaledDensity = a.resources.displayMetrics.density * scale
            }
            val px = if (scale == 1f) "100" else "200"
            val labelCtx = configured(english, scale)
            clickText(labelCtx.getString(R.string.install_advanced))
            drawDialog("${lang}_${px}_8_install_dialog")
            Espresso.pressBack()
            compose.waitForIdle()
            clickText(labelCtx.getString(R.string.tool_record))
            drawDialog("${lang}_${px}_9_record_dialog")
            Espresso.pressBack()
            compose.waitForIdle()
        }
    }
}
