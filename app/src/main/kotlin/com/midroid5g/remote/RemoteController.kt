package com.midroid5g.remote

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import tv.cleanyour.adb.session.AdbSessionManager
import tv.cleanyour.adb.wire.AdbSigner
import tv.cleanyour.adb.wire.AuthToken
import tv.cleanyour.adb.wire.KeyBacking
import tv.cleanyour.android.platform.AndroidPairingTls
import tv.cleanyour.android.platform.KeystoreAdbSigner
import tv.cleanyour.android.platform.NsdDiscovery
import tv.cleanyour.android.platform.OwnAddresses
import tv.cleanyour.android.platform.PlainSocketFactory
import tv.cleanyour.core.discovery.DiscoveryEvent
import tv.cleanyour.core.discovery.DiscoverySource
import tv.cleanyour.core.discovery.FoundTv
import tv.cleanyour.core.flows.MouseMapper
import tv.cleanyour.core.flows.MousePoint
import tv.cleanyour.core.flows.MouseScreen
import tv.cleanyour.core.flows.RemoteApp
import tv.cleanyour.core.flows.RemoteButton
import tv.cleanyour.core.flows.RemoteConnection
import tv.cleanyour.core.flows.RemoteIntent
import tv.cleanyour.core.flows.RemoteState
import tv.cleanyour.core.flows.RemoteTvChoice
import tv.cleanyour.core.flows.keyFor
import tv.cleanyour.core.flows.sanitizeForTv
import tv.cleanyour.core.model.Endpoint
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.model.TvKeyEvent
import tv.cleanyour.core.ops.ShellRenderer
import tv.cleanyour.core.session.OpenResult
import tv.cleanyour.core.session.TvSession
import tv.mi5g.adb.pairing.PairingClient
import tv.mi5g.adb.pairing.PairingResult

data class SavedTv(val name: String, val host: String, val port: Int)

/** Saved TVs and favorites in plain preferences: the light app keeps no database. */
class TvStore(context: Context) {
    private val prefs = context.getSharedPreferences("mi5g-remote", Context.MODE_PRIVATE)
    fun load(): List<SavedTv> = prefs.getString("tvs", "").orEmpty().lineSequence()
        .mapNotNull { line ->
            val p = line.split("\t"); if (p.size == 3) p[2].toIntOrNull()?.let { SavedTv(p[0], p[1], it) } else null
        }.toList()
    fun save(tvs: List<SavedTv>) {
        prefs.edit().putString("tvs", tvs.joinToString("\n") { "${it.name}\t${it.host}\t${it.port}" }).apply()
    }
    fun favorites(host: String): Set<String> = prefs.getStringSet("fav:$host", emptySet()).orEmpty()
    fun saveFavorites(host: String, values: Set<String>) {
        prefs.edit().putStringSet("fav:$host", values).apply()
    }
    fun lastHost(): String? = prefs.getString("last", null)
    fun saveLast(host: String) { prefs.edit().putString("last", host).apply() }
}

/**
 * The remote controller extracted from Mi5G TV RemoteMachine: same intents, same shell lines,
 * same mouse queue with move coalescing. Session access is the copied ADB stack directly.
 * Text input is ASCII only here: Arabic through the TV clipboard needs the Mi5G TV prayer
 * module on the TV, which this light app does not install.
 */
