package org.vetalguru.babylog.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.contacts.ContactDialog
import org.vetalguru.babylog.contacts.ContactsCard
import org.vetalguru.babylog.data.InvalidRecordException
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.photos.EventPhotos
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.BreastSide
import org.vetalguru.babylog.record.Chart
import org.vetalguru.babylog.record.ChartBlock
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.record.Day
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DayReport
import org.vetalguru.babylog.record.DaySummary
import org.vetalguru.babylog.record.Growth
import org.vetalguru.babylog.record.LatestGrowth
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.TimeAgo
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.record.WhoGrowth
import org.vetalguru.babylog.reminder.MedicineReminderSettings
import org.vetalguru.babylog.reminder.ReminderSettings
import org.vetalguru.babylog.report.DoctorPdf
import org.vetalguru.babylog.report.DoctorReport
import org.vetalguru.babylog.settings.ThemeMode

/** What the "now" screen shows; read from the phone's database. */
data class NowState(
    val child: Child?,
    val latest: Map<String, Event?>,
    val running: List<Event>,
    val pending: Int,
    val today: List<Event> = emptyList(),
    val summary: DaySummary = DaySummary(),
    val contacts: List<Contact> = emptyList(),
    val children: List<Child> = listOfNotNull(child),
    val growth: LatestGrowth = LatestGrowth(),
    val vaccines: List<Event> = emptyList(),
    val nextBreast: String? = null,
    val week: List<Pair<DayRange, DaySummary>> = emptyList(),
    /** The chart's rows for the chosen period, oldest first. */
    val weeks: List<ChartBlock> = emptyList(),
    val lastMedicine: String? = null,
    /** What the last solid feeding was, to offer it again. */
    val lastFood: String? = null,
    /** The vaccination plan (MOZ calendar): every routine dose and where it stands. */
    val plan: List<VaccinePlan.Item> = emptyList(),
    /** Percentiles of the latest growth values on the WHO standards; empty without the tables. */
    val percentiles: Map<WhoGrowth.Indicator, Double> = emptyMap(),
)

suspend fun loadNow(
    store: LocalStore,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    childId: String? = null,
    period: ChartPeriod = ChartPeriod.DEFAULT,
    who: WhoGrowth.Tables = WhoGrowth.Tables(emptyMap()),
): NowState {
    val child = store.currentChild(childId) ?: return NowState(null, emptyMap(), emptyList(), store.pendingEvents().size)
    val latest = listOf("feeding", "sleep", "diaper", "walk").associateWith { store.latest(child.id, it) }
    val day = Day.of(now, zone)
    val today = store.day(child.id, day.start, day.end)
    val feedings = store.ofType(child.id, "feeding")
    val growth = Growth.latest(store.ofType(child.id, "growth"))
    val vaccines = store.ofType(child.id, "vaccine")
    return NowState(
        child,
        latest,
        store.running(child.id),
        store.pendingEvents().size + store.pendingChildren().size + store.pendingContacts().size + store.pendingPhotos().size,
        today,
        Day.summary(today, day.start, day.end, now),
        store.contacts(),
        store.children(),
        growth,
        vaccines.asReversed(),
        BreastSide.next(feedings),
        Day.week(now, zone).let { w -> Day.weekSummary(store.day(child.id, w.first().start, w.last().end), now, zone) },
        chart(store, child, period, now, zone),
        store.latest(child.id, "medicine")?.let { nameOf(it) },
        lastFood(feedings),
        VaccinePlan.items(child.birthDate, child.sex, vaccines, now, zone),
        WhoGrowth.percentiles(who, child.sex, child.birthDate, growth, zone),
    )
}

