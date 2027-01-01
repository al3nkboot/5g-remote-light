package com.midroid5g.remote

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.cleanyour.core.flows.RemoteConnection

/**
 * Shared pieces for the 0.5.0 designed states (spec ج): failures are translated to
 * plain language here, and raw exception text never reaches the UI.
 */

fun friendlyErrorRes(error: TvError): Int = when (error) {
    TvError.NOT_CONNECTED -> R.string.err_not_connected
    TvError.UNAUTHORIZED -> R.string.err_unauthorized
    TvError.UNREACHABLE -> R.string.err_unreachable
    TvError.REFUSED -> R.string.err_refused
    TvError.TIMEOUT -> R.string.err_timeout
    TvError.PROTECTED -> R.string.err_protected
    TvError.REFUSED_PATH -> R.string.err_refused_path
    TvError.FAILED -> R.string.err_generic
}

fun friendlyFailure(context: Context, e: Throwable): String {
    installFailureCode(e.message)?.let { return context.getString(R.string.install_failed_code, it) }
    return context.getString(friendlyErrorRes(classifyError(e.message)))
}

/** The designed disconnection banner: plain reason plus a retry that reconnects. */
@Composable
fun DisconnectedBanner(tools: ToolsController) {
    val state by tools.remoteState.collectAsState()
    if (state.connection != RemoteConnection.NotConnected) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(CytIcons.Alert, contentDescription = null, tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.manage_unreachable_title),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(friendlyErrorRes(classifyError(state.lastStatus))),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(onClick = { tools.reconnect() }) { Text(stringResource(R.string.retry)) }
        }
    }
}

/** Busy/status state shared by the tweaks screens. */
class TweakOp {
    var busy by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
}