class RemoteController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = TvStore(context)
    private val signer = DeferredSigner(scope) { KeystoreAdbSigner.create(context) }
    private val sessions = AdbSessionManager(PlainSocketFactory(), signer, tls = null, scope = scope)

    private val mutableTvs = MutableStateFlow(store.load())
    val tvs: StateFlow<List<SavedTv>> = mutableTvs.asStateFlow()
    private val mutableState = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = mutableState.asStateFlow()
    private val mutablePairing = MutableStateFlow<String?>(null)
    val pairingStatus: StateFlow<String?> = mutablePairing.asStateFlow()
    private val mutableDiscovered = MutableStateFlow<List<FoundTv>>(emptyList())
    val discovered: StateFlow<List<FoundTv>> = mutableDiscovered.asStateFlow()
    private val mutableSearching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = mutableSearching.asStateFlow()
    private var discoveryJob: Job? = null

    @Volatile private var current: SavedTv? = null
    @Volatile private var session: TvSession? = null

    fun addTv(tv: SavedTv) {
        val next = (mutableTvs.value.filterNot { it.host == tv.host && it.port == tv.port } + tv)
        mutableTvs.value = next; store.save(next)
    }

    fun removeTv(tv: SavedTv) {
        val next = mutableTvs.value.filterNot { it == tv }
        mutableTvs.value = next; store.save(next)
    }

    fun open(tv: SavedTv) {
        current = tv; store.saveLast(tv.host)
        mutableState.value = RemoteState(
            tvName = tv.name,
            favorites = store.favorites(tv.host),
            otherTvs = mutableTvs.value.filterNot { it == tv }.map { RemoteTvChoice(it.host, it.name) },
        )
        connect()
    }

    /** mDNS (Mi5G TV's NsdDiscovery) plus a port-5555 sweep of the phone's /24 subnet. */
    fun startDiscovery() {
        if (discoveryJob?.isActive == true) return
        mutableSearching.value = true
        val discovery = NsdDiscovery(context)
        val byHost = LinkedHashMap<String, FoundTv>()
        fun publish() {
            mutableDiscovered.value = synchronized(byHost) { byHost.values.toList() }.sortedWith(
                compareByDescending<FoundTv> { it.port5555Open == true }
                    .thenBy { it.friendlyName ?: it.model ?: it.host },
            )
        }
        discoveryJob = scope.launch {
            val mdns = launch {
                runCatching {
                    discovery.discover().collect { event ->
                        when (event) {
                            is DiscoveryEvent.Found -> { synchronized(byHost) { byHost[event.tv.host] = mergeFound(byHost[event.tv.host], event.tv) }; publish() }
                            is DiscoveryEvent.Updated -> { synchronized(byHost) { byHost[event.tv.host] = mergeFound(byHost[event.tv.host], event.tv) }; publish() }
                            is DiscoveryEvent.Lost -> { synchronized(byHost) { byHost.remove(event.host) }; publish() }
                            is DiscoveryEvent.NetworkState -> Unit
                        }
                    }
                }
            }
            // Sweep: TVs that never announce themselves still answer on 5555 when debugging is on.
            val own = OwnAddresses.current()
            val hosts = own.flatMap { subnetHosts(it) }.distinct().filterNot { it in own }
            val gate = Semaphore(32)
            coroutineScope {
                hosts.map { host ->
                    async {
                        gate.withPermit {
                            if (discovery.probe5555(host, 450)) {
                                val found = FoundTv(host, null, null, setOf(DiscoverySource.MANUAL), true, null, null, System.currentTimeMillis())
                                synchronized(byHost) { byHost[host] = mergeFound(byHost[host], found) }
                                publish()
                            }
                        }
                    }
                }.forEach { it.await() }
            }
            mutableSearching.value = false
            // Keep mDNS listening while the connect screen is open; a manual refresh restarts it.
            mdns.join()
        }
    }

    fun refreshDiscovery() {
        discoveryJob?.cancel(); discoveryJob = null
        mutableDiscovered.value = emptyList()
        startDiscovery()
    }

    fun lastTv(): SavedTv? = mutableTvs.value.firstOrNull { it.host == store.lastHost() } ?: mutableTvs.value.firstOrNull()

    /** Live ADB session for the tools screens; null until connected. */
    fun sessionOrNull(): TvSession? = session
    fun currentTv(): SavedTv? = current
    fun reconnect() = connect()

    private fun connect() {
        val tv = current ?: return
        scope.launch {
            mutableState.update { it.copy(connection = RemoteConnection.Connecting) }
            when (val r = sessions.open(Endpoint.PlainTcp(tv.host, tv.port), expected = null) { }) {
                is OpenResult.Ok -> {
                    session = r.session
                    mutableState.update { it.copy(connection = RemoteConnection.Connected, lastStatus = null) }
                }
                is OpenResult.Failed -> {
                    session = null
                    mutableState.update { it.copy(connection = RemoteConnection.NotConnected, lastStatus = r.error.toString()) }
                }
            }
        }
    }

    fun pair(host: String, port: Int, code: String) {
        scope.launch {
            mutablePairing.value = "pairing"
            val keyLine = signer.get().publicKeyLine
            val result = withContext(Dispatchers.IO) {
                runCatching { PairingClient(AndroidPairingTls(context)).pair(host, port, code, keyLine) }
                    .getOrElse { PairingResult.Protocol(it.message ?: "error") }
            }
            mutablePairing.value = when (result) {
                is PairingResult.Paired -> "paired"
                PairingResult.WrongCode -> "wrong-code"
                PairingResult.Unreachable -> "unreachable"
                is PairingResult.Protocol -> "error:${result.msg}"
            }
        }
    }

    private suspend fun run(line: ShellLine): Boolean {
        val s = session ?: run { connect(); return false }
        return runCatching { s.exec(line) }.onSuccess {
            mutableState.update { st -> st.copy(connection = RemoteConnection.Connected) }
        }.onFailure {
            mutableState.update { st -> st.copy(connection = RemoteConnection.NotConnected, lastStatus = it.message) }
        }.isSuccess
    }

    private fun runAsync(line: ShellLine) { scope.launch { run(line) } }

    // Mouse queue copied from RemoteMachine: moves coalesce to the latest position,
    // taps and drags are never dropped.
    private sealed interface MouseCommand {
        data class Move(val at: MousePoint) : MouseCommand
        data class Tap(val at: MousePoint) : MouseCommand
        data class Drag(val from: MousePoint, val to: MousePoint) : MouseCommand
        data class LongPress(val at: MousePoint) : MouseCommand
    }
    private val mouseQueue = ArrayDeque<MouseCommand>()
    private var mouseJob: Job? = null
    private var dragStart: MousePoint? = null
    private var displaySizeKnown = false

    private fun enqueueMouse(command: MouseCommand) {
        synchronized(mouseQueue) {
            if (command is MouseCommand.Move && mouseQueue.lastOrNull() is MouseCommand.Move) mouseQueue.removeLast()
            mouseQueue.addLast(command)
            if (mouseJob?.isActive == true) return
            mouseJob = scope.launch {
                while (true) {
                    val next = synchronized(mouseQueue) { mouseQueue.removeFirstOrNull() } ?: break
                    val line = when (next) {
                        is MouseCommand.Move -> ShellRenderer.mouseMoveLine(next.at.x, next.at.y)
                        is MouseCommand.Tap -> ShellRenderer.mouseTapLine(next.at.x, next.at.y)
                        is MouseCommand.Drag -> ShellRenderer.mouseDragLine(next.from.x, next.from.y, next.to.x, next.to.y, MouseMapper.dragDurationMs(next.from, next.to))
                        is MouseCommand.LongPress -> ShellRenderer.mouseLongPressLine(next.at.x, next.at.y)
                    }
                    run(line)
                }
                synchronized(mouseQueue) { mouseJob = null }
            }
        }
    }

    fun onIntent(intent: RemoteIntent) {
        val state = mutableState.value
        when (intent) {
            is RemoteIntent.Press -> runAsync(ShellRenderer.keyEventLine(keyFor(intent.button)))
            RemoteIntent.LongPressOk -> runAsync(ShellRenderer.keyLongPressLine(TvKeyEvent.DPAD_CENTER))
            RemoteIntent.Backspace -> runAsync(ShellRenderer.keyEventLine(keyFor(RemoteButton.BACKSPACE)))
            is RemoteIntent.SetMode -> mutableState.update { it.copy(mode = intent.mode) }
            is RemoteIntent.SelectTab -> {
                mutableState.update { it.copy(tab = intent.tab) }
                if (intent.tab.name == "Apps" && state.installedApps.isEmpty()) refreshApps()
            }
            is RemoteIntent.UpdateText -> mutableState.update {
                it.copy(textInput = intent.text.take(ShellRenderer.MAX_INPUT_TEXT_LEN), unicodeWarning = intent.text.any { c -> c.code > 127 })
            }
            RemoteIntent.SendText -> scope.launch {
                val plan = runCatching { sanitizeForTv(state.textInput) }.getOrNull() ?: return@launch
                mutableState.update { it.copy(unicodeWarning = plan.droppedNonAscii) }
                if (plan.latinToken != null && run(ShellRenderer.inputTextLine(state.textInput))) {
                    mutableState.update { it.copy(textInput = "", unicodeWarning = false) }
                }
            }
            RemoteIntent.RefreshApps -> refreshApps()
            is RemoteIntent.ToggleFavorite -> {
                val next = if (intent.pkg in state.favorites) state.favorites - intent.pkg else state.favorites + intent.pkg
                current?.let { store.saveFavorites(it.host, next) }
                mutableState.update { it.copy(favorites = next) }
            }
            is RemoteIntent.LaunchApp -> runAsync(ShellRenderer.launchPackageLine(intent.pkg))
            RemoteIntent.Reconnect -> connect()
            RemoteIntent.OpenPairing -> Unit // the connect screen owns pairing in the light app
            RemoteIntent.OpenPlayStore -> scope.launch {
                for (line in ShellRenderer.openPlayStoreLines()) {
                    val s = session ?: break
                    val r = runCatching { s.exec(line) }.getOrNull() ?: break
                    if (r.exit == 0 && !r.stdout.contains("Error", ignoreCase = true) &&
                        !r.stdout.contains("No activities found", ignoreCase = true)) break
                }
            }
            RemoteIntent.OpenTvAllApps -> Unit // needs the Mi5G TV launcher; not in the light app
            is RemoteIntent.SwitchTv -> mutableTvs.value.firstOrNull { it.host == intent.tvId }?.let { open(it) }
            is RemoteIntent.SetMouseMode -> {
                mutableState.update { it.copy(mouseMode = intent.enabled) }
                if (intent.enabled) {
                    enqueueMouse(MouseCommand.Move(state.cursor))
                    if (!displaySizeKnown) scope.launch {
                        val s = session ?: return@launch
                        val out = runCatching { s.exec(ShellRenderer.displaySizeLine()).stdout }.getOrNull() ?: return@launch
                        ShellRenderer.parseDisplaySize(out)?.let { (w, h) ->
                            displaySizeKnown = true
                            mutableState.update { st ->
                                val screen = MouseScreen(w, h)
                                st.copy(mouseScreen = screen, cursor = MouseMapper.rescale(st.cursor, st.mouseScreen, screen))
                            }
                            val now = mutableState.value
                            if (now.mouseMode) enqueueMouse(MouseCommand.Move(now.cursor))
                        }
                    }
                } else {
                    dragStart = null
                    synchronized(mouseQueue) { mouseQueue.removeAll { it is MouseCommand.Move } }
                }
            }
            is RemoteIntent.MouseMove -> if (state.mouseMode) {
                val cursor = MouseMapper.move(state.cursor, intent.dx, intent.dy, state.mouseScreen)
                mutableState.update { it.copy(cursor = cursor) }
                enqueueMouse(MouseCommand.Move(cursor))
            }
            RemoteIntent.MouseClick -> if (state.mouseMode) enqueueMouse(MouseCommand.Tap(state.cursor))
            RemoteIntent.MouseDragStart -> if (state.mouseMode) dragStart = state.cursor
            RemoteIntent.MouseDragEnd -> {
                val from = dragStart; dragStart = null
                if (state.mouseMode && from != null) enqueueMouse(
                    if (MouseMapper.isDrag(from, state.cursor)) MouseCommand.Drag(from, state.cursor)
                    else MouseCommand.LongPress(state.cursor),
                )
            }
            RemoteIntent.MouseDragCancel -> dragStart = null
        }
    }

    private fun refreshApps() {
        val knownLabels = mapOf(
            "com.google.android.youtube.tv" to "YouTube", "com.netflix.ninja" to "Netflix",
            "net.mbc.shahidTV" to "Shahid", "com.teamsmart.videomanager.tv" to "SmartTube",
            "com.amazon.amazonvideo.livingroom" to "Prime Video", "com.disney.disneyplus" to "Disney Plus",
        )
        mutableState.update { it.copy(appsLoading = true) }
        scope.launch {
            val s = session
            val pkgs = if (s == null) emptyList() else runCatching {
                ShellRenderer.parsePackageList(s.exec(ShellRenderer.listThirdPartyPackagesLine()).stdout)
            }.getOrDefault(emptyList())
            mutableState.update {
                it.copy(
                    appsLoading = false,
                    installedApps = pkgs.map { pkg -> RemoteApp(pkg, knownLabels[pkg] ?: pkg) }
                        .sortedBy { app -> app.label.lowercase() },
                )
            }
        }
    }
}

