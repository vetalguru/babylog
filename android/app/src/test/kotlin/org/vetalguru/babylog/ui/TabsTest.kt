package org.vetalguru.babylog.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTrace
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Recorder

/** The five tabs at the bottom, and what each one shows (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class TabsTest {
    private companion object {
        const val WAIT_LIMIT_NS = 120_000_000_000L
        const val IDLE_EVERY = 25
    }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_797_969_600_000L
    private val day = 86_400_000L
    private val anna = Child(
        id = "11111111-1111-4111-8111-111111111111",
        name = "Anna",
        birthDate = "2026-10-01",
        deviceId = "s26",
        updatedAt = now,
    )
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback({ sql, _ -> queries.add("${Thread.currentThread().name}: ${sql.take(90)}") }, Runnable::run)
            .build()
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        ShadowTrace.reset()
    }

    private var n = 0
    private val effectsStarted = java.util.concurrent.atomic.AtomicInteger()
    private val effectTicks = java.util.concurrent.atomic.AtomicInteger()
    private val queries = java.util.concurrent.ConcurrentLinkedDeque<String>()
    private val uncaughtErrors = java.util.concurrent.ConcurrentLinkedDeque<String>()
    private val writes = java.util.concurrent.ConcurrentLinkedDeque<String>()

    private fun ev(type: String, at: Long, payload: String) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = anna.id,
        type = type,
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement(payload),
        deviceId = "s26",
        updatedAt = now,
    )

    /**
     * Frames by hand until [done]: the screen refreshes every 30 s, which an
     * automatic clock would run for ever. The limit is wall time, because the
     * records load on Room's own threads, slowly on a cold start under coverage
     * (more than 30 s on a busy runner). A failure prints what the screen showed.
     */
    private fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + WAIT_LIMIT_NS
        var round = 0
        while (System.nanoTime() < deadline) {
            compose.mainClock.advanceTimeByFrame()
            // Robolectric keeps every trace section a frame opens; without this a long wait runs out of memory.
            ShadowTrace.reset()
            if (done()) return
            // Now and then let the main looper and a pending layout run as well: once in a while the screen's
            // content stayed unlaid while its bars showed the loaded child, until the 120 s ran out.
            if (++round % IDLE_EVERY == 0) {
                shadowOf(Looper.getMainLooper()).idle()
                runCatching { compose.waitForIdle() }
                if (done()) return
            }
            Thread.sleep(20)
        }
        val screen = runCatching { compose.onRoot().printToString() }.getOrDefault("(no screen)")
        fail("waited ${WAIT_LIMIT_NS / 1_000_000_000} s: $what; the screen:\n${screen.take(4000)}\n${stall(done)}")
    }

    /**
     * What held the screen back, for a wait that ran out: the main looper's queue, the threads that load
     * records, and whether one more frame after the looper's own clock moves shows what was awaited.
     */

    // The fields of o that hold an error, read by reflection: Compose keeps a failed composition's error there.
    private fun errorsIn(o: Any): String = generateSequence<Class<*>>(o.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
        .filter { f -> listOf("rror", "xception", "ailed").any { f.name.contains(it) } }
        .joinToString { f ->
            "${f.name}=" + runCatching {
                f.isAccessible = true
                f.get(o).let { v -> if (v is kotlinx.coroutines.flow.StateFlow<*>) v.value else v }.toString().take(400)
            }.getOrElse { "?" }
        }

    private fun stall(done: () -> Boolean): String {
        val looper = shadowOf(Looper.getMainLooper())
        val head = "main looper: idle=${looper.isIdle}, next task in ${looper.nextScheduledTaskTime.toMillis() - android.os.SystemClock.uptimeMillis()} ms; " +
            "probe effect started ${effectsStarted.get()}, ticked ${effectTicks.get()} times; test clock ${compose.mainClock.currentTime} ms"
        val threads = Thread.getAllStackTraces().entries.joinToString("\n") { (t, st) ->
            "STALL-THREAD ${t.name} ${t.state}: " + st.take(8).joinToString(" < ")
        }
        val recomposers = runCatching {
            androidx.compose.runtime.Recomposer.runningRecomposers.value.joinToString("\n") { info ->
                "STALL-RECOMPOSER pendingWork=${info.hasPendingWork} " + errorsIn(info) + " outer: " +
                    (runCatching { info.javaClass.getDeclaredField("this$0").apply { isAccessible = true }.get(info) }.getOrNull()?.let { errorsIn(it) } ?: "-")
            }
        }.getOrElse { "STALL-RECOMPOSER ?: $it" }
        val uncaught = "STALL-UNCAUGHT " + (uncaughtErrors.joinToString(" | ").ifEmpty { "none" })
        val probeShown = runCatching {
            compose.onAllNodes(hasTestTag("probe_shown")).fetchSemanticsNodes().joinToString { n ->
                n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString().orEmpty()
            }
        }.getOrElse { "? $it" }
        val writeLog = "STALL-PROBE shows [$probeShown] after ${effectTicks.get()} ticks; where the probe wrote: " +
            writes.groupingBy { it }.eachCount().entries.joinToString { "${it.key} x${it.value}" }
        compose.mainClock.advanceTimeByFrame()
        val afterFrame = runCatching(done).getOrDefault(false)
        looper.idleFor(java.time.Duration.ofMillis(100))
        compose.mainClock.advanceTimeByFrame()
        runCatching { compose.waitForIdle() }
        val afterLooper = runCatching(done).getOrDefault(false)
        queries.add("---- the wait ran out here; what follows is the test's own direct load ----")
        // Does the database answer the same load right now, outside the screen?
        val t0 = System.nanoTime()
        val direct = runCatching {
            runBlocking { kotlinx.coroutines.withTimeout(10_000) { loadNow(store, now, ZoneOffset.UTC).child?.name } }
        }.fold({ "answered ${it ?: "no child"}" }, { "failed: $it" })
        val directMs = (System.nanoTime() - t0) / 1_000_000
        // A state written but never announced to the composition?
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        runCatching { compose.waitForIdle() }
        val afterApply = runCatching(done).getOrDefault(false)
        // The screen's own 30 s refresh: does a fresh load show it?
        compose.mainClock.advanceTimeBy(31_000)
        looper.idleFor(java.time.Duration.ofMillis(100))
        runCatching { compose.waitForIdle() }
        val afterRefresh = runCatching(done).getOrDefault(false)
        val ticksAfter = effectTicks.get()
        val log = queries.toList()
        val cut = log.indexOfFirst { it.startsWith("----") }.let { if (it < 0) log.size else it }
        val queryLog = "STALL-QUERIES ${log.size} in all, $cut before the wait ran out; the last of those:\n" +
            log.take(cut).takeLast(30).joinToString("\n") { "STALL-Q $it" }
        val title = runCatching { compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().size }.getOrDefault(-1)
        return "STALL $head; one more frame: $afterFrame; after the looper's clock moved 100 ms: $afterLooper; " +
            "direct load: $direct in $directMs ms; after sendApplyNotifications: $afterApply; after a 31 s refresh: $afterRefresh (probe ticks then $ticksAfter); roots: $title; " +
            "on the main thread: ${Looper.myLooper() == Looper.getMainLooper()} ${Thread.currentThread().name}\n$recomposers\n$uncaught\n$writeLog\n$queryLog\n$threads"
    }

    private fun SemanticsNodeInteractionsProvider.waitForTag(tag: String) = waitUntil("a node tagged $tag") { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun SemanticsNodeInteractionsProvider.waitForText(text: String) = waitUntil("the text $text") { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun SemanticsNodeInteractionsProvider.waitForTrue(check: () -> Boolean) = waitUntil("the check", check)

    private fun SemanticsNodeInteractionsProvider.waitForGone(tag: String) = waitUntil("no node tagged $tag") { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty() }

    /**
     * A tap through the node's click action: scrolling there would start an
     * animation, which never ends while the test clock is stopped.
     */
    private fun SemanticsNodeInteraction.tapAction() = performSemanticsAction(SemanticsActions.OnClick)

    private fun showScreen(localOnly: Boolean = false, onConnect: () -> Unit = {}, signedOut: () -> Unit = {}) {
        compose.mainClock.autoAdvance = false
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            uncaughtErrors.add("${t.name}: $e at ${e.stackTrace.take(5).joinToString(" < ")}")
            previous?.uncaughtException(t, e)
        }
        compose.setContent {
            // A probe beside the screen: does any effect of this composition run, and does its delay come back?
            var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                effectsStarted.incrementAndGet()
                while (true) {
                    kotlinx.coroutines.delay(1_000)
                    effectTicks.incrementAndGet()
                    val snap = androidx.compose.runtime.snapshots.Snapshot.current
                    writes.add("${snap.javaClass.simpleName} readOnly=${snap.readOnly} on ${Thread.currentThread().name}")
                    shown += 1
                }
            }
            androidx.compose.material3.Text("probe $shown", modifier = androidx.compose.ui.Modifier.testTag("probe_shown"))
            BabylogTheme {
                NowScreen(
                    store = store,
                    recorder = Recorder(store, "s26", now = { now }),
                    now = { now },
                    signedInAs = "vetal",
                    version = "0.3.0",
                    onSignOut = signedOut,
                    zone = ZoneOffset.UTC,
                    localOnly = localOnly,
                    onConnectServer = onConnect,
                )
            }
        }
    }

    private fun seed() = runBlocking {
        store.saveChild(anna)
        store.saveEvent(ev("diaper", now - 3_600_000, """{"wet":true,"dirty":false}"""))
        store.saveEvent(ev("growth", now - 2 * day, """{"weight_g":4200}"""))
    }

    @Test
    fun theNowTabRecordsFromItsTiles() {
        seed()
        showScreen()
        compose.waitForTag("since_feeding")
        // The feeding tile asks which feeding; the left breast starts a timer, shown as a banner.
        compose.onNodeWithTag("since_feeding").performClick()
        compose.waitForTag("btn_breast_left")
        compose.onNodeWithTag("btn_breast_left").performClick()
        compose.waitForTag("running_feeding")
        compose.onNodeWithTag("stop_feeding").performClick()
        compose.waitForGone("running_feeding")

        // The diaper tile asks what was in it.
        compose.onNodeWithTag("since_diaper").tapAction()
        compose.waitForTag("btn_both")
        compose.onNodeWithTag("btn_both").performClick()
        compose.waitForGone("btn_both")
        // The record is saved after the dialog closes: wait for it.
        compose.waitForTrue { runBlocking { store.day(anna.id, now - day, now + day) }.count { it.type == "diaper" } == 2 }

        // A tap on the next vaccination opens Health.
        compose.onNodeWithTag("next_vaccine").tapAction()
        compose.waitForTag("growth")
        compose.onNodeWithTag("tab_health").assertIsSelected()
        compose.onNodeWithTag("tab_now").performClick()
        compose.waitForTag("since_feeding")
    }

    @Test
    fun aTemperatureGoesInFromItsTileAndShowsInHealth() {
        seed()
        showScreen()
        compose.waitForTag("since_temperature")
        compose.onNodeWithTag("since_temperature_since", useUnmergedTree = true).assertTextEquals("not yet")
        compose.onNodeWithTag("since_temperature").tapAction()
        compose.waitForTag("temp_plus")
        // It starts at the usual 36.6, which reads as normal, not as an illness.
        compose.onNodeWithTag("temp_value").assertTextEquals("36.6 °C")
        compose.onNodeWithTag("temp_level").assertTextEquals("normal")
        // Each step draws before the next: the clock only moves by hand here.
        compose.onNodeWithTag("temp_plus1").tapAction()
        compose.waitForText("37.6 °C")
        compose.onNodeWithTag("temp_plus").tapAction()
        compose.waitForText("37.7 °C")
        compose.onNodeWithTag("temp_plus").tapAction()
        compose.waitForText("37.8 °C")
        compose.onNodeWithTag("temp_value").assertTextEquals("37.8 °C")
        compose.onNodeWithTag("temp_level").assertTextEquals("raised")
        compose.onNodeWithTag("temp_save").tapAction()
        compose.waitForTrue {
            runBlocking { store.ofType(anna.id, "health") }.any {
                it.startedAt == now && it.payload.toString() == """{"kind":"temperature","temperature_c":37.8}"""
            }
        }
        compose.waitForText("37.8 °C · just now")

        compose.onNodeWithTag("tab_health").performClick()
        compose.waitForTag("health_temperature")
        compose.onNodeWithTag("health_temperature").performClick()
        compose.waitForTag("temp_last")
        compose.onNodeWithTag("temp_chart").assertExists()
        compose.onNodeWithTag("temp_period_month").assertExists()

        // A forgotten one: from "Add a record I forgot", it opens with the time picked.
        compose.onNodeWithTag("tab_now").performClick()
        compose.waitForTag("btn_add_past")
        compose.onNodeWithTag("btn_add_past").tapAction()
        compose.waitForTag("add_temperature")
        compose.onNodeWithTag("add_temperature").tapAction()
        compose.waitForTag("temp_value")
        compose.onNodeWithTag("temp_value").assertTextEquals("37.8 °C")
    }

    @Test
    fun pastMeasurementsOpenForAFixWithEveryField() {
        seed()
        showScreen()
        compose.waitForTag("tab_health")
        compose.onNodeWithTag("tab_health").performClick()
        compose.waitForTag("growth_list")
        compose.onNodeWithTag("growth_list_00000000-0000-4000-8000-000000000002").tapAction()
        compose.waitForTag("edit_weight")
        compose.onNodeWithTag("edit_weight").assertTextContains("4200")
        compose.onNodeWithTag("edit_delete").assertExists()
    }

    @Test
    fun aForgottenRecordGoesInFromTheNowTabAndTheDiary() {
        seed()
        showScreen()
        compose.waitForTag("since_feeding")
        compose.onNodeWithTag("btn_add_past").tapAction()
        compose.waitForTag("add_diaper")
        compose.onNodeWithTag("add_diaper").tapAction()
        compose.waitForTag("add_ago_20")
        compose.onNodeWithTag("add_ago_20").tapAction()
        compose.onNodeWithTag("edit_save").tapAction()
        compose.waitForTrue {
            runBlocking { store.day(anna.id, now - day, now + day) }.any { it.type == "diaper" && it.startedAt == now - 20 * 60_000L }
        }
        compose.onNodeWithTag("tab_diary").performClick()
        compose.waitForTag("diary_add")
        compose.onNodeWithTag("diary_add").tapAction()
        compose.waitForTag("add_growth")
        compose.onNodeWithTag("add_when_date").assertExists()
    }

    @Test
    fun theBarHasFiveTabsAndEachShowsItsOwnPart() {
        seed()
        var signedOut = 0
        showScreen { signedOut++ }

        // Now: the time since, and the buttons that record.
        compose.waitForTag("since_feeding")
        compose.waitForTag("tab_now")
        compose.onNodeWithTag("tab_now").assertIsSelected()
        for (t in listOf("Now", "Diary", "Charts", "Health", "More")) compose.onNodeWithText(t).assertIsDisplayed()
        compose.onNodeWithTag("day_bar").assertExists()
        compose.onNodeWithTag("next_vaccine").assertExists()
        compose.onNodeWithTag("chart_feedings").assertDoesNotExist()

        compose.onNodeWithTag("tab_diary").performClick()
        compose.waitForTag("today_totals")
        compose.onNodeWithTag("since_feeding").assertDoesNotExist()
        compose.onNodeWithText("Today").assertExists()
        // Yesterday has nothing; forward again is today, and there is no tomorrow.
        compose.onNodeWithTag("diary_forward").assertIsNotEnabled()
        compose.onNodeWithTag("diary_back").performClick()
        compose.waitForText("Yesterday")
        compose.onNodeWithTag("diary_forward").assertIsEnabled().performClick()
        compose.waitForText("Today")

        compose.onNodeWithTag("tab_charts").performClick()
        compose.waitForTag("chart_feedings")
        compose.onNodeWithTag("hint_charts").assertDoesNotExist()
        compose.onNodeWithTag("chart_diapers").assertExists()
        compose.onNodeWithTag("chart_period_month").performClick()
        compose.onNodeWithTag("tab_charts").assertIsSelected()

        compose.onNodeWithTag("tab_health").performClick()
        compose.waitForTag("growth")
        compose.onNodeWithTag("btn_growth").assertExists()
        compose.onNodeWithTag("hint_growth_who").assertExists()
        compose.onNodeWithTag("health_vaccines").performClick()
        compose.waitForTag("vaccine_plan")
        compose.onNodeWithTag("growth").assertDoesNotExist()
        compose.onNodeWithTag("health_medicine").performClick()
        compose.waitForTag("btn_medicine")
        compose.onNodeWithTag("health_doctor").performClick()
        compose.waitForTag("doctor_pdf")
        compose.onNodeWithTag("contacts").assertExists()

        compose.onNodeWithTag("tab_more").performClick()
        compose.waitForTag("child_row")
        // Girl or boy can be added later, for the WHO percentiles.
        compose.onNodeWithTag("child_edit").tapAction()
        compose.waitForTag("child_sex_female")
        compose.onNodeWithTag("child_sex_male").tapAction()
        compose.onNodeWithTag("child_save").tapAction()
        // The row shows it once the screen has read the change back, so no save is left running.
        compose.waitForText("2026-10-01 · Boy")
        assertEquals("male", runBlocking { store.children() }.single().sex)
        compose.waitForTag("sign_out")
        compose.onNodeWithTag("app_version").assertExists()
        compose.onNodeWithTag("sign_out").tapAction()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1, signedOut)
    }

    @Test
    fun theFirstRunIsThreeStepsThenTheTabs() {
        showScreen()
        compose.waitForTag("onboarding_next")
        compose.onNodeWithTag("onboarding_step_0").assertExists()
        compose.onNodeWithTag("tabs").assertDoesNotExist()
        compose.onNodeWithTag("onboarding_next").performClick()
        compose.waitForTag("child_name")
        compose.onNodeWithTag("onboarding_step_1").assertExists()
        compose.onNodeWithTag("child_save").assertIsNotEnabled()
        compose.onNodeWithTag("child_name").performTextInput("Mila")
        compose.onNodeWithTag("child_birth_date").performTextInput("2026-11-20")
        compose.onNodeWithTag("child_sex_female").tapAction()
        compose.onNodeWithTag("child_save").tapAction()
        compose.waitForTag("onboarding_start")
        compose.onNodeWithTag("onboarding_step_2").assertExists()
        compose.onNodeWithTag("tabs").assertDoesNotExist()
        val saved = runBlocking { store.children() }.single()
        assertEquals("Mila", saved.name)
        assertEquals("2026-11-20", saved.birthDate)
        assertEquals("female", saved.sex)
        compose.onNodeWithTag("onboarding_start").tapAction()
        compose.waitForTag("since_feeding")
        compose.onNodeWithTag("tabs").assertExists()
    }

    @Test
    fun withoutAServerMoreOffersOneAndACopyOfTheData() {
        seed()
        var connect = 0
        showScreen(localOnly = true, onConnect = { connect++ })
        compose.waitForTag("since_feeding")
        // No folder for the copies yet: the Now tab says so, and the line opens More.
        compose.onNodeWithTag("backup_warning").assertExists().tapAction()
        compose.waitForTag("local_only")
        compose.onNodeWithTag("auto_backup").assertExists()
        compose.onNodeWithTag("auto_pick").assertExists()
        compose.onNodeWithTag("language").assertExists()
        compose.onNodeWithTag("language_uk").assertExists()
        compose.onNodeWithTag("backup").assertExists()
        compose.onNodeWithTag("backup_save").assertExists()
        compose.onNodeWithTag("sign_out").assertDoesNotExist()
        compose.onNodeWithTag("child_merge").assertDoesNotExist()
        compose.onNodeWithTag("connect_server").tapAction()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1, connect)
    }

    @Test
    fun theBarPicksATab() {
        var picked: Tab? = null
        compose.setContent { BabylogTheme { TabBar(Tab.HEALTH) { picked = it } } }
        compose.onNodeWithTag("tab_health").assertIsSelected()
        compose.onNodeWithTag("tab_more").performClick()
        assertEquals(Tab.MORE, picked)
    }
}
