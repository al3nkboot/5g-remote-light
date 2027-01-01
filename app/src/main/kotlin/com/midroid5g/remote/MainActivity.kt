package com.midroid5g.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Icon
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import android.os.Build
import androidx.compose.foundation.layout.padding as padLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = RemoteController(applicationContext)
        val openRemote = intent?.action == ACTION_REMOTE
        setContent {
            val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(this)
                else darkColorScheme(primary = Color(0xFFD4A72C))
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App(controller, openRemote)
                }
            }
        }
    }

    companion object { const val ACTION_REMOTE = "com.midroid5g.remote.action.REMOTE" }
}

private enum class MainTab { Remote, Tools, Apps, Shell, Info }

@Composable
private fun App(controller: RemoteController, openRemote: Boolean) {
    val context = LocalContext.current
    val tvs by controller.tvs.collectAsState()
    val state by controller.state.collectAsState()
    val tools = remember { ToolsController(context.applicationContext, controller) }
    var screen by remember {
        mutableStateOf(
            if (openRemote) controller.lastTv()?.also { controller.open(it) }?.let { "tv" } ?: "connect"
            else "connect",
        )
    }
    var tab by remember { mutableStateOf(MainTab.Remote) }
    when (screen) {
        "tv" -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf(
                        MainTab.Remote to (CytIcons.Remote to R.string.tab_remote),
                        MainTab.Tools to (CytIcons.Wrench to R.string.tab_tools),
                        MainTab.Apps to (CytIcons.Grid to R.string.tab_apps),
                        MainTab.Shell to (CytIcons.Terminal to R.string.tab_shell),
                        MainTab.Info to (CytIcons.Info to R.string.tab_info),
                    ).forEach { (t, iconLabel) ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(iconLabel.first, contentDescription = null) },
                            label = { Text(stringResource(iconLabel.second)) },
                            alwaysShowLabel = false,
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padLayout(padding)) {
                when (tab) {
                    MainTab.Remote -> RemoteScreen(state, controller::onIntent,
                        onBack = { screen = "connect" }, showTabs = false,
                        onOpenAppsTab = { tab = MainTab.Apps })
                    MainTab.Tools -> ToolsScreen(tools)
                    MainTab.Apps -> AppsScreen(tools, controller)
                    MainTab.Shell -> ShellScreen(tools)
                    MainTab.Info -> InfoScreen(tools)
                }
            }
        }
        "about" -> AboutScreen { screen = "connect" }
        else -> ConnectScreen(
            controller = controller,
            tvs = tvs,
            onOpen = { tv -> controller.open(tv); tab = MainTab.Remote; screen = "tv" },
            onAbout = { screen = "about" },
        )
    }
}

