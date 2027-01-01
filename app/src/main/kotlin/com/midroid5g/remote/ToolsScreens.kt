package com.midroid5g.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Shared small state for one tools screen: busy flag plus a status line. */
private class OpState {
    var busy by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    var progress by mutableStateOf<Float?>(null)
}

@Composable
private fun ScreenTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun StatusLine(op: OpState) {
    if (op.busy) Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.working), Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    op.progress?.let { LinearProgressIndicator(progress = { it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp)) }
    op.status?.let {
        Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ConfirmDialog(text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.confirm_title)) },
        text = { Text(text) },
        confirmButton = { Button(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun saveBytes(context: Context, uri: Uri, bytes: ByteArray) {
    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
}

// ---------------- Tools ----------------

@Composable
fun ToolsScreen(tools: ToolsController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { OpState() }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var shot by remember { mutableStateOf<ByteArray?>(null) }
    val recording by tools.recording.collectAsState()
    val recordElapsed by tools.recordingElapsedSec.collectAsState()
    var pendingSave by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    var route by remember { mutableStateOf("main") }
    var showRotate by remember { mutableStateOf(false) }
    var showPower by remember { mutableStateOf(false) }
    var showInstallOptions by remember { mutableStateOf(false) }
    var installOptions by remember { mutableStateOf(InstallOptions()) }
    var showRecordOptions by remember { mutableStateOf(false) }
    var recordPreset by remember { mutableStateOf(RecordPreset.ORIGINAL) }
    var summary by remember { mutableStateOf<TweaksSummary?>(null) }
    val remoteState by tools.remoteState.collectAsState()

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = pendingSave; pendingSave = null
        if (uri != null && pending != null) scope.launch {
            runCatching { saveBytes(context, uri, pending.second) }
                .onSuccess { op.status = context.getString(R.string.saved) }
                .onFailure { op.status = friendlyFailure(context, it) }
        }
    }

    fun run(block: suspend () -> String) {
        if (op.busy) return
        op.busy = true; op.status = null; op.progress = null
        scope.launch {
            runCatching { block() }
                .onSuccess { op.status = it }
                .onFailure { op.status = friendlyFailure(context, it) }
            op.busy = false; op.progress = null
        }
    }

    // Live descriptions for the System & Tweaks rows, read when the tab opens connected.
    LaunchedEffect(remoteState.connection) {
        if (remoteState.connection == tv.cleanyour.core.flows.RemoteConnection.Connected) {
            runCatching {
                val apps = runCatching { tools.listApps() }.getOrDefault(emptyList())
                tools.tweaksSummary(apps.associate { it.pkg to it.label })
            }.onSuccess { summary = it }
        }
    }

    when (route) {
        "files" -> { FilesScreen(tools, onBack = { route = "main" }); return }
        "launcher" -> { LauncherScreen(tools, onBack = { route = "main" }); return }
        "saver" -> { ScreensaverScreen(tools, onBack = { route = "main" }); return }
        "dns" -> { DnsScreen(tools, onBack = { route = "main" }); return }
        "proc" -> { ProcessesScreen(tools, onBack = { route = "main" }); return }
    }

    val installLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val (file, _) = tools.copyPicked(uri)
            tools.installApk(file) { sent, total -> op.progress = if (total > 0) sent.toFloat() / total else null }
            context.getString(R.string.install_done)
        }
    }
    val advancedInstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val (file, _) = tools.copyPicked(uri)
            tools.installApkAdvanced(file, installOptions) { sent, total ->
                op.progress = if (total > 0) sent.toFloat() / total else null
            }
            context.getString(R.string.install_done)
        }
    }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val (file, name) = tools.copyPicked(uri)
            tools.uploadToDownloads(file, name) { sent, total -> op.progress = if (total > 0) sent.toFloat() / total else null }
            context.getString(R.string.upload_done)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle(stringResource(R.string.tools_title))
        Text(stringResource(R.string.tools_hint), Modifier.padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        DisconnectedBanner(tools)
        StatusLine(op)
        if (recording) {
            Text(
                stringResource(R.string.recording_elapsed, formatElapsed(recordElapsed.coerceAtMost(180))),
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(12.dp))

        // ---- Quick actions (ز) ----
        Text(stringResource(R.string.quick_title), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickTile(CytIcons.Camera, stringResource(R.string.tool_screenshot), Modifier.weight(1f)) {
                run { shot = tools.screenshot(); context.getString(R.string.done) }
            }
            QuickTile(
                CytIcons.Record,
                stringResource(if (recording) R.string.tool_record_stop else R.string.tool_record),
                Modifier.weight(1f),
            ) {
                if (recording) run {
                    val bytes = tools.stopRecording()
                    pendingSave = "mi5g-record.mp4" to bytes
                    saveLauncher.launch("mi5g-record.mp4")
                    context.getString(R.string.done)
                } else showRecordOptions = true
            }
            QuickTile(CytIcons.Moon, stringResource(R.string.quick_screensaver), Modifier.weight(1f)) {
                run {
                    if (tools.startScreensaverNow()) context.getString(R.string.saver_started)
                    else context.getString(R.string.saver_start_sent)
                }
            }
            QuickTile(CytIcons.Broom, stringResource(R.string.tool_clear_cache), Modifier.weight(1f)) {
                confirm = context.getString(R.string.confirm_clear_cache) to {
                    run { tools.clearCaches(); context.getString(R.string.cache_cleared) }
                }
            }
            QuickTile(CytIcons.Power, stringResource(R.string.power_title), Modifier.weight(1f)) {
                showPower = true
            }
        }

        // ---- Install APK card (ز + هـ) ----
        ToolCard(
            icon = CytIcons.Download,
            title = stringResource(R.string.tool_install),
            desc = stringResource(R.string.install_card_desc),
        ) {
            Button(onClick = { installLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.tool_install))
            }
            OutlinedButton(onClick = { showInstallOptions = true }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.install_advanced))
            }
        }

        // ---- Files card (ز) ----
        ToolCard(
            icon = CytIcons.Folder,
            title = stringResource(R.string.tool_files),
            desc = stringResource(R.string.files_card_desc),
        ) {
            OutlinedButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.tool_upload))
            }
            Button(onClick = { route = "files" }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.files_browse))
            }
        }

        // ---- System & Tweaks (أ) ----
        Text(stringResource(R.string.tweaks_title), Modifier.padding(start = 20.dp, top = 14.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val sum = summary
        TweakListRow(CytIcons.Home, stringResource(R.string.tweak_launcher),
            sum?.homeLabel ?: stringResource(R.string.tweak_value_loading)) { route = "launcher" }
        TweakListRow(CytIcons.Moon, stringResource(R.string.tweak_screensaver),
            sum?.screensaver?.currentComponent?.let { componentShort(it) }
                ?: stringResource(R.string.tweak_value_loading)) { route = "saver" }
        TweakListRow(CytIcons.Globe, stringResource(R.string.tweak_dns),
            when (sum?.dnsMode) {
                DnsMode.OFF -> stringResource(R.string.dns_current_off)
                DnsMode.AUTO -> stringResource(R.string.dns_current_auto)
                DnsMode.HOSTNAME -> sum?.dnsHost?.ifBlank { stringResource(R.string.tweak_value_loading) }
                    ?: stringResource(R.string.tweak_value_loading)
                null -> stringResource(R.string.tweak_value_loading)
            }) { route = "dns" }
        TweakListRow(CytIcons.Activity, stringResource(R.string.tweak_processes), null) { route = "proc" }
        TweakListRow(CytIcons.Monitor, stringResource(R.string.tweak_channels),
            stringResource(R.string.tweak_channels_desc)) {
            run {
                if (tools.openChannelsSettings()) context.getString(R.string.channels_opened)
                else context.getString(R.string.channels_unavailable)
            }
        }
        TweakListRow(CytIcons.Rotate, stringResource(R.string.tool_rotate), null) { showRotate = true }
        Spacer(Modifier.height(20.dp))
    }

    confirm?.let { (text, action) -> ConfirmDialog(text, onDismiss = { confirm = null }, onConfirm = action) }

    if (showPower) {
        AlertDialog(
            onDismissRequest = { showPower = false },
            title = { Text(stringResource(R.string.power_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showPower = false; run { tools.sleepTv(); context.getString(R.string.done) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.power_sleep)) }
                    OutlinedButton(
                        onClick = {
                            showPower = false
                            confirm = context.getString(R.string.confirm_reboot) to {
                                run { tools.reboot(); context.getString(R.string.done) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.tool_reboot)) }
                    OutlinedButton(
                        onClick = {
                            showPower = false
                            confirm = context.getString(R.string.confirm_power_off) to {
                                run { tools.powerOff(); context.getString(R.string.done) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.tool_power_off)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPower = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showInstallOptions) {
        AlertDialog(
            onDismissRequest = { showInstallOptions = false },
            title = { Text(stringResource(R.string.install_options_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OptionSwitch(stringResource(R.string.install_opt_replace), installOptions.replace) {
                        installOptions = installOptions.copy(replace = it)
                    }
                    OptionSwitch(stringResource(R.string.install_opt_downgrade), installOptions.allowDowngrade) {
                        installOptions = installOptions.copy(allowDowngrade = it)
                    }
                    OptionSwitch(stringResource(R.string.install_opt_grant), installOptions.grantAll) {
                        installOptions = installOptions.copy(grantAll = it)
                    }
                    Text(stringResource(R.string.install_opt_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showInstallOptions = false
                    advancedInstallLauncher.launch(arrayOf("*/*"))
                }) { Text(stringResource(R.string.tool_install)) }
            },
            dismissButton = {
                TextButton(onClick = { showInstallOptions = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showRecordOptions) {
        AlertDialog(
            onDismissRequest = { showRecordOptions = false },
            title = { Text(stringResource(R.string.record_options_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        RecordPreset.ORIGINAL to R.string.record_res_original,
                        RecordPreset.P1080 to R.string.record_res_1080,
                        RecordPreset.P720 to R.string.record_res_720,
                    ).forEach { (preset, label) ->
                        if (preset == recordPreset) {
                            Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text(stringResource(label)) }
                        } else {
                            OutlinedButton(onClick = { recordPreset = preset }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(label))
                            }
                        }
                    }
                    Text(stringResource(R.string.record_cap_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showRecordOptions = false
                    run { tools.startRecording(recordPreset); context.getString(R.string.recording_now) }
                }) { Text(stringResource(R.string.record_start)) }
            },
            dismissButton = {
                TextButton(onClick = { showRecordOptions = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showRotate) {
        AlertDialog(
            onDismissRequest = { showRotate = false },
            title = { Text(stringResource(R.string.rotate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.rotate_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(
                        TvRotation.Landscape to R.string.rotate_landscape,
                        TvRotation.Portrait to R.string.rotate_portrait,
                        TvRotation.Inverted to R.string.rotate_inverted,
                        TvRotation.Natural to R.string.rotate_natural,
                    ).forEach { (rotation, label) ->
                        OutlinedButton(
                            onClick = {
                                showRotate = false
                                run { tools.setRotation(rotation); context.getString(R.string.rotate_done) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(label)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRotate = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    shot?.let { bytes ->
        val bitmap: ImageBitmap? = remember(bytes) {
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { shot = null },
            title = { Text(stringResource(R.string.screenshot_title)) },
            text = {
                if (bitmap != null) Image(bitmap, contentDescription = null, Modifier.fillMaxWidth())
                else Text(formatBytes(bytes.size.toLong()))
            },
            confirmButton = {
                Button(onClick = {
                    val dir = File(context.cacheDir, "shots").apply { mkdirs() }
                    val file = File(dir, "mi5g-shot.png").apply { writeBytes(bytes) }
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        pendingSave = "mi5g-shot.png" to bytes
                        saveLauncher.launch("mi5g-shot.png")
                    }) { Text(stringResource(R.string.save)) }
                    TextButton(onClick = { shot = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun ToolCard(
    icon: ImageVector,
    title: String,
    desc: String,
    buttons: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
        }
    }
}

@Composable
private fun TweakListRow(icon: ImageVector, title: String, desc: String?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (desc != null) Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(CytIcons.Chevron, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OptionSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------------- Files ----------------

@Composable
fun FilesScreen(tools: ToolsController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { OpState() }
    var dir by remember { mutableStateOf("/sdcard") }
    var roots by remember { mutableStateOf<List<String>>(listOf("/sdcard")) }
    var files by remember { mutableStateOf<List<TvFile>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf<TvFile?>(null) }
    var confirmDeleteSelected by remember { mutableStateOf(false) }
    var renameFor by remember { mutableStateOf<TvFile?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var showNewFolder by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<Pair<TvFile, Boolean>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingSave by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = pendingSave; pendingSave = null
        if (uri != null && pending != null) scope.launch {
            runCatching { saveBytes(context, uri, pending.second) }
                .onSuccess { op.status = context.getString(R.string.saved) }
                .onFailure { op.status = friendlyFailure(context, it) }
        }
    }
    fun load() {
        op.busy = true
        scope.launch {
            runCatching { tools.listFiles(dir) }
                .onSuccess { files = it }
                .onFailure { op.status = friendlyFailure(context, it) }
            op.busy = false
        }
    }
    val uploadHereLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            op.busy = true
            scope.launch {
                runCatching {
                    val (file, name) = tools.copyPicked(uri)
                    tools.uploadTo(file, name, dir) { sent, total ->
                        op.progress = if (total > 0) sent.toFloat() / total else null
                    }
                }.onSuccess { op.status = context.getString(R.string.upload_done); load() }
                    .onFailure { op.status = friendlyFailure(context, it) }
                op.busy = false; op.progress = null
            }
        }
    }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val chosen = files.filter { it.path in selected && !it.isDir }
        if (uri != null && chosen.isNotEmpty()) {
            op.busy = true
            scope.launch {
                var ok = 0
                for (file in chosen) {
                    runCatching {
                        val bytes = tools.downloadRemote(file.path)
                        writeToTree(context, uri, file.name, bytes)
                    }.onSuccess { ok++ }
                }
                op.status = if (ok == chosen.size) context.getString(R.string.saved)
                    else context.getString(R.string.err_generic)
                selecting = false; selected = emptySet()
                op.busy = false
            }
        }
    }

    LaunchedEffect(dir) { load() }
    LaunchedEffect(Unit) {
        runCatching { tools.storageRoots() }.onSuccess { roots = it }
    }

    fun parentOf(path: String): String {
        val parent = path.substringBeforeLast('/').ifBlank { "/" }
        return if (parent == "/" || parent == "/storage") "/sdcard" else parent
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(CytIcons.Back, contentDescription = stringResource(R.string.remote_back)) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.files_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(dir, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (dir !in roots) TextButton(onClick = { dir = parentOf(dir) }) {
                Text(stringResource(R.string.files_up))
            }
            TextButton(onClick = {
                selecting = !selecting
                if (!selecting) selected = emptySet()
            }) { Text(stringResource(if (selecting) R.string.apps_select_done else R.string.apps_select)) }
            IconButton(onClick = { load() }) { Icon(CytIcons.Refresh, contentDescription = stringResource(R.string.remote_refresh)) }
        }
        DisconnectedBanner(tools)
        // Storage roots: internal storage plus mounted USB volumes.
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            roots.forEach { root ->
                val active = dir == root || dir.startsWith("$root/")
                val label = if (root == "/sdcard") stringResource(R.string.files_root_internal)
                    else root.substringAfterLast('/')
                if (active) Button(onClick = {}) { Text(label, maxLines = 1, softWrap = false) }
                else OutlinedButton(onClick = { dir = root }) { Text(label, maxLines = 1, softWrap = false) }
            }
            IconButton(onClick = { nameInput = ""; showNewFolder = true }) {
                Icon(CytIcons.FolderPlus, contentDescription = stringResource(R.string.files_new_folder))
            }
            IconButton(onClick = { uploadHereLauncher.launch(arrayOf("*/*")) }) {
                Icon(CytIcons.Upload, contentDescription = stringResource(R.string.files_upload_here))
            }
        }
        pendingMove?.let { (file, copy) ->
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.files_pick_destination) + " " + file.name,
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = {
                            val dest = dir
                            pendingMove = null
                            op.busy = true
                            scope.launch {
                                runCatching { tools.moveOrCopyFile(file.path, dest, copy) }
                                    .onSuccess { op.status = context.getString(R.string.done); load() }
                                    .onFailure { op.status = friendlyFailure(context, it) }
                                op.busy = false
                            }
                        },
                        enabled = dir != file.path.substringBeforeLast('/'),
                    ) { Text(stringResource(if (copy) R.string.files_copy_here else R.string.files_move_here)) }
                    TextButton(onClick = { pendingMove = null }) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.apps_selected_count, selected.size),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { selected = files.map { it.path }.toSet() }) {
                    Text(stringResource(R.string.apps_select_all))
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = { treeLauncher.launch(null) },
                    enabled = selected.isNotEmpty() && !op.busy,
                ) { Text(stringResource(R.string.files_download_selected)) }
                OutlinedButton(
                    onClick = { confirmDeleteSelected = true },
                    enabled = selected.isNotEmpty() && !op.busy,
                ) { Text(stringResource(R.string.files_delete)) }
            }
        }
        StatusLine(op)
        if (files.isEmpty() && !op.busy) {
            Text(stringResource(R.string.files_empty), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            items(files, key = { it.path }) { file ->
                var menu by remember { mutableStateOf(false) }
                Card(
                    onClick = {
                        if (selecting) {
                            selected = if (file.path in selected) selected - file.path else selected + file.path
                        } else if (file.isDir) dir = file.path else menu = true
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            Checkbox(
                                checked = file.path in selected,
                                onCheckedChange = { want ->
                                    selected = if (want) selected + file.path else selected - file.path
                                },
                            )
                        }
                        Icon(if (file.isDir) CytIcons.Folder else CytIcons.File, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge)
                            if (!file.isDir) Text(formatBytes(file.sizeBytes),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        if (file.isDir) Icon(CytIcons.Chevron, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!selecting) Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(CytIcons.More, contentDescription = stringResource(R.string.remote_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (!file.isDir) DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_download)) },
                                    onClick = {
                                        menu = false; op.busy = true
                                        scope.launch {
                                            runCatching { tools.downloadRemote(file.path) }
                                                .onSuccess { pendingSave = file.name to it; saveLauncher.launch(file.name) }
                                                .onFailure { op.status = friendlyFailure(context, it) }
                                            op.busy = false
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_rename)) },
                                    onClick = { menu = false; nameInput = file.name; renameFor = file },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_move)) },
                                    onClick = { menu = false; pendingMove = file to false },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_copy)) },
                                    onClick = { menu = false; pendingMove = file to true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_delete)) },
                                    onClick = { menu = false; confirmDelete = file },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    confirmDelete?.let { file ->
        ConfirmDialog(stringResource(R.string.confirm_delete_file, file.name),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                op.busy = true
                scope.launch {
                    runCatching { tools.deleteRemote(file.path) }
                        .onSuccess { op.status = context.getString(R.string.deleted); load() }
                        .onFailure { op.status = friendlyFailure(context, it) }
                    op.busy = false
                }
            })
    }
    if (confirmDeleteSelected) {
        ConfirmDialog(stringResource(R.string.confirm_delete_selected, selected.size),
            onDismiss = { confirmDeleteSelected = false },
            onConfirm = {
                val chosen = files.filter { it.path in selected }
                op.busy = true
                scope.launch {
                    var failed = false
                    for (file in chosen) {
                        runCatching { tools.deleteRemote(file.path) }.onFailure { failed = true }
                    }
                    op.status = if (failed) context.getString(R.string.err_generic)
                        else context.getString(R.string.deleted)
                    selecting = false; selected = emptySet()
                    load()
                    op.busy = false
                }
            })
    }
    if (showNewFolder) {
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = { Text(stringResource(R.string.files_new_folder)) },
            text = {
                OutlinedTextField(
                    nameInput, { nameInput = it },
                    label = { Text(stringResource(R.string.files_folder_name)) },
                    singleLine = true, shape = RoundedCornerShape(20.dp),
                )
            },
            confirmButton = {
                Button(onClick = {
                    showNewFolder = false
                    if (!isSafeSegment(nameInput)) {
                        op.status = context.getString(R.string.files_name_invalid)
                        return@Button
                    }
                    op.busy = true
                    scope.launch {
                        runCatching { tools.createFolder(dir, nameInput) }
                            .onSuccess { op.status = context.getString(R.string.done); load() }
                            .onFailure { op.status = friendlyFailure(context, it) }
                        op.busy = false
                    }
                }) { Text(stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolder = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    renameFor?.let { file ->
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text(stringResource(R.string.files_rename)) },
            text = {
                OutlinedTextField(
                    nameInput, { nameInput = it },
                    label = { Text(stringResource(R.string.files_new_name)) },
                    singleLine = true, shape = RoundedCornerShape(20.dp),
                )
            },
            confirmButton = {
                Button(onClick = {
                    renameFor = null
                    if (!isSafeSegment(nameInput)) {
                        op.status = context.getString(R.string.files_name_invalid)
                        return@Button
                    }
                    op.busy = true
                    scope.launch {
                        runCatching { tools.renameFile(file.path, nameInput) }
                            .onSuccess { op.status = context.getString(R.string.done); load() }
                            .onFailure { op.status = friendlyFailure(context, it) }
                        op.busy = false
                    }
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { renameFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Write one downloaded file into a user-picked folder (SAF tree), without extra libraries. */
private fun writeToTree(context: Context, treeUri: Uri, name: String, bytes: ByteArray) {
    val treeDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
    val parentUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
    val docUri = android.provider.DocumentsContract.createDocument(
        context.contentResolver, parentUri, "application/octet-stream", name,
    ) ?: throw IllegalStateException("cannot create file")
    context.contentResolver.openOutputStream(docUri)?.use { it.write(bytes) }
        ?: throw IllegalStateException("cannot write file")
}

// ---------------- Apps ----------------

@Composable
fun AppsScreen(tools: ToolsController, remote: RemoteController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val op = remember { OpState() }
    val meta = remember { AppMetaCache(context.applicationContext) }
    var apps by remember { mutableStateOf<List<TvApp>>(emptyList()) }
    var enriching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sortBySize by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var permsFor by remember { mutableStateOf<TvApp?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchResult by remember { mutableStateOf<BatchResult?>(null) }
    var pendingSave by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = pendingSave; pendingSave = null
        if (uri != null && pending != null) scope.launch {
            runCatching { saveBytes(context, uri, pending.second) }
                .onSuccess { op.status = context.getString(R.string.saved) }
                .onFailure { op.status = friendlyFailure(context, it) }
        }
    }

    fun load() {
        op.busy = true
        scope.launch {
            runCatching { tools.listApps() }
                .onSuccess { list ->
                    apps = list
                    enriching = true
                    runCatching { meta.enrich(list, tools) { apps = it } }
                    enriching = false
                }
                .onFailure { op.status = friendlyFailure(context, it) }
            op.busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    fun run(reload: Boolean = false, block: suspend () -> String) {
        op.busy = true; op.status = null
        scope.launch {
            runCatching { block() }
                .onSuccess { op.status = it; if (reload) load() }
                .onFailure { op.status = friendlyFailure(context, it) }
            op.busy = false
        }
    }

    fun runBatch(action: BatchAction) {
        val chosen = apps.filter { it.pkg in selected }
        if (chosen.isEmpty()) return
        val names = chosen.take(8).joinToString("، ") { it.label } +
            if (chosen.size > 8) "…" else ""
        confirm = (context.getString(R.string.confirm_batch, chosen.size) + "\n" + names) to {
            op.busy = true; op.status = null
            scope.launch {
                runCatching { tools.batch(chosen, action) }
                    .onSuccess {
                        batchResult = it
                        selected = emptySet()
                        selecting = false
                        load()
                    }
                    .onFailure { op.status = friendlyFailure(context, it) }
                op.busy = false
            }
        }
    }

    val shown = apps.filter {
        query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)
    }.let { if (sortBySize) it.sortedByDescending { a -> a.sizeBytes } else it.sortedBy { a -> a.label.lowercase() } }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.apps_title))
        OutlinedTextField(
            query, { query = it },
            label = { Text(stringResource(R.string.apps_search)) },
            leadingIcon = { Icon(CytIcons.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true,
            shape = RoundedCornerShape(20.dp),
        )
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { sortBySize = !sortBySize }) {
                Text(stringResource(if (sortBySize) R.string.apps_sort_name else R.string.apps_sort_size))
            }
            TextButton(onClick = {
                selecting = !selecting
                if (!selecting) selected = emptySet()
            }) {
                Text(stringResource(if (selecting) R.string.apps_select_done else R.string.apps_select))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { load() }) { Icon(CytIcons.Refresh, contentDescription = stringResource(R.string.remote_refresh)) }
        }
        if (enriching) {
            Text(stringResource(R.string.apps_loading_names),
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.apps_selected_count, selected.size),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { selected = shown.map { it.pkg }.toSet() }) {
                    Text(stringResource(R.string.apps_select_all))
                }
                Spacer(Modifier.weight(1f))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { runBatch(BatchAction.Freeze) },
                    enabled = selected.isNotEmpty() && !op.busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.batch_freeze))
                }
                OutlinedButton(onClick = { runBatch(BatchAction.Unfreeze) },
                    enabled = selected.isNotEmpty() && !op.busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.batch_unfreeze))
                }
                OutlinedButton(onClick = { runBatch(BatchAction.ClearCache) },
                    enabled = selected.isNotEmpty() && !op.busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.batch_clear_cache))
                }
            }
        }
        StatusLine(op)
        if (shown.isEmpty() && !op.busy) {
            Text(stringResource(R.string.apps_empty), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            items(shown, key = { it.pkg }) { app ->
                var menu by remember { mutableStateOf(false) }
                val critical = isCriticalPackage(app.pkg)
                val icon: ImageBitmap? = remember(app.pkg, app.label) {
                    val f = meta.iconFile(app.pkg)
                    if (f.exists()) runCatching {
                        BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
                    }.getOrNull() else null
                }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            Checkbox(
                                checked = app.pkg in selected,
                                onCheckedChange = { want ->
                                    selected = if (want) selected + app.pkg else selected - app.pkg
                                },
                            )
                        }
                        if (icon != null) {
                            Image(icon, contentDescription = null, Modifier.size(40.dp))
                        } else {
                            Box(
                                Modifier.size(40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    app.label.trim().firstOrNull()?.uppercase() ?: "?",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Column(
                            Modifier.weight(1f).padding(horizontal = 12.dp).clickable {
                                if (selecting) {
                                    selected = if (app.pkg in selected) selected - app.pkg else selected + app.pkg
                                } else {
                                    run { tools.launchApp(app.pkg); context.getString(R.string.done) }
                                }
                            },
                        ) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                app.pkg + " · " + formatBytes(app.sizeBytes) +
                                    (if (app.system) " · " + stringResource(R.string.apps_system) else "") +
                                    (if (!app.enabled) " · " + stringResource(R.string.apps_disabled) else "") +
                                    (if (critical) " · " + stringResource(R.string.app_protected) else ""),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (!selecting) Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(CytIcons.More, contentDescription = stringResource(R.string.remote_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.app_launch)) },
                                    onClick = { menu = false; run { tools.launchApp(app.pkg); context.getString(R.string.done) } })
                                DropdownMenuItem(text = { Text(stringResource(R.string.app_download_apk)) },
                                    onClick = {
                                        menu = false
                                        run {
                                            val bytes = tools.downloadApk(app)
                                            pendingSave = stagingName(app.pkg) + ".apk" to bytes
                                            saveLauncher.launch(stagingName(app.pkg) + ".apk")
                                            context.getString(R.string.done)
                                        }
                                    })
                                DropdownMenuItem(text = { Text(stringResource(R.string.app_force_stop)) },
                                    onClick = { menu = false; run { tools.forceStop(app.pkg); context.getString(R.string.done) } })
                                DropdownMenuItem(text = { Text(stringResource(R.string.app_permissions)) },
                                    onClick = { menu = false; permsFor = app })
                                if (app.enabled) DropdownMenuItem(
                                    text = { Text(stringResource(R.string.app_disable)) },
                                    enabled = !critical,
                                    onClick = {
                                        menu = false
                                        confirm = context.getString(R.string.confirm_disable, app.label) to {
                                            run(reload = true) { tools.setEnabled(app, false); context.getString(R.string.done) }
                                        }
                                    },
                                ) else DropdownMenuItem(
                                    text = { Text(stringResource(R.string.app_enable)) },
                                    onClick = { menu = false; run(reload = true) { tools.setEnabled(app, true); context.getString(R.string.done) } },
                                )
                                DropdownMenuItem(text = { Text(stringResource(R.string.app_clear_data)) },
                                    onClick = {
                                        menu = false
                                        confirm = context.getString(R.string.confirm_clear_data, app.label) to {
                                            run { tools.clearData(app.pkg); context.getString(R.string.done) }
                                        }
                                    })
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.app_uninstall)) },
                                    enabled = !app.system && !critical,
                                    onClick = {
                                        menu = false
                                        confirm = context.getString(R.string.confirm_uninstall, app.label) to {
                                            run(reload = true) { tools.uninstallApp(app); context.getString(R.string.done) }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { (text, action) -> ConfirmDialog(text, onDismiss = { confirm = null }, onConfirm = action) }
    permsFor?.let { app -> PermissionsDialog(tools, app, onDismiss = { permsFor = null }) }
    batchResult?.let { result ->
        AlertDialog(
            onDismissRequest = { batchResult = null },
            title = { Text(stringResource(R.string.confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.batch_result,
                        result.done.size, result.skipped.size, result.failed.size))
                    if (result.skipped.isNotEmpty()) {
                        Text(stringResource(R.string.batch_skipped_names, result.skipped.joinToString("، ")),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (result.failed.isNotEmpty()) {
                        Text(stringResource(R.string.batch_failed_names, result.failed.joinToString("، ")),
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { batchResult = null }) { Text(stringResource(R.string.ok)) }
            },
        )
    }
}


@Composable
private fun PermissionsDialog(tools: ToolsController, app: TvApp, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var perms by remember { mutableStateOf<List<Pair<String, Boolean>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(app.pkg) {
        runCatching { tools.permissions(app.pkg) }
            .onSuccess { perms = it }
            .onFailure { error = friendlyFailure(context, it) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.permissions_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(app.label, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.permissions_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                when {
                    error != null -> Text(error ?: "")
                    perms == null -> CircularProgressIndicator()
                    perms!!.isEmpty() -> Text(stringResource(R.string.permissions_empty))
                    else -> perms!!.forEach { (name, granted) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name.substringAfterLast('.'), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = granted, onCheckedChange = { want ->
                                scope.launch {
                                    runCatching { tools.setPermission(app.pkg, name, want) }
                                        .onSuccess { perms = perms!!.map { if (it.first == name) name to want else it } }
                                        .onFailure { error = friendlyFailure(context, it) }
                                }
                            })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

// ---------------- Shell ----------------

@Composable
fun ShellScreen(tools: ToolsController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val output by tools.shellOutput.collectAsState()
    val running by tools.shellRunning.collectAsState()
    var command by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(output) { scroll.animateScrollTo(scroll.maxValue) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        ScreenTitle(stringResource(R.string.shell_title))
        Card(
            Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Text(
                output.ifBlank { "$ " },
                Modifier.fillMaxSize().verticalScroll(scroll).padding(14.dp),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { tools.stopShell() }, enabled = running) { Text(stringResource(R.string.shell_stop)) }
            OutlinedButton(onClick = { tools.clearShell() }) { Text(stringResource(R.string.shell_clear)) }
            OutlinedButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("shell", output))
            }) { Text(stringResource(R.string.shell_copy)) }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                command, { command = it },
                label = { Text(stringResource(R.string.shell_hint)) },
                modifier = Modifier.weight(1f), singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
            Button(
                onClick = { tools.runShell(command, scope); command = "" },
                enabled = command.isNotBlank() && !running,
            ) { Text(stringResource(R.string.shell_run)) }
        }
        Spacer(Modifier.height(14.dp))
    }
}

// ---------------- Info ----------------

@Composable
fun InfoScreen(tools: ToolsController) {
    val context = LocalContext.current
    val op = remember { OpState() }
    var info by remember { mutableStateOf<DeviceInfo?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        while (true) {
            op.busy = info == null
            runCatching { tools.deviceInfo() }
                .onSuccess { info = it; op.status = null }
                .onFailure { op.status = friendlyFailure(context, it) }
            op.busy = false
            delay(5_000)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ScreenTitle(stringResource(R.string.info_title)) }
            IconButton(onClick = { refreshTick++ }, Modifier.padding(end = 12.dp)) {
                Icon(CytIcons.Refresh, contentDescription = stringResource(R.string.info_refresh))
            }
        }
        StatusLine(op)
        val i = info
        if (i != null) {
            val tiles = listOf(
                Triple(R.string.info_device, i.model.ifBlank { "—" }, null as Float?),
                Triple(R.string.info_android, i.android.ifBlank { "—" }, null),
                Triple(R.string.info_storage, "${formatBytes(i.storageUsed)} / ${formatBytes(i.storageTotal)}",
                    if (i.storageTotal > 0) i.storageUsed.toFloat() / i.storageTotal else null),
                Triple(R.string.info_ram, "${formatBytes(i.ramUsed)} / ${formatBytes(i.ramTotal)}",
                    if (i.ramTotal > 0) i.ramUsed.toFloat() / i.ramTotal else null),
                Triple(R.string.info_cpu, if (i.cpuPercent >= 0) "${i.cpuPercent}%" else "—",
                    if (i.cpuPercent >= 0) i.cpuPercent / 100f else null),
                Triple(R.string.info_uptime, formatUptime(i.uptimeSec), null),
            )
            tiles.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (label, value, fraction) ->
                        Card(
                            Modifier.weight(1f),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge)
                                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                if (fraction != null) LinearProgressIndicator(
                                    progress = { fraction.coerceIn(0f, 1f) },
                                    Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.info_network), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${stringResource(R.string.info_down)}: ${formatBytes(i.netDown)}")
                        Text("${stringResource(R.string.info_up)}: ${formatBytes(i.netUp)}")
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