/** The chart's rows: for the whole history, from the birth date or the first record. */
private suspend fun chart(store: LocalStore, child: Child, period: ChartPeriod, now: Long, zone: ZoneId): List<ChartBlock> {
    val end = Day.of(now, zone).end
    if (period == ChartPeriod.ALL) {
        val all = store.day(child.id, 0, end)
        return Chart.summaries(all, period, now, zone, Chart.firstDay(child.birthDate, all, zone))
    }
    val first = Chart.blocks(period, now, zone, null).first().first.start
    return Chart.summaries(store.day(child.id, first, end), period, now, zone, null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowScreen(
    store: LocalStore,
    recorder: Recorder,
    now: () -> Long,
    signedInAs: String,
    version: String,
    onSignOut: () -> Unit,
    onChanged: () -> Unit = {},
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    redNight: Boolean = false,
    onTheme: (ThemeMode, Boolean) -> Unit = { _, _ -> },
    zone: ZoneId = ZoneId.systemDefault(),
    photoFiles: PhotoFiles? = null,
    feedingReminder: Int = 0,
    onFeedingReminder: (Int) -> Unit = {},
    childId: String? = null,
    onPickChild: (String) -> Unit = {},
    chartPeriod: ChartPeriod = ChartPeriod.DEFAULT,
    onChartPeriod: (ChartPeriod) -> Unit = {},
    who: WhoGrowth.Tables = WhoGrowth.Tables(emptyMap()),
) {
    var state by remember { mutableStateOf<NowState?>(null) }
    var tick by remember { mutableLongStateOf(now()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources

    var editing by remember { mutableStateOf<Event?>(null) }
    // null: no dialog; Pair(null, true): a new contact; Pair(c, true): change c.
    var contactDialog by remember { mutableStateOf<Pair<Contact?, Boolean>?>(null) }
    val currentChildId by rememberUpdatedState(childId)
    val currentPeriod by rememberUpdatedState(chartPeriod)
    var addingChild by remember { mutableStateOf(false) }
    suspend fun refresh() {
        tick = now()
        state = loadNow(store, tick, zone, currentChildId, currentPeriod, who)
    }
    LaunchedEffect(childId, chartPeriod) { refresh() }
    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(30_000)
        }
    }
    fun act(block: suspend () -> Unit) {
        scope.launch {
            problem = try {
                block()
                onChanged()
                null
            } catch (e: InvalidRecordException) {
                "${e.error.field}: ${e.error.message}"
            }
            refresh()
        }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.NOW) }
    Scaffold(
        topBar = { TopAppBar(title = { Text(state?.child?.name ?: stringResource(R.string.app_name)) }) },
        bottomBar = { if (state?.child != null) TabBar(tab) { tab = it } },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val s = state ?: return@Column
            val wide = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            if (s.child == null) {
                AddChild(wide) { name, date -> act { recorder.addChild(name, date) } }
                return@Column
            }
            val child = s.child
            if (s.children.size > 1) ChildPicker(wide, s.children, child.id, onPickChild)
            problem?.let { Text(stringResource(R.string.now_problem, it), color = MaterialTheme.colorScheme.error) }
            val context = LocalContext.current
            when (tab) {
                Tab.NOW -> {
                    for (type in listOf("feeding", "sleep", "diaper", "walk")) {
                        val running = s.running.firstOrNull { it.type == type }
                        val last = s.latest[type]
                        val accent = actionColor(Palette.actionOf(type) ?: Action.FEED)
                        Card(modifier = wide.testTag("since_$type")) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(width = 6.dp, height = 44.dp).background(accent, RoundedCornerShape(3.dp)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(typeTitle(type)), style = MaterialTheme.typography.titleMedium)
                                    val text = when {
                                        running != null -> stringResource(
                                            R.string.now_running,
                                            TimeAgo.of(tick - running.startedAt).text(res),
                                        )

                                        last != null -> TimeAgo.of(tick - (last.endedAt ?: last.startedAt)).text(res)

                                        else -> stringResource(R.string.now_never)
                                    }
                                    Text(text, style = MaterialTheme.typography.headlineSmall)
                                    if (type == "feeding" && running == null && s.nextBreast != null) {
                                        Text(
                                            stringResource(
                                                R.string.now_next_breast,
                                                stringResource(
                                                    if (s.nextBreast ==
                                                        "left"
                                                    ) {
                                                        R.string.next_side_left
                                                    } else {
                                                        R.string.next_side_right
                                                    },
                                                ),
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.testTag("next_breast"),
                                        )
                                    }
                                }
                                if (running != null) {
                                    Button(onClick = { act { recorder.stop(running) } }, modifier = Modifier.testTag("stop_$type")) {
                                        Text(stringResource(R.string.now_stop))
                                    }
                                }
                            }
                        }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_breast_left, "breast_left", Action.FEED) {
                            act { recorder.startBreast(child.id, Recorder.Side.LEFT) }
                        }
                        Big(R.string.now_breast_right, "breast_right", Action.FEED) {
                            act { recorder.startBreast(child.id, Recorder.Side.RIGHT) }
                        }
                        Big(R.string.now_bottle, "bottle", Action.FEED) { dialog = "bottle" }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_solid, "solid", Action.FEED) { dialog = "solid" }
                        Big(R.string.now_pumping, "pumping", Action.FEED) { dialog = "pumping" }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_sleep, "sleep", Action.SLEEP) { act { recorder.startSleep(child.id) } }
                        Big(R.string.now_walk, "walk", Action.WALK) { act { recorder.startWalk(child.id) } }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_health, "health", Action.HEALTH) { dialog = "health" }
                        Big(R.string.now_growth, "growth", Action.GROWTH) { dialog = "growth" }
                        Big(R.string.now_vaccine, "vaccine", Action.HEALTH) { dialog = "vaccine" }
                        Big(R.string.now_medicine, "medicine", Action.HEALTH) { dialog = "medicine" }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_wet, "wet", Action.DIAPER) { act { recorder.diaper(child.id, wet = true, dirty = false) } }
                        Big(R.string.now_dirty, "dirty", Action.DIAPER) { act { recorder.diaper(child.id, wet = false, dirty = true) } }
                        Big(R.string.now_both, "both", Action.DIAPER) { act { recorder.diaper(child.id, wet = true, dirty = true) } }
                    }
                }

                Tab.DIARY -> {
                    TodayCard(wide, s.today, s.summary, zone, onShare = {
                        val text = DayReport.text(res, child.name, Day.of(tick, zone), s.today, s.summary, zone, Locale.getDefault())
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { editing = it }
                }

                Tab.CHARTS -> {
                    if (s.week.isNotEmpty()) WeekCard(wide, s.week, zone)
                    if (s.weeks.isNotEmpty()) WeeksCard(wide, s.weeks, zone, chartPeriod, onChartPeriod)
                }

                Tab.HEALTH -> {
                    ButtonRow(wide) {
                        Big(R.string.now_growth, "growth", Action.GROWTH) { dialog = "growth" }
                        Big(R.string.now_vaccine, "vaccine", Action.HEALTH) { dialog = "vaccine" }
                    }
                    ButtonRow(wide) {
                        Big(R.string.now_medicine, "medicine", Action.HEALTH) { dialog = "medicine" }
                        Big(R.string.now_health, "health", Action.HEALTH) { dialog = "health" }
                    }
                    if (!s.growth.isEmpty) GrowthCard(wide, s.growth, zone, s.percentiles)
                    if (s.plan.isNotEmpty()) {
                        VaccinePlanCard(wide, s.plan) { dose -> act { recorder.vaccine(child.id, dose.series.code, dose.number, null) } }
                    }
                    if (s.vaccines.isNotEmpty()) VaccinesCard(wide, s.vaccines, zone) { editing = it }
                    TextButton(
                        onClick = {
                            scope.launch {
                                val at = now()
                                val locale = Locale.getDefault()
                                val input = DoctorReport.read(store, child, at, zone)
                                val file = withContext(Dispatchers.IO) {
                                    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toString()
                                    DoctorPdf.file(context, child.name, day).also {
                                        DoctorPdf.write(
                                            it,
                                            DoctorReport.title(res, child, at, zone, locale),
                                            DoctorReport.sections(res, input, at, zone, locale),
                                        )
                                    }
                                }
                                context.startActivity(DoctorPdf.shareIntent(context, file))
                            }
                        },
                        modifier = Modifier.testTag("doctor_pdf"),
                    ) { Text(stringResource(R.string.report_button)) }
                }

                Tab.MORE -> {
                    ContactsCard(wide, s.contacts, onAdd = { contactDialog = null to true }, onEdit = { contactDialog = it to true })
                    if (s.pending > 0) {
                        Text(stringResource(R.string.now_pending, s.pending), style = MaterialTheme.typography.bodySmall)
                    }
                    if (addingChild) {
                        AddChild(wide) { name, date ->
                            addingChild = false
                            act { onPickChild(recorder.addChild(name, date).id) }
                        }
                    } else {
                        TextButton(onClick = { addingChild = true }, modifier = Modifier.testTag("add_child")) {
                            Text(stringResource(R.string.child_add_another))
                        }
                    }
                    ReminderSettings(wide, feedingReminder, onFeedingReminder)
                    MedicineReminderSettings(wide)
                    ThemeSettings(wide, themeMode, redNight, onTheme)
                    Text(stringResource(R.string.home_signed_in_as, signedInAs), style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(R.string.app_version, version),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("app_version"),
                    )
                    TextButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out")) { Text(stringResource(R.string.sign_out)) }
                }
            }

            contactDialog?.let { (existing, _) ->
                ContactDialog(
                    existing,
                    onDismiss = { contactDialog = null },
                    onSave = { name, role, phone, telegram, note ->
                        contactDialog = null
                        act { recorder.saveContact(existing, name, role, phone, telegram, note) }
                    },
                    onDelete = {
                        contactDialog = null
                        existing?.let { c -> act { recorder.deleteContact(c) } }
                    },
                )
            }
            editing?.let { e ->
                EditEventDialog(
                    e,
                    zone,
                    onDismiss = { editing = null },
                    onSave = { start, end, payload ->
                        editing = null
                        act { recorder.edit(e, start, end, payload) }
                    },
                    onDelete = {
                        editing = null
                        act { recorder.delete(e) }
                    },
                    photos = { photoFiles?.let { EventPhotos(e.id, store, recorder, it, onChanged) } },
                )
            }
            when (dialog) {
                "bottle" -> BottleDialog(onDismiss = { dialog = null }) { kind, ml ->
                    dialog = null
                    act { recorder.bottle(child.id, kind, ml) }
                }

                "solid" -> SolidDialog(s.lastFood, onDismiss = { dialog = null }) { food ->
                    dialog = null
                    act { recorder.solid(child.id, food) }
                }

                "pumping" -> PumpingDialog(onDismiss = { dialog = null }) { ml, side ->
                    dialog = null
                    act { recorder.pumping(child.id, ml, side) }
                }

                "health" -> HealthDialog(onDismiss = { dialog = null }) { kind, temp, note ->
                    dialog = null
                    act { recorder.health(child.id, kind, temp, note) }
                }

                "medicine" -> MedicineDialog(s.lastMedicine, onDismiss = { dialog = null }) { name, amount, note ->
                    dialog = null
                    act { recorder.medicine(child.id, name, amount, note) }
                }

                "vaccine" -> VaccineDialog(onDismiss = { dialog = null }) { name, dose, note ->
                    dialog = null
                    act { recorder.vaccine(child.id, name, dose, note) }
                }

                "growth" -> GrowthDialog(onDismiss = { dialog = null }) { weight, length, head ->
                    dialog = null
                    act { recorder.growth(child.id, weight, length, head) }
                }
            }
        }
    }
}

