package tv.cleanyour.core.flows

// Extracted from Mi5G TV RemoteMachine: state and intents only; the controller lives in
// com.midroid5g.remote and talks to the ADB session directly.
sealed interface RemoteConnection { data object Connected : RemoteConnection; data object Connecting : RemoteConnection; data object NotConnected : RemoteConnection }
enum class RemoteMode { Buttons, Trackpad, Keyboard }
enum class RemoteTab { Remote, Apps, Cast, Settings }
data class RemoteApp(val pkg: String, val label: String = pkg)
data class RemoteTvChoice(val id: String, val name: String)
data class RemoteState(
    val tvName: String = "", val connection: RemoteConnection = RemoteConnection.Connecting,
    val lastStatus: String? = null, val textInput: String = "", val mode: RemoteMode = RemoteMode.Buttons,
    val tab: RemoteTab = RemoteTab.Remote, val installedApps: List<RemoteApp> = emptyList(),
    val favorites: Set<String> = emptySet(), val appsLoading: Boolean = false, val unicodeWarning: Boolean = false, val showMoreSheet: Boolean = false,
    val otherTvs: List<RemoteTvChoice> = emptyList(),
    val mouseMode: Boolean = false, val mouseScreen: MouseScreen = MouseMapper.DEFAULT_SCREEN,
    val cursor: MousePoint = MouseMapper.DEFAULT_SCREEN.center,
)
sealed interface RemoteIntent {
    data class Press(val button: RemoteButton) : RemoteIntent
    data class SetMode(val mode: RemoteMode) : RemoteIntent
    data class SelectTab(val tab: RemoteTab) : RemoteIntent
    data class UpdateText(val text: String) : RemoteIntent
    data object SendText : RemoteIntent; data object Backspace : RemoteIntent; data object RefreshApps : RemoteIntent
    data object LongPressOk : RemoteIntent
    data class ToggleFavorite(val pkg: String) : RemoteIntent; data class LaunchApp(val pkg: String) : RemoteIntent
    data object Reconnect : RemoteIntent; data object OpenPairing : RemoteIntent
    data object OpenPlayStore : RemoteIntent
    data object OpenTvAllApps : RemoteIntent
    data class SwitchTv(val tvId: String) : RemoteIntent
    data class SetMouseMode(val enabled: Boolean) : RemoteIntent
    data class MouseMove(val dx: Float, val dy: Float) : RemoteIntent
    data object MouseClick : RemoteIntent
    data object MouseDragStart : RemoteIntent; data object MouseDragEnd : RemoteIntent; data object MouseDragCancel : RemoteIntent
}
