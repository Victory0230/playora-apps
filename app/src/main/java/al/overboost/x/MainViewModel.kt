package al.overboost.x

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class Permissions(val overlay: Boolean = false, val dnd: Boolean = false, val notifications: Boolean = false)

/** Profile line of a game card. */
data class CardInfo(val mode: Mode, val hz: Int)

data class UiState(
    val game: Game = NO_GAME,
    val mode: Mode = Mode.PERFORMANCE,
    val settings: GameSettings = GameSettings(),
    val library: List<InstalledApp> = emptyList(),
    val cards: Map<String, CardInfo> = emptyMap(),
    /** Apps that can be added by hand, or null while they are being read. */
    val others: List<InstalledApp>? = null,
    val scanned: Boolean = false,
    val setups: List<SavedSetup> = emptyList(),
    val permissions: Permissions = Permissions(),
    /** What this display will be asked for: the profile's rate, or the nearest one the display has. */
    val rate: Int = 0,
    val rates: List<Int> = emptyList(),
    val gameTurbo: Boolean = false,
    val checks: List<Check> = emptyList(),
    val checking: Boolean = false,
    val stats: Snapshot? = null,
    val cpuTrend: List<Int> = emptyList(),
    val ramTrend: List<Int> = emptyList(),
    val gpu: GpuInfo? = null,
    val gpuRead: Boolean = false,
) {
    val hasGame: Boolean get() = library.any { it.game.pkg == game.pkg }

    companion object {
        val NO_GAME = Game("default", "No game yet")
    }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val setups = SetupStore(app)
    private val library = GameLibrary(app)
    private val cpu = CpuReader()
    private val state = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = state

    init {
        state.update { it.copy(game = store.game ?: UiState.NO_GAME) }
        refresh()
        viewModelScope.launch {
            val gpu = withContext(Dispatchers.Default) { DeviceStats.gpu() }
            state.update { it.copy(gpu = gpu, gpuRead = true) }
        }
    }

    /** Looks through the installed apps again. Runs whenever the app comes back on screen. */
    fun scan() {
        viewModelScope.launch {
            val games = withContext(Dispatchers.IO) { library.games() }
            state.update { it.copy(library = games, scanned = true) }
            val now = games.firstOrNull { it.game.pkg == state.value.game.pkg }
            val next = (now ?: games.firstOrNull())?.game ?: UiState.NO_GAME
            if (next != state.value.game) pickGame(next) else refresh()
        }
    }

    fun loadOthers() {
        state.update { it.copy(others = null) }
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { library.others() }
            state.update { it.copy(others = apps) }
        }
    }

    fun addGame(g: Game) {
        library.add(g.pkg)
        pickGame(g)
        scan()
    }

    fun removeGame(g: Game) {
        library.remove(g.pkg)
        scan()
    }

    fun saveSetup(name: String) {
        val s = state.value
        val panel = PanelStore.config(getApplication(), s.game.pkg).value
        setups.save(s.game.pkg, SavedSetup(name, s.settings, panel))
        refresh()
    }

    fun useSetup(setup: SavedSetup) {
        val pkg = state.value.game.pkg
        PanelStore.save(getApplication(), pkg, setup.panel)
        store.saveCustom(state.value.game, setup.settings)
        refresh()
    }

    fun deleteSetup(setup: SavedSetup) {
        setups.delete(state.value.game.pkg, setup.name)
        refresh()
    }

    /** Reads everything that may have changed while another app was on screen. */
    fun refresh() {
        val c = getApplication<Application>()
        state.update {
            val s = store.settings(it.game)
            it.copy(
                mode = store.mode(it.game),
                settings = s,
                rate = DeviceStats.rateFor(c, s.frameRate).roundToInt(),
                rates = DeviceStats.supportedHz(c).filter { r -> r >= 30 }.takeLast(5),
                gameTurbo = PhoneSettings.hasGameTurbo(c),
                cards = it.library.associate { g -> g.game.pkg to CardInfo(store.mode(g.game), DeviceStats.rateFor(c, store.settings(g.game).frameRate).roundToInt()) },
                setups = setups.all(it.game.pkg),
                permissions = Permissions(
                    overlay = Settings.canDrawOverlays(c),
                    dnd = SystemTweaks.dndAllowed(c),
                    notifications = Build.VERSION.SDK_INT < 33 ||
                        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                ),
            )
        }
    }

    fun pickGame(g: Game) {
        if (g != UiState.NO_GAME) store.game = g
        state.update { it.copy(game = g) }
        refresh()
    }

    fun pickMode(m: Mode) {
        store.setMode(state.value.game, m)
        refresh()
    }

    /** Any single change turns the profile of this game into Custom. */
    fun edit(change: (GameSettings) -> GameSettings) {
        val g = state.value.game
        store.saveCustom(g, change(store.settings(g)))
        refresh()
    }

    /** Changes and restores real settings, so it never runs next to a session. */
    fun check() {
        if (state.value.checking || SessionService.state.value != null) return
        state.update { it.copy(checking = true, checks = emptyList()) }
        viewModelScope.launch {
            try {
                SelfCheck.run(getApplication()) { line -> state.update { it.copy(checks = it.checks + line) } }
            } finally {
                state.update { it.copy(checking = false) }
            }
        }
    }

    /** Runs only while the app is on screen. */
    suspend fun watch() {
        while (true) {
            val s = withContext(Dispatchers.IO) { DeviceStats.read(getApplication(), cpu) }
            TempHistory.add(SystemClock.elapsedRealtime(), s.tempTenths)
            state.update {
                it.copy(
                    stats = s,
                    cpuTrend = (it.cpuTrend + listOfNotNull(s.cpuPercent)).takeLast(20),
                    ramTrend = (it.ramTrend + listOfNotNull(s.ramUsedPercent)).takeLast(20),
                )
            }
            delay(2000)
        }
    }
}