@Composable
private fun ConnectScreen(
    controller: RemoteController,
    tvs: List<SavedTv>,
    onOpen: (SavedTv) -> Unit,
    onAbout: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("5555") }
    var pairPort by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf("") }
    val pairing by controller.pairingStatus.collectAsState()
    val discovered by controller.discovered.collectAsState()
    val searching by controller.searching.collectAsState()
    LaunchedEffect(Unit) { controller.startDiscovery() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = onAbout) { Text(stringResource(R.string.about)) }
        }
        Text(stringResource(R.string.connect_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (tvs.isNotEmpty()) {
            Text(stringResource(R.string.saved_tvs), style = MaterialTheme.typography.titleMedium)
            tvs.forEach { tv ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).clickable { onOpen(tv) }.padding(vertical = 10.dp)) {
                        Text(tv.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${tv.host}:${tv.port}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { controller.removeTv(tv) }) { Text(stringResource(R.string.remove)) }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.discovered_tvs), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { controller.refreshDiscovery() }) { Text(stringResource(R.string.discovery_refresh)) }
        }
        if (searching) Text(stringResource(R.string.discovery_searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (discovered.isEmpty() && !searching) {
            Text(stringResource(R.string.discovery_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        discovered.forEach { tv ->
            val ready = tv.port5555Open == true
            Column(
                Modifier.fillMaxWidth().clickable {
                    name = tv.friendlyName ?: tv.model ?: tv.host
                    host = tv.host
                    when {
                        ready -> { port = "5555"; val saved = SavedTv(name, tv.host, 5555); controller.addTv(saved); onOpen(saved) }
                        tv.pairingService != null -> pairPort = tv.pairingService.port.toString()
                        tv.connectService != null -> port = tv.connectService.port.toString()
                    }
                }.padding(vertical = 10.dp),
            ) {
                Text(tv.friendlyName ?: tv.model ?: tv.host, style = MaterialTheme.typography.bodyLarge)
                Text(
                    tv.host + " · " + stringResource(
                        when {
                            ready -> R.string.discovery_ready
                            tv.pairingService != null -> R.string.discovery_pairing
                            else -> R.string.discovery_seen
                        },
                    ),
                    color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.add_tv), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.tv_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(host, { host = it }, label = { Text(stringResource(R.string.tv_host)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.tv_port)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(
            onClick = {
                val tv = SavedTv(name.ifBlank { host.trim() }, host.trim(), port.toIntOrNull() ?: 5555)
                controller.addTv(tv); onOpen(tv)
            },
            enabled = host.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.connect)) }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.pair_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.pair_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(pairPort, { pairPort = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.pair_port)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(pairCode, { pairCode = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.pair_code)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(
            onClick = { controller.pair(host.trim(), pairPort.toIntOrNull() ?: 0, pairCode) },
            enabled = host.isNotBlank() && pairPort.isNotBlank() && pairCode.length == 6,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.pair)) }
        pairing?.let {
            Text(
                stringResource(
                    when {
                        it == "paired" -> R.string.pair_done
                        it == "wrong-code" -> R.string.pair_wrong
                        it == "unreachable" -> R.string.pair_unreachable
                        it == "pairing" -> R.string.pairing
                        else -> R.string.pair_error
                    },
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(LanguageStore.current(context)) }
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.about), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.about_body))
        Text(stringResource(R.string.about_features_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_features))
        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                AppLanguage.Arabic to "العربية",
                AppLanguage.English to "English",
                AppLanguage.System to stringResource(R.string.language_system),
            ).forEach { (option, label) ->
                if (option == language) {
                    Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(label) }
                } else {
                    OutlinedButton(
                        onClick = {
                            language = option
                            LanguageStore.save(context, option)
                            (context as? Activity)?.recreate()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(label) }
                }
            }
        }
        UpdateSection(version)
        AboutRow(R.string.about_version, version)
        AboutRow(R.string.about_package, context.packageName)
        AboutRow(R.string.about_platform, stringResource(R.string.about_platform_value))
        AboutRow(R.string.about_license, "MIT")
        AboutRow(R.string.about_developer, "@midroid5G")
        Text(stringResource(R.string.about_privacy_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_privacy))
        Text(stringResource(R.string.about_limits_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_limits))
        Button(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://paypal.me/Midroid5G"))) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.support)) }
        OutlinedButton(
            onClick = {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/al3nkboot/5g-remote-light")),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.about_repository)) }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.remote_back)) }
    }
}

@Composable
private fun AboutRow(labelRes: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(labelRes), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Bold)
    }
}

/** Self-update check against GitHub releases; install always goes through the system installer. */
@Composable
private fun UpdateSection(currentVersion: String) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val updater = remember { SelfUpdater(context.applicationContext) }
    var status by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf<ReleaseInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }

    Text(stringResource(R.string.update_title), style = MaterialTheme.typography.titleMedium)
    status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    progress?.let {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { it.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                busy = true; available = null
                status = context.getString(R.string.update_checking)
                scope.launch {
                    runCatching { updater.checkLatest() }
                        .onSuccess { release ->
                            if (compareVersions(release.version, currentVersion) > 0) {
                                available = release
                                status = context.getString(R.string.update_available, release.version)
                            } else {
                                status = context.getString(R.string.update_latest, currentVersion)
                            }
                        }
                        .onFailure { status = friendlyFailure(context, it) }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.update_check)) }
        val release = available
        if (release != null) {
            Button(
                onClick = {
                    busy = true; progress = null
                    status = context.getString(R.string.update_downloading)
                    scope.launch {
                        runCatching {
                            val file = updater.download(release) { progress = it }
                            status = context.getString(R.string.update_verifying)
                            updater.verify(file)
                            updater.install(file)
                        }.onSuccess { status = context.getString(R.string.update_verified) }
                            .onFailure { status = friendlyFailure(context, it) }
                        busy = false; progress = null
                    }
                },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.update_download_install)) }
        }
    }
}
