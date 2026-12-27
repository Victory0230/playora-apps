package al.overboost.x

import al.overboost.x.drag.DragStore
import al.overboost.x.drag.Sight
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * Uses the installed app from outside, like a finger does, and compares every effect with what the system
 * itself says (dumpsys, settings, the saved profile), never with what the app claims.
 * It needs the stand-in apps of test/game.sh: "Free Fire", "Racer Test" and "Plain Notes".
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ControlsTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c: Context = ins.targetContext
    private val d = UiDevice.getInstance(ins)
    private val ff = Game("com.dts.freefireth", "Free Fire")
    private val racer = Game("test.racer", "Racer Test")
    private val main = InstrumentationRegistry.getInstrumentation().targetContext.packageName

    companion object {
        const val HOME = 0; const val TOUCH = 1; const val DISPLAY = 2; const val PERFORMANCE = 3
        const val PROFILES = 4; const val SETTINGS = 5; const val GAMES = 6; const val ANALYZER = 7; const val CHECK = 8
    }

    private fun sh(cmd: String): String = d.executeShellCommand(cmd)
    private fun zen() = sh("settings get global zen_mode").trim()
    private fun syncs() = android.content.ContentResolver.getMasterSyncAutomatically()
    private fun settings(g: Game = ff) = ProfileStore(c).settings(g)
    private fun note(s: String) { Log.i("CONTROLS", s) }

    private fun until(what: String, ms: Long = 8000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            try { if (ok()) return note("ok: $what") } catch (e: StaleObjectException) { /* the page was moving */ }
            SystemClock.sleep(150)
        }
        d.takeScreenshot(File(c.getExternalFilesDir(null), "fail-${System.currentTimeMillis()}.png"))
        fail("Did not happen: $what. On screen: " + d.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() })
    }

    @Before fun ready() {
        Configurator.getInstance().waitForIdleTimeout = 200
        allow(true)
        if (Build.VERSION.SDK_INT >= 33) sh("pm grant $main android.permission.POST_NOTIFICATIONS")
        d.setOrientationNatural()
        SessionService.stop(c)
        SystemClock.sleep(400)
        ProfileStore(c).run { game = ff; forget(ff); forget(racer) }
    }

    @After fun clean() {
        SessionService.stop(c)
        sh("dumpsys battery reset")
        sh("cmd thermalservice reset")
        d.unfreezeRotation()
    }

    private fun allow(yes: Boolean) {
        sh("appops set $main SYSTEM_ALERT_WINDOW " + if (yes) "allow" else "ignore")
        sh("cmd notification ${if (yes) "allow_dnd" else "disallow_dnd"} $main")
        SystemClock.sleep(500)
    }

    private fun page(tab: Int) {
        c.startActivity(
            Intent(c, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        until("page $tab opens") { d.currentPackageName == main && d.findObject(By.text("Profiles")) != null }
        SystemClock.sleep(700)
    }

    private fun visible(o: UiObject2) = o.visibleBounds.let { it.height() > 12 && it.top > 170 && it.centerY() < d.displayHeight * 0.87 }

    private fun look(text: String, nth: Int, label: Boolean) =
        (if (label) d.findObjects(By.desc(text)) else d.findObjects(By.text(text)).ifEmpty { d.findObjects(By.desc(text)) })
            .filter { visible(it) }.getOrNull(nth)

    /** Scrolls until something with this text or label is comfortably in view. */
    private fun find(text: String, nth: Int = 0, label: Boolean = false): UiObject2 {
        fun now(): UiObject2? {
            // Newer versions keep an old copy of a page that stands still.
            if (Build.VERSION.SDK_INT >= 34) ins.uiAutomation.clearCache()
            return look(text, nth, label)
        }
        val x = d.displayWidth / 2
        for (up in listOf(true, false)) repeat(20) {
            try { now()?.let { return it } } catch (e: StaleObjectException) { /* look again */ }
            val a = (d.displayHeight * 0.62).toInt()
            val b = (d.displayHeight * 0.38).toInt()
            // Slow, so the page does not run on by itself.
            if (up) d.swipe(8, a, 8, b, 60) else d.swipe(8, b, 8, a, 60)
            SystemClock.sleep(150)
        }
        until("“$text” is on the page (x $x)", 500) { now() != null }
        return now()!!
    }

    /** Where it is once the page has stopped moving. */
    private fun still(text: String, nth: Int, label: Boolean): android.graphics.Rect {
        var last: android.graphics.Rect? = null
        repeat(12) {
            val now = try { find(text, nth, label).visibleBounds } catch (e: StaleObjectException) { null }
            if (now != null && now == last) return now
            last = now
            SystemClock.sleep(120)
        }
        return find(text, nth, label).visibleBounds
    }

    private fun tap(text: String, nth: Int = 0) {
        val at = still(text, nth, false).let { Point(it.centerX(), it.centerY()) }
        note("tap $text")
        d.click(at.x, at.y)
        SystemClock.sleep(350)
    }

    /** Types with the keyboard, like a player. */
    private fun type(field: String, word: String) {
        val p = find(field, label = true).visibleCenter
        d.click(p.x, p.y)
        SystemClock.sleep(2500) // the keyboard has to be ready
        sh("input text $word")
        until("$word is typed") { d.findObject(By.text(word)) != null }
    }

    private fun sees(text: String, ms: Long = 8000) = until("sees “$text”", ms) { d.findObject(By.textContains(text)) != null }

    /** Taps a slider at a position from 0 to 1. */
    private fun slide(name: String, at: Float) {
        val b = still(name, 0, true)
        val pad = 12 * c.resources.displayMetrics.density
        d.click((b.left + pad + (b.width() - 2 * pad) * at).toInt(), b.centerY())
        SystemClock.sleep(300)
    }

    private fun window(title: String): String? {
        val t = sh("dumpsys window windows")
        // Only the list of windows counts. The history below it also names windows that are gone.
        val i = Regex("Window #\\d+ Window\\{[^}]*$title\\}").find(t)?.range?.first ?: -1
        return if (i < 0) null else t.substring(i, minOf(t.length, i + 4000))
    }

    // ---- Statistics

    @Test fun a1_numbersMatchTheSystem() {
        sh("dumpsys battery unplug"); sh("dumpsys battery set level 37"); sh("dumpsys battery set temp 418")
        page(PERFORMANCE)
        sees("42°C")
        find("Battery"); sees("37%")
        val kb = sh("cat /proc/meminfo").lines().first { it.startsWith("MemTotal") }.filter { it.isDigit() }.toLong()
        find("Memory"); sees("of " + DeviceStats.gbText(kb * 1024))
        val hz = DeviceStats.currentHz(c)
        assertTrue("dumpsys agrees with $hz Hz", sh("dumpsys display").contains(Regex("(fps=|refreshRate[= ]|renderFrameRate[= ])$hz(\\.|,)")))
        sh("dumpsys battery set temp 455"); sh("dumpsys battery set level 12")
        find("Battery temperature"); sees("46°C", 12000)
        page(HOME)
        sees("Too hot.")
        sees("Display rate"); sees("$hz")
    }

    @Test fun a2_heatWarningFollowsAndroid() {
        page(PERFORMANCE)
        sees("No slowdown")
        sh("cmd thermalservice override-status 3")
        sees("Slowing down", 12000)
        sh("cmd thermalservice reset")
    }

    // ---- Profiles

    @Test fun b1_everyModeIsSaved() {
        page(PROFILES)
        for ((label, mode) in listOf("Balanced" to Mode.BALANCED, "Battery saver" to Mode.BATTERY, "Custom" to Mode.CUSTOM, "Performance" to Mode.PERFORMANCE)) {
            tap(label)
            until("$label is saved") { ProfileStore(c).mode(ff) == mode }
        }
        assertEquals("another game keeps its own", Mode.PERFORMANCE, ProfileStore(c).mode(racer))
    }

    @Test fun b2_everyProfileSwitchAndSlider() {
        page(PROFILES)
        for ((name, read) in listOf<Pair<String, (GameSettings) -> Boolean>>("Do Not Disturb" to { it.dnd }, "Pause background sync" to { it.pauseSync }, "Floating panel" to { it.hud })) {
            val was = read(settings())
            tap(name); until("$name changes") { read(settings()) != was }
            tap(name); until("$name changes back") { read(settings()) == was }
        }
        GameSettings.BRIGHTNESS.forEachIndexed { i, v ->
            if (i > 0) { slide("Brightness", i / 5f); until("brightness $v") { settings().brightness == v } }
        }
        slide("Brightness", 0f); until("brightness is the phone's own") { settings().brightness == 0 }
        assertEquals(Mode.CUSTOM, ProfileStore(c).mode(ff))
    }

    @Test fun b3_savedSetups() {
        SetupStore(c).all(ff.pkg).forEach { SetupStore(c).delete(ff.pkg, it.name) }
        ProfileStore(c).saveCustom(ff, GameSettings(brightness = 80, dnd = true))
        page(PROFILES)
        find("Name, for example Ranked"); type("Name, for example Ranked", "Ranked")
        tap("Save")
        until("setup is stored") { SetupStore(c).all(ff.pkg).map { it.name } == listOf("Ranked") }
        ProfileStore(c).saveCustom(ff, GameSettings())
        page(PROFILES)
        tap("Use"); until("setup is used") { settings().brightness == 80 && settings().dnd }
        tap("Delete"); until("setup is gone") { SetupStore(c).all(ff.pkg).isEmpty() }
    }

    // ---- Touch and display

    @Test fun c1_edgeProtection() {
        page(TOUCH)
        val was = settings().edgeGuard
        tap("Edge touch protection"); until("edge switch") { settings().edgeGuard != was }
        for ((i, name) in listOf("Small", "Medium", "Big").withIndex().sortedByDescending { it.index }) {
            tap(name); until("edge area $name") { settings().edgeArea == i }
        }
    }

    @Test fun c2_displayRates() {
        page(DISPLAY)
        val rates = DeviceStats.supportedHz(c).filter { it >= 30 }.takeLast(5)
        for (r in rates.reversed()) if (rates.size > 1) { tap("$r"); until("rate $r is saved") { settings().frameRate == r } }
        find("GPU"); assertTrue("driver name", DeviceStats.gpu() != null)
        val best = DeviceStats.rateFor(c, settings().frameRate).toInt()
        tap("Test $best Hz on this screen")
        sees("The display ran at", 10000)
        val text = d.findObject(By.textContains("The display ran at")).text
        note("RATE TEST: $text")
        val fps = Regex("drew (\\d+)").find(text)!!.groupValues[1].toInt()
        assertTrue("frames were really counted: $fps", fps in 1..best + 3)
    }

    // ---- Settings page

    @Test fun d1_panelLook() {
        PanelStore.save(c, ff.pkg, PanelConfig())
        page(SETTINGS)
        fun look() = PanelStore.config(c, ff.pkg).value
        for (item in PanelItem.entries) {
            val was = item in look().items
            tap(item.label); until("${item.label} changes") { (item in look().items) != was }
        }
        slide("Size", 1f); until("size 120") { look().size == 120 }
        slide("Size", 0f); until("size 80") { look().size == 80 }
        slide("Opacity", 0f); until("opacity 40") { look().opacity == 40 }
        slide("Opacity", 1f); until("opacity 100") { look().opacity == 100 }
        tap("Show panel now"); until("panel window exists") { window("OverBoostPanel") != null }
        tap("Hide panel"); until("panel window is gone") { window("OverBoostPanel") == null }
    }

    @Test fun d2_everyShortcutLeavesTheApp() {
        for (name in listOf("Display", "Battery saver")) {
            page(SETTINGS)
            find("Battery saver") // the last row, so both rows are in view; the chip "Display" is far above
            val p = d.findObjects(By.text(name)).filter { visible(it) }.maxBy { it.visibleBounds.top }.visibleCenter
            d.click(p.x, p.y)
            until("$name opens the phone's page") { d.currentPackageName != main }
        }
        for (i in 0..2) {
            page(SETTINGS); find("Battery saver")
            val all = d.findObjects(By.text("Allowed")).sortedBy { it.visibleBounds.top }
            assertEquals("three permissions are allowed", 3, all.size)
            val p = all[i].visibleCenter
            d.click(p.x, p.y)
            until("permission $i opens the phone's page") { d.currentPackageName != main }
        }
    }

    @Test fun d3_checkThisPhone() {
        page(SETTINGS)
        tap("Check this phone")
        tap("Start the check")
        until("the check ends", 40000) { d.findObject(By.text("Check again")) != null }
        until("nothing is left changed") { zen() == "0" && syncs() && !SystemTweaks.pendingRestore(c) }
        for (n in listOf("Do Not Disturb", "Background sync", "Floating window", "Saving profiles", "Games")) { find(n); note("check has $n") }
        find("Check again"); assertTrue("no failure", d.wait(androidx.test.uiautomator.Until.hasObject(By.textContains("Nothing failed.")), 100) || d.findObjects(By.text("Does not work")).isEmpty())
        d.takeScreenshot(File(c.getExternalFilesDir(null), "check.png"))
    }

    // ---- Sessions

    private fun play(g: Game) {
        page(GAMES)
        val card = find(g.label)
        val y = card.visibleBounds.top
        val b = d.findObjects(By.text("PLAY")).filter { visible(it) }.minBy { kotlin.math.abs(it.visibleBounds.centerY() - y) }.visibleCenter
        d.click(b.x, b.y)
        until("${g.label} is in front", 12000) { d.currentPackageName == g.pkg }
    }

    /** The big button stays at the bottom of the home page. */
    private fun end() {
        until("END SESSION is there") { d.findObject(By.text("END SESSION")) != null }
        d.findObject(By.text("END SESSION")).visibleCenter.let { d.click(it.x, it.y) }
    }

    private fun report() = SessionService.state.value!!.report

    private fun back() {
        val end = SystemClock.uptimeMillis() + 10000
        fun left() = listOfNotNull(
            "Do Not Disturb ${zen()}".takeIf { zen() != "0" }, "sync".takeIf { !syncs() },
            "panel window".takeIf { window("OverBoostPanel") != null }, "session".takeIf { SessionService.state.value != null },
        )
        while (left().isNotEmpty() && SystemClock.uptimeMillis() < end) SystemClock.sleep(150)
        if (left().isNotEmpty()) sh("dumpsys window windows").lines().filter { "OverBoostPanel" in it }.forEach { note("WINDOW $it") }
        assertEquals("everything is back", emptyList<String>(), left())
    }

    @Test fun e1_sessionChangesAndRestores() = repeat(4) { round ->
        note("round $round")
        assertEquals("0", zen()); assertTrue(syncs())
        play(ff)
        until("Do Not Disturb is really on") { zen() != "0" }
        until("sync is really paused") { !syncs() }
        until("panel window exists") { window("OverBoostPanel") != null }
        until("two edge strips exist") { SessionService.state.value != null && report().any { it.text.startsWith("Edge protection is on") } }
        until("report agrees") { report().first().text == "Do Not Disturb is on" && report().first().state == State.ON }
        // In every second round someone turns it off in the middle: the report must not keep saying On.
        if (round % 2 == 1) {
            c.getSystemService(android.app.NotificationManager::class.java).setInterruptionFilter(1)
            until("it is off") { zen() == "0" }
            until("report notices the change") { report().first().state == State.OFF }
        }
        page(HOME); if (round == 0) find("Background sync is paused")
        end()
        back()
    }

    @Test fun e2_brightnessAndRateWorkWithoutThePanel() {
        ProfileStore(c).saveCustom(ff, GameSettings(hud = false, brightness = 20))
        play(ff)
        until("a carrier window asks for brightness") { window("OverBoostRequest")?.contains("sbrt=0.2") == true }
        assertTrue("no panel", window("OverBoostPanel") == null)
        until("the display itself is dimmed") {
            sh("dumpsys power").contains("mScreenBrightnessOverrideFromWindowManager=51") || Regex("mScreenBrightness=([0-9.]+)|mBrightness=([0-9.]+)").findAll(sh("dumpsys display")).any { m -> m.groupValues.drop(1).any { v -> v.toFloatOrNull()?.let { it in 0.15f..0.25f } == true } }
        }
        assertEquals("not claimed as confirmed", State.ASKED, report().last().state)
        page(HOME); end()
        until("the window is gone") { window("OverBoostRequest") == null }
    }

    @Test fun e3_withoutPermissionNothingIsClaimed() {
        allow(false)
        SystemClock.sleep(500)
        page(PROFILES); find("Needs permission")
        page(GAMES)
        val y = find("Free Fire").visibleBounds.top
        val b = d.findObjects(By.text("PLAY")).filter { visible(it) }.minBy { kotlin.math.abs(it.visibleBounds.centerY() - y) }.visibleCenter
        d.click(b.x, b.y)
        sees("Allow the floating panel"); d.findObject(By.text("Play without them")).click()
        until("the game still opens", 12000) { d.currentPackageName == ff.pkg }
        SystemClock.sleep(1500)
        assertEquals("0", zen())
        report().forEach { note("without permission: ${it.state} ${it.text}") }
        assertTrue("only sync, which needs no permission, may say On", report().all { it.state == State.OFF || it.text.contains("sync") })
    }

    @Test fun e4_permissionTakenDuringASession() {
        play(ff)
        until("panel") { window("OverBoostPanel") != null }
        sh("appops set $main SYSTEM_ALERT_WINDOW ignore")
        SystemClock.sleep(2500)
        page(HOME); end()
        until("ended without a crash") { SessionService.state.value == null && zen() == "0" && syncs() }
    }

    @Test fun e5_settingsComeBackAfterTheAppWasKilled() {
        // What is left behind when the phone kills the app in the middle of a session.
        SystemTweaks.apply(c, GameSettings(dnd = true, pauseSync = true))
        until("changed") { zen() != "0" && !syncs() }
        page(HOME)
        until("the next start puts it back") { zen() == "0" && syncs() && !SystemTweaks.pendingRestore(c) }
    }

    // ---- Games

    @Test fun f1_libraryFindsAddsRemovesAndLaunches() {
        val lib = GameLibrary(c)
        val found = lib.games().map { it.game.pkg }
        assertTrue("both games are found by themselves: $found", ff.pkg in found && racer.pkg in found)
        assertFalse("a plain app is not a game", "test.notes" in found)
        page(GAMES)
        tap("Add a game")
        find("Search your apps"); type("Search your apps", "Plain")
        until("the search leaves one app") { d.findObjects(By.text("Add")).size == 1 }
        tap("Add")
        until("it is added") { GameLibrary(c).games().any { it.game.pkg == "test.notes" } }
        play(Game("test.notes", "Plain Notes"))
        SessionService.stop(c)
        page(GAMES); find("Plain Notes")
        val r = d.findObjects(By.text("Remove")).filter { visible(it) }
        val y = find("Plain Notes").visibleBounds.top
        r.filter { it.visibleBounds.top > y }.minBy { it.visibleBounds.top }.visibleCenter.let { d.click(it.x, it.y) }
        sees("Remove Plain Notes?"); d.findObject(By.text("Keep it")).click(); SystemClock.sleep(500)
        assertTrue(GameLibrary(c).games().any { it.game.pkg == "test.notes" })
        val y2 = find("Plain Notes").visibleBounds.top
        d.findObjects(By.text("Remove")).filter { visible(it) && it.visibleBounds.top > y2 }.minBy { it.visibleBounds.top }.visibleCenter.let { d.click(it.x, it.y) }
        sees("Remove Plain Notes?"); d.findObject(By.text("Remove from library")).click()
        until("it is removed") { GameLibrary(c).games().none { it.game.pkg == "test.notes" } }
    }

    @Test fun f2_separateProfiles() {
        ProfileStore(c).saveCustom(racer, GameSettings(brightness = 100))
        page(PROFILES)
        tap("Battery saver")
        until("Free Fire has its own") { ProfileStore(c).mode(ff) == Mode.BATTERY }
        assertEquals(100, settings(racer).brightness)
        play(racer)
        until("the session uses the racer's profile") { SessionService.state.value?.game?.pkg == racer.pkg && report().any { it.text.contains("100%") } }
        assertEquals("no Do Not Disturb in that profile", "0", zen())
    }

    // ---- Headshot Analyzer

    @Test fun g1_analyzerControls() {
        c.getSharedPreferences("drag", Context.MODE_PRIVATE).edit().clear().commit()
        fun p() = DragStore.book(c).value.player
        page(ANALYZER)
        val speed = p().speed
        tap("General up"); until("General +1") { p().values[Sight.GENERAL] == 101 }
        tap("General down"); until("General -1") { p().values[Sight.GENERAL] == 100 }
        for (s in Sight.entries) {
            slide(s.label, 0.5f); until("${s.label} slider") { p().values[s] == 100 }
            tap("${s.label} up"); until("${s.label} value is saved") { p().values[s] == 101 }
        }
        tap("100", 0); until("scale 100") { p().scale == 100 }
        until("values are converted") { p().values[Sight.GENERAL] in 50..51 }
        tap("200", 0); until("scale 200") { p().scale == 200 }
        slide("Simulator speed", 1f); until("speed 200") { p().speed == 200 }
        slide("Simulator speed", (speed - 50) / 150f); until("speed back") { p().speed == speed }
        tap("Add player")
        type("Player name", "Ana")
        tap("Save")
        until("second player") { DragStore.book(c).value.players.size == 2 }
        tap("Player 1"); until("switches player") { DragStore.book(c).value.current == 0 }
        val other = DragStore.book(c).value.players[1].name
        tap(other); until("switches back") { DragStore.book(c).value.current == 1 }
        tap("Delete $other and the results"); until("player is deleted") { DragStore.book(c).value.players.size == 1 }
        for (s in Sight.entries.drop(1)) { find("What to test"); val o = d.findObjects(By.text(s.label)).filter { visible(it) }.maxBy { it.visibleBounds.top }.visibleCenter; d.click(o.x, o.y); SystemClock.sleep(200) }
        find("8 targets, half short drags and half long ones. The phone turns sideways.")
        tap("START TEST")
        until("the simulator opens sideways") { d.displayWidth > d.displayHeight }
        d.pressBack()
    }

    /** One field took a letter twice on a slow virtual phone, so typing gets a test of its own. */
    @Test fun g2_typingKeepsEveryLetter() {
        val got = (1..5).map {
            page(PROFILES)
            val p = find("Name, for example Ranked", label = true).visibleCenter
            d.click(p.x, p.y); SystemClock.sleep(2500)
            sh("input text Ranked"); SystemClock.sleep(1500)
            d.findObjects(By.textContains("anked")).mapNotNull { o -> o.text }.toString()
        }
        note("TYPED: $got")
        assertTrue("$got", got.all { it == "[Ranked]" })
    }

    /** Lists everything that can be pressed on every page. The build log keeps the list. */
    @Test fun h1_inventory() {
        for (t in HOME..CHECK) {
            page(t)
            val seen = linkedSetOf<String>()
            repeat(10) {
                for (o in d.findObjects(By.clickable(true).pkg(main))) try {
                    if (!visible(o) && o.visibleBounds.top < d.displayHeight * 0.87) continue // cut off by the top edge
                    if (o.visibleBounds.height() < 60) continue // cut off by the bar below
                    fun words(x: UiObject2): List<String> = listOfNotNull(x.text, x.contentDescription).filter { it.isNotBlank() } + x.children.flatMap(::words)
                    seen += words(o).take(1).ifEmpty { listOf("(no label)") }
                } catch (e: StaleObjectException) { /* scrolled away */ }
                d.swipe(8, (d.displayHeight * .7).toInt(), 8, (d.displayHeight * .3).toInt(), 12); SystemClock.sleep(150)
            }
            note("PRESSABLE page $t: $seen")
            assertFalse("everything that can be pressed has a name on page $t", "(no label)" in seen)
        }
    }
}