@Composable
private fun ThemeSettings(modifier: Modifier, mode: ThemeMode, redNight: Boolean, onTheme: (ThemeMode, Boolean) -> Unit) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.theme_title), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((m, label) in listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark,
                )) {
                    FilterChip(
                        mode == m,
                        { onTheme(m, redNight) },
                        label = { Text(stringResource(label)) },
                        modifier = Modifier.testTag("theme_${m.name.lowercase()}"),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.theme_red_night))
                    Text(stringResource(R.string.theme_red_night_hint), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = redNight, onCheckedChange = { onTheme(mode, it) }, modifier = Modifier.testTag("red_night"))
            }
        }
    }
}

/** One chip per child; the chosen one is what the screen, the widget and the reminder show. */
@Composable
fun ChildPicker(modifier: Modifier, children: List<Child>, current: String, onPick: (String) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in children) {
            FilterChip(c.id == current, { onPick(c.id) }, label = { Text(c.name) }, modifier = Modifier.testTag("child_${c.id}"))
        }
    }
}

@Composable
private fun ButtonRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun RowScope.Big(label: Int, tag: String, action: Action, onClick: () -> Unit) {
    val color = actionColor(action)
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("btn_$tag"),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = color.copy(alpha = TILE_ALPHA),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(stringResource(label), maxLines = 1)
    }
}

