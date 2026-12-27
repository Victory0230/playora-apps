package al.overboost.x

import al.overboost.x.ui.AnalyzerScreen
import al.overboost.x.ui.BeamButton
import al.overboost.x.ui.CheckScreen
import al.overboost.x.ui.GhostButton
import al.overboost.x.ui.DisplayScreen
import al.overboost.x.ui.HomeScreen
import al.overboost.x.ui.LibraryScreen
import al.overboost.x.ui.StartButton
import al.overboost.x.ui.Ico
import al.overboost.x.ui.Icon
import al.overboost.x.ui.Ink
import al.overboost.x.ui.PerformanceScreen
import al.overboost.x.ui.ProfilesScreen
import al.overboost.x.ui.SettingsScreen
import al.overboost.x.ui.TouchScreen
import al.overboost.x.ui.Txt
import android.Manifest
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val icon: String, val glow: Offset) {
    HOME("Home", Icon.HOME, Offset(0.15f, 0.16f)),
    TOUCH("Touch", Icon.TOUCH, Offset(0.9f, 0.1f)),
    DISPLAY("Display", Icon.GPU, Offset(0.1f, 0.08f)),
    PERFORMANCE("Performance", Icon.PULSE, Offset(0.5f, 0.14f)),
    PROFILES("Profiles", Icon.SLIDERS, Offset(1f, 0.2f)),
    SETTINGS("Settings", Icon.GEAR, Offset(0f, 0.16f)),

    /** Opened from the game rows, not from the bar. */
    GAMES("Games", Icon.GRID, Offset(0.85f, 0.12f)),

    /** Opened from the Touch page. */
    ANALYZER("Analyzer", Icon.AIM, Offset(0.2f, 0.1f)),

    /** Opened from Settings. */
    CHECK("Check", Icon.SHIELD, Offset(0.8f, 0.1f)),
}