@Composable
fun TweakStatus(op: TweakOp) {
    if (op.busy) Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.working), Modifier.padding(start = 10.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    op.status?.let {
        Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            color = if (op.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    }
}

/** Scaffold for one tweaks screen: back row, title, disconnection banner, then content. */
@Composable
fun TweakScreen(titleRes: Int, tools: ToolsController, onBack: () -> Unit, content: @Composable () -> Unit) {
    val state by tools.remoteState.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(CytIcons.Back, contentDescription = stringResource(R.string.remote_back)) }
            Text(stringResource(titleRes), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        DisconnectedBanner(tools)
        if (state.connection == RemoteConnection.NotConnected) {
            Text(stringResource(R.string.err_not_connected), Modifier.padding(20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            content()
        }
    }
}

@Composable
private fun TweakRow(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            if (badge != null) {
                Text(badge, color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
            }
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun TweakConfirm(text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.confirm_title)) },
        text = { Text(text) },
        confirmButton = { Button(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------------- Launcher manager (أ-1) ----------------

@Composable
fun LauncherScreen(tools: ToolsController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { TweakOp() }
    var components by remember { mutableStateOf<List<String>?>(null) }
    var current by remember { mutableStateOf<String?>(null) }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var confirmSet by remember { mutableStateOf<String?>(null) }

    fun load() {
        op.busy = true; op.failed = false
        scope.launch {
            runCatching {
                val comps = tools.homeComponents()
                val cur = tools.currentHomeComponent()
                val apps = runCatching { tools.listApps() }.getOrDefault(emptyList())
                Triple(comps, cur, apps.associate { it.pkg to it.label })
            }.onSuccess { (comps, cur, map) -> components = comps; current = cur; labels = map }
                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
            op.busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    TweakScreen(R.string.launcher_title, tools, onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            TweakStatus(op)
            val comps = components
            when {
                comps == null && !op.busy -> Unit
                comps == null -> Unit
                comps.isEmpty() -> Text(stringResource(R.string.launcher_none), Modifier.padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    Text(stringResource(R.string.launcher_current), Modifier.padding(start = 20.dp, top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                    val cur = current
                    Text(
                        if (cur != null) labels[componentPackage(cur)] ?: componentPackage(cur)
                        else stringResource(R.string.tweak_value_loading),
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    comps.forEach { comp ->
                        val pkg = componentPackage(comp)
                        TweakRow(
                            title = labels[pkg] ?: pkg,
                            subtitle = componentShort(comp),
                            badge = if (comp == cur) stringResource(R.string.launcher_default_badge) else null,
                            actionLabel = if (comp == cur) null else stringResource(R.string.launcher_set),
                            onAction = if (comp == cur) null else ({ confirmSet = comp }),
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    confirmSet?.let { comp ->
        TweakConfirm(
            stringResource(R.string.confirm_set_home, labels[componentPackage(comp)] ?: componentPackage(comp)),
            onDismiss = { confirmSet = null },
            onConfirm = {
                op.busy = true; op.failed = false; op.status = null
                scope.launch {
                    runCatching { tools.setHome(comp) }
                        .onSuccess { op.status = context.getString(R.string.launcher_done); load() }
                        .onFailure {
                            op.status = if (it.message?.contains("refused") == true)
                                context.getString(R.string.launcher_failed) else friendlyFailure(context, it)
                            op.failed = true
                        }
                    op.busy = false
                }
            },
        )
    }
}

// ---------------- Screensaver manager (أ-2) ----------------

@Composable
fun ScreensaverScreen(tools: ToolsController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { TweakOp() }
    var saver by remember { mutableStateOf<ScreensaverState?>(null) }
    var dreams by remember { mutableStateOf<List<String>>(emptyList()) }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun load() {
        op.busy = true; op.failed = false
        scope.launch {
            runCatching {
                val s = tools.screensaverState()
                val d = runCatching { tools.dreamComponents() }.getOrDefault(emptyList())
                val apps = runCatching { tools.listApps() }.getOrDefault(emptyList())
                Triple(s, d, apps.associate { it.pkg to it.label })
            }.onSuccess { (s, d, map) -> saver = s; dreams = d; labels = map }
                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
            op.busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    fun run(block: suspend () -> String) {
        op.busy = true; op.failed = false; op.status = null
        scope.launch {
            runCatching { block() }
                .onSuccess { op.status = it; load() }
                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
            op.busy = false
        }
    }

    TweakScreen(R.string.saver_title, tools, onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            TweakStatus(op)
            val s = saver
            if (s != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.saver_enabled), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = s.enabled, onCheckedChange = { want ->
                        run { tools.setScreensaverEnabled(want); context.getString(R.string.done) }
                    })
                }
                Text(stringResource(R.string.saver_component), Modifier.padding(start = 20.dp, top = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                if (dreams.isEmpty()) {
                    Text(stringResource(R.string.saver_none), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    dreams.forEach { comp ->
                        val pkg = componentPackage(comp)
                        TweakRow(
                            title = labels[pkg] ?: pkg,
                            subtitle = componentShort(comp),
                            badge = if (comp == s.currentComponent) stringResource(R.string.launcher_default_badge) else null,
                            actionLabel = if (comp == s.currentComponent) null else stringResource(R.string.launcher_set),
                            onAction = if (comp == s.currentComponent) null else ({
                                run { tools.setScreensaverComponent(comp); context.getString(R.string.done) }
                            }),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TimeoutPicker(
                    label = stringResource(R.string.saver_screen_off),
                    currentMs = s.screenOffTimeoutMs,
                    onPick = { ms -> run { tools.setScreenOffTimeout(ms); context.getString(R.string.done) } },
                )
                TimeoutPicker(
                    label = stringResource(R.string.saver_sleep),
                    currentMs = s.sleepTimeoutMs,
                    onPick = { ms -> run { tools.setSleepTimeout(ms); context.getString(R.string.done) } },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        op.busy = true; op.failed = false; op.status = null
                        scope.launch {
                            runCatching { tools.startScreensaverNow() }
                                .onSuccess { dreaming ->
                                    op.status = context.getString(
                                        if (dreaming) R.string.saver_started else R.string.saver_start_sent,
                                    )
                                }
                                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
                            op.busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) { Text(stringResource(R.string.saver_start_now)) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun TimeoutPicker(label: String, currentMs: Long, onPick: (Long) -> Unit) {
    val choices = if (currentMs in TIMEOUT_CHOICES_MS) TIMEOUT_CHOICES_MS
        else (TIMEOUT_CHOICES_MS + currentMs).sorted()
    Text(label, Modifier.padding(start = 20.dp, top = 10.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEach { ms ->
            val text = when {
                ms == -1L -> stringResource(R.string.timeout_never)
                ms == 3_600_000L -> stringResource(R.string.timeout_hour)
                ms > 0 -> stringResource(R.string.timeout_min, (ms / 60_000).toInt())
                else -> stringResource(R.string.timeout_min, 0)
            }
            if (ms == currentMs) Button(onClick = {}) {
                Text(text, maxLines = 1, softWrap = false)
            } else OutlinedButton(onClick = { onPick(ms) }) {
                Text(text, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ---------------- DNS switcher (أ-3) ----------------

@Composable
fun DnsScreen(tools: ToolsController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { TweakOp() }
    var mode by remember { mutableStateOf<DnsMode?>(null) }
    var host by remember { mutableStateOf("") }

    fun load() {
        op.busy = true; op.failed = false
        scope.launch {
            runCatching { tools.dnsState() }
                .onSuccess { (m, h) -> mode = m; if (h.isNotEmpty()) host = h }
                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
            op.busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    TweakScreen(R.string.dns_title, tools, onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            TweakStatus(op)
            val m = mode
            if (m != null) {
                listOf(
                    DnsMode.OFF to R.string.dns_off,
                    DnsMode.AUTO to R.string.dns_auto,
                    DnsMode.HOSTNAME to R.string.dns_hostname,
                ).forEach { (option, label) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = m == option, onCheckedChange = { if (it) mode = option })
                    }
                }
                if (m == DnsMode.HOSTNAME) {
                    OutlinedTextField(
                        host, { host = it },
                        label = { Text(stringResource(R.string.dns_host_hint)) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        singleLine = true, shape = RoundedCornerShape(20.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (m == DnsMode.HOSTNAME && !isValidDnsHost(host)) {
                            op.status = context.getString(R.string.dns_host_invalid); op.failed = true
                            return@Button
                        }
                        op.busy = true; op.failed = false; op.status = null
                        scope.launch {
                            runCatching { tools.setDns(m, host) }
                                .onSuccess { op.status = context.getString(R.string.dns_done); load() }
                                .onFailure {
                                    op.status = if (it.message?.contains("refused") == true)
                                        context.getString(R.string.dns_failed) else friendlyFailure(context, it)
                                    op.failed = true
                                }
                            op.busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) { Text(stringResource(R.string.save)) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------- Process monitor (أ-4) ----------------

@Composable
fun ProcessesScreen(tools: ToolsController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { TweakOp() }
    var processes by remember { mutableStateOf<List<TvProcess>?>(null) }
    var confirmStop by remember { mutableStateOf<TvProcess?>(null) }

    fun load() {
        op.busy = true; op.failed = false
        scope.launch {
            runCatching { tools.processes() }
                .onSuccess { processes = it }
                .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
            op.busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    TweakScreen(R.string.proc_title, tools, onBack) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TweakStatus(op) }
                IconButton(onClick = { load() }) {
                    Icon(CytIcons.Refresh, contentDescription = stringResource(R.string.remote_refresh))
                }
            }
            val list = processes
            when {
                list == null -> Unit
                list.isEmpty() -> Text(stringResource(R.string.proc_empty), Modifier.padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    items(list, key = { it.pid }) { proc ->
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(proc.name, style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                    Text(
                                        listOf(
                                            "PID ${proc.pid}",
                                            proc.user,
                                            if (proc.cpuPercent != null && proc.memPercent != null) {
                                                context.getString(
                                                    R.string.proc_cpu_mem,
                                                    "%.1f".format(proc.cpuPercent),
                                                    "%.1f".format(proc.memPercent),
                                                )
                                            } else "",
                                        ).filter { it.isNotBlank() }.joinToString(" · "),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (proc.isPackage && !isCriticalPackage(proc.name)) {
                                    OutlinedButton(onClick = { confirmStop = proc }) {
                                        Text(stringResource(R.string.proc_force_stop))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    confirmStop?.let { proc ->
        TweakConfirm(
            stringResource(R.string.confirm_force_stop, proc.name),
            onDismiss = { confirmStop = null },
            onConfirm = {
                op.busy = true; op.failed = false
                scope.launch {
                    runCatching { tools.forceStop(proc.name) }
                        .onSuccess { op.status = context.getString(R.string.done); load() }
                        .onFailure { op.status = friendlyFailure(context, it); op.failed = true }
                    op.busy = false
                }
            },
        )
    }
}