/** Deferred signer copied from Mi5G TV: key creation can take seconds on first launch. */
class DeferredSigner(
    private val scope: CoroutineScope,
    private val create: suspend () -> AdbSigner,
) : AdbSigner {
    @Volatile private var deferred: kotlinx.coroutines.Deferred<AdbSigner> = newDeferred()
    private fun newDeferred() = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) { create() }
    private fun current(): kotlinx.coroutines.Deferred<AdbSigner> = synchronized(this) {
        val d = deferred
        if (d.isCompleted && failed(d)) newDeferred().also { deferred = it } else d
    }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun failed(d: kotlinx.coroutines.Deferred<AdbSigner>) = d.getCompletionExceptionOrNull() != null
    suspend fun get(): AdbSigner = current().await()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun readyOrNull(): AdbSigner? = deferred.takeIf { it.isCompleted && !failed(it) }?.getCompleted()
    private fun blocking(): AdbSigner = readyOrNull() ?: kotlinx.coroutines.runBlocking { get() }
    override val publicKeyLine: String get() = blocking().publicKeyLine
    override val fingerprint: String get() = blocking().fingerprint
    override val backing: KeyBacking get() = blocking().backing
    override suspend fun sign(token: AuthToken): ByteArray = get().sign(token)
    override suspend fun reset() = get().reset()
}


/** Every host of the /24 subnet containing [ownIpv4], excluding network and broadcast. */
fun subnetHosts(ownIpv4: String): List<String> {
    val parts = ownIpv4.split(".")
    if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 }) return emptyList()
    val prefix = parts.take(3).joinToString(".")
    return (1..254).map { "$prefix.$it" }
}

fun mergeFound(old: FoundTv?, new: FoundTv): FoundTv = if (old == null) new else new.copy(
    friendlyName = new.friendlyName ?: old.friendlyName,
    model = new.model ?: old.model,
    sources = old.sources + new.sources,
    port5555Open = new.port5555Open ?: old.port5555Open,
    pairingService = new.pairingService ?: old.pairingService,
    connectService = new.connectService ?: old.connectService,
)