/** A question about a permission, asked before the phone's own page opens. */
private class Ask(val title: String, val text: String, val go: () -> Unit, val skipLabel: String, val skip: () -> Unit)

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var afterPermission: (() -> Unit)? = null

    // A session works without notifications too, so the answer does not matter for what follows.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refresh()
        afterPermission?.invoke()
        afterPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // For the build's own screen tests: opens the app on a given page.
        val first = Tab.entries.getOrNull(intent.getIntExtra("tab", 0)) ?: Tab.HOME
        setContent { App(first) }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.watch() } }
    }

    override fun onResume() {
        super.onResume()
        // If the phone killed the session in the background, undo its changes now.
        if (SessionService.state.value == null && !vm.ui.value.checking && SystemTweaks.pendingRestore(this)) {
            val restored = SystemTweaks.restore(this)
            lifecycleScope.launch {
                delay(1000)
                val left = restored?.missing(this@MainActivity).orEmpty()
                say(if (left.isEmpty()) "Your phone settings are back" else "Please set back by hand: ${left.joinToString()}")
            }
        }
        vm.refresh()
        vm.scan()
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun withNotifications(then: () -> Unit) {
        if (vm.ui.value.permissions.notifications) return then()
        afterPermission = then
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun play(game: Game) {
        val launch = packageManager.getLaunchIntentForPackage(game.pkg)
        if (launch == null) {
            say("${game.label} could not be opened")
            vm.scan()
            return
        }
        withNotifications {
            SessionService.start(this, game)
            try {
                startActivity(launch)
            } catch (e: RuntimeException) {
                SessionService.stop(this)
                say("${game.label} could not be opened")
            }
        }
    }

    @Composable
    private fun App(first: Tab) {
        val ui by vm.ui.collectAsStateWithLifecycle()
        val session by SessionService.state.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableStateOf(first) }
        var ask by remember { mutableStateOf<Ask?>(null) }
        BackHandler(tab != Tab.HOME) { tab = when (tab) { Tab.ANALYZER -> Tab.TOUCH; Tab.CHECK -> Tab.SETTINGS; else -> Tab.HOME } }

        fun askOverlay(skipLabel: String = "Not now", skip: () -> Unit = {}) {
            ask = Ask(
                "Allow the floating panel",
                "The panel, edge protection, display rate and brightness need it. Find OverBoost X on the next page and let it show over other apps. If the switch is grey, open the app’s info page, tap the three dots, then Allow restricted settings.",
                { PhoneSettings.overlay(this) }, skipLabel, skip,
            )
        }
        fun askDnd() {
            ask = Ask(
                "Allow Do Not Disturb", "Find OverBoost X in the list on the next page and allow it.",
                { PhoneSettings.dnd(this) }, "Not now", {},
            )
        }
        fun start(game: Game) {
            vm.pickGame(game)
            val s = vm.ui.value.settings
            if (!ui.permissions.overlay) askOverlay("Play without them") { play(game) } else play(game)
        }
        val playing = session?.game != null

        Column(
            Modifier.fillMaxSize().background(Ink.Ground).drawBehind {
                val at = Offset(size.width * tab.glow.x, size.height * tab.glow.y)
                val r = size.width * 0.95f
                drawRect(Brush.radialGradient(listOf(Color(0x422E8BFF), Color.Transparent), at, r))
                drawRect(Brush.radialGradient(listOf(Color(0x3D8B5CFF), Color.Transparent), Offset(size.width - at.x, size.height * 0.3f + at.y), r))
            },
        ) {
            AnimatedContent(
                tab, Modifier.weight(1f).statusBarsPadding(),
                transitionSpec = {
                    val from = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(220, 60)) + slideInHorizontally(tween(260)) { from * it / 12 }) togetherWith fadeOut(tween(120))
                },
                label = "page",
            ) { page ->
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp, 16.dp), Arrangement.spacedBy(16.dp)) {
                        when (page) {
                            Tab.HOME -> HomeScreen(ui, session, vm::pickGame) { tab = Tab.GAMES }
                            Tab.GAMES -> LibraryScreen(ui, vm, ::start, { tab = Tab.HOME }) { vm.pickGame(it); tab = Tab.PROFILES }
                            Tab.TOUCH -> TouchScreen(ui, vm, { tab = Tab.PROFILES }, { tab = Tab.ANALYZER }) { askOverlay() }
                            Tab.ANALYZER -> AnalyzerScreen { tab = Tab.TOUCH }
                            Tab.DISPLAY -> DisplayScreen(ui, vm, { tab = Tab.PROFILES }) { askOverlay() }
                            Tab.CHECK -> CheckScreen(ui, session != null, vm::check) { tab = Tab.SETTINGS }
                            Tab.PERFORMANCE -> PerformanceScreen(ui)
                            Tab.PROFILES -> ProfilesScreen(ui, vm, { tab = Tab.GAMES }, { askOverlay() }, ::askDnd)
                            Tab.SETTINGS -> SettingsScreen(
                                ui, session,
                                showPanel = {
                                    if (!ui.permissions.overlay) askOverlay()
                                    else withNotifications { SessionService.showPanel(this@MainActivity, ui.game) }
                                },
                                askOverlay = { askOverlay() },
                                askNotifications = { withNotifications {} },
                                check = { tab = Tab.CHECK },
                            )
                        }
                    }
                }
            }
            if (tab == Tab.HOME) StartButton(
                ui, playing, { if (ui.hasGame) start(ui.game) else tab = Tab.GAMES }, { SessionService.stop(this@MainActivity) },
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            )
            Bar(tab) { tab = it }
        }
        ask?.let { a ->
            Dialog({ ask = null }) {
                val shape = RoundedCornerShape(24.dp)
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(Color(0xFF101A35)).border(1.dp, Color(0x52AAC3FF), shape).padding(20.dp),
                    Arrangement.spacedBy(12.dp),
                ) {
                    Txt(a.title, 22, weight = 700, narrow = true)
                    Txt(a.text, 15, color = Ink.Soft)
                    BeamButton("Open settings") { ask = null; a.go() }
                    GhostButton(a.skipLabel) { ask = null; a.skip() }
                }
            }
        }
    }

    @Composable
    private fun Bar(tab: Tab, pick: (Tab) -> Unit) = Box(
        Modifier.fillMaxWidth().background(Color(0xFF080D1C)).drawBehind {
            drawLine(Color(0x2E96B4FF), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
        }.navigationBarsPadding(), Alignment.Center,
    ) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().height(72.dp).padding(horizontal = 4.dp)) {
            Tab.entries.filter { it != Tab.GAMES && it != Tab.ANALYZER && it != Tab.CHECK }.forEach { t ->
                val on = t == tab || (t == Tab.HOME && tab == Tab.GAMES) || (t == Tab.TOUCH && tab == Tab.ANALYZER) || (t == Tab.SETTINGS && tab == Tab.CHECK)
                val ink by animateColorAsState(if (on) Ink.Ice else Color(0xFF93A1C4), label = "ink")
                val bar by animateDpAsState(if (on) 34.dp else 0.dp, label = "bar")
                Box(Modifier.weight(1f).fillMaxSize().selectable(on, role = Role.Tab) { pick(t) }, Alignment.Center) {
                    Box(
                        Modifier.align(Alignment.TopCenter).size(bar, 3.dp).clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(Ink.Stroke),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Ico(t.icon, color = ink)
                        Txt(t.label, 12, color = ink, weight = 500, narrow = true, maxLines = 1)
                    }
                }
            }
        }
    }
}
