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

data class Permissions(val overlay: Boolean = false, val dnd: Boolean = false, val notifications: Boolean = false)

data class UiState(
    val game: Game = Game.FREE_FIRE,
    val mode: Mode = Mode.PERFORMANCE,
    val settings: GameSettings = GameSettings(),
    val installed: Set<Game> = emptySet(),
    val permissions: Permissions = Permissions(),
    /** The display has a mode for the chosen frame rate. */
    val hasRate: Boolean = false,
    val stats: Snapshot? = null,
    val cpuTrend: List<Int> = emptyList(),
    val ramTrend: List<Int> = emptyList(),
    val gpu: GpuInfo? = null,
    val gpuRead: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val cpu = CpuReader()
    private val state = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = state

    init {
        PanelStore.load(app)
        val installed = installed()
        state.update { it.copy(game = store.game ?: installed.firstOrNull() ?: Game.FREE_FIRE, installed = installed) }
        refresh()
        viewModelScope.launch {
            val gpu = withContext(Dispatchers.Default) { DeviceStats.gpu() }
            state.update { it.copy(gpu = gpu, gpuRead = true) }
        }
    }

    private fun installed(): Set<Game> = Game.entries.filter { g ->
        try {
            getApplication<Application>().packageManager.getPackageInfo(g.pkg, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }.toSet()

    /** Reads everything that may have changed while another app was on screen. */
    fun refresh() {
        val c = getApplication<Application>()
        state.update {
            val s = store.settings(it.game)
            it.copy(
                mode = store.mode(it.game),
                settings = s,
                hasRate = DeviceStats.modeFor(c, s.frameRate) != null,
                installed = installed(),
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
        store.game = g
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