private const val TILE_ALPHA = 0.18f

/** The screen's five parts, in the order of the bottom bar. */
enum class Tab(val label: Int, val tag: String) {
    NOW(R.string.tab_now, "tab_now"),
    DIARY(R.string.tab_diary, "tab_diary"),
    CHARTS(R.string.tab_charts, "tab_charts"),
    HEALTH(R.string.tab_health, "tab_health"),
    MORE(R.string.tab_more, "tab_more"),
    ;

    val icon get() = when (this) {
        NOW -> TabIcons.now
        DIARY -> TabIcons.diary
        CHARTS -> TabIcons.charts
        HEALTH -> TabIcons.health
        MORE -> TabIcons.more
    }
}

/** The bottom bar: always the same five tabs, each with an icon and a word. */
@Composable
fun TabBar(current: Tab, onPick: (Tab) -> Unit) {
    NavigationBar(Modifier.testTag("tabs")) {
        for (t in Tab.entries) {
            NavigationBarItem(
                selected = t == current,
                onClick = { onPick(t) },
                icon = { Icon(t.icon, contentDescription = null) },
                label = { Text(stringResource(t.label), maxLines = 1) },
                modifier = Modifier.testTag(t.tag),
            )
        }
    }
}

@Composable
private fun AddChild(modifier: Modifier, onSave: (String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.now_add_child_title), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            name,
            { name = it },
            label = { Text(stringResource(R.string.now_child_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("child_name"),
        )
        OutlinedTextField(
            date,
            { date = it },
            label = { Text(stringResource(R.string.now_birth_date)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("child_birth_date"),
        )
        Button(onClick = { onSave(name, date.trim().ifEmpty { null }) }, modifier = Modifier.testTag("child_save")) {
            Text(stringResource(R.string.now_save))
        }
    }
}

@Composable
private fun BottleDialog(onDismiss: () -> Unit, onSave: (Recorder.Bottle, Int) -> Unit) {
    var kind by remember { mutableStateOf(Recorder.Bottle.BREAST_MILK) }
    var ml by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_bottle)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        kind == Recorder.Bottle.BREAST_MILK,
                        { kind = Recorder.Bottle.BREAST_MILK },
                        label = { Text(stringResource(R.string.bottle_breast_milk)) },
                    )
                    FilterChip(
                        kind == Recorder.Bottle.FORMULA,
                        { kind = Recorder.Bottle.FORMULA },
                        label = { Text(stringResource(R.string.bottle_formula)) },
                    )
                }
                OutlinedTextField(
                    ml,
                    { v -> ml = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.bottle_ml)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.testTag("bottle_ml"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(kind, ml.toIntOrNull() ?: 0) }, modifier = Modifier.testTag("bottle_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
private fun HealthDialog(onDismiss: () -> Unit, onSave: (String, Double?, String?) -> Unit) {
    val kinds = listOf(
        "rash" to R.string.health_rash,
        "fever" to R.string.health_fever,
        "vomiting" to R.string.health_vomiting,
        "cough" to R.string.health_cough,
        "other" to R.string.health_other,
    )
    var kind by remember { mutableStateOf("rash") }
    var temp by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_health)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in kinds.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((k, label) in row) FilterChip(kind == k, { kind = k }, label = { Text(stringResource(label)) })
                    }
                }
                OutlinedTextField(
                    temp,
                    { v -> temp = v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(4) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.health_temperature)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(note, { note = it.take(2000) }, label = { Text(stringResource(R.string.health_note)) })
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(kind, temp.toDoubleOrNull(), note) }, modifier = Modifier.testTag("health_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}
