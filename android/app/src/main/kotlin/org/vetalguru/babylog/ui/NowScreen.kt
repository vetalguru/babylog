package org.vetalguru.babylog.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.BackupPrefs
import org.vetalguru.babylog.contacts.ContactDialog
import org.vetalguru.babylog.contacts.ContactsCard
import org.vetalguru.babylog.data.InvalidRecordException
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.photos.EventPhotos
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Age
import org.vetalguru.babylog.record.BreastSide
import org.vetalguru.babylog.record.Chart
import org.vetalguru.babylog.record.ChartBlock
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.record.Charts
import org.vetalguru.babylog.record.Day
import org.vetalguru.babylog.record.DayBar
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DayReport
import org.vetalguru.babylog.record.DaySummary
import org.vetalguru.babylog.record.Growth
import org.vetalguru.babylog.record.LatestGrowth
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.Temperature
import org.vetalguru.babylog.record.TimeAgo
import org.vetalguru.babylog.record.TooLongException
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.record.When
import org.vetalguru.babylog.record.WhoCurves
import org.vetalguru.babylog.record.WhoGrowth
import org.vetalguru.babylog.record.latestEnd
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.reminder.MedicineReminderSettings
import org.vetalguru.babylog.reminder.ReminderSettings
import org.vetalguru.babylog.report.DoctorPdf
import org.vetalguru.babylog.report.DoctorReport
import org.vetalguru.babylog.settings.Language
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.ThemeMode
import org.vetalguru.babylog.sync.FolderLink
import org.vetalguru.babylog.sync.FolderPrefs

/** What the "now" screen shows; read from the phone's database. */
data class NowState(
    val child: Child?,
    val latest: Map<String, Event?>,
    val running: List<Event>,
    /** Changes the server has not seen. */
    val pending: Int,
    val today: List<Event> = emptyList(),
    val summary: DaySummary = DaySummary(),
    val contacts: List<Contact> = emptyList(),
    val children: List<Child> = listOfNotNull(child),
    val growth: LatestGrowth = LatestGrowth(),
    val vaccines: List<Event> = emptyList(),
    val nextBreast: String? = null,
    /** The Charts tab for the chosen period. */
    val charts: Charts.Data = Charts.Data(ChartPeriod.WEEK),
    val lastMedicine: String? = null,
    /** What the last solid feeding was, to offer it again. */
    val lastFood: String? = null,
    /** The vaccination plan (MOZ calendar): every routine dose and where it stands. */
    val plan: List<VaccinePlan.Item> = emptyList(),
    /** Percentiles of the latest growth values on the WHO standards; empty without the tables. */
    val percentiles: Map<WhoGrowth.Indicator, Double> = emptyMap(),
    /** Every temperature measured, oldest first. */
    val temperatures: List<Temperature.Reading> = emptyList(),
    /** The growth measurements and the medicines given, newest first, to open and fix. */
    val growthRecords: List<Event> = emptyList(),
    val medicines: List<Event> = emptyList(),
)

suspend fun loadNow(
    store: LocalStore,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    childId: String? = null,
    period: ChartPeriod = ChartPeriod.DEFAULT,
    who: WhoGrowth.Tables = WhoGrowth.Tables(emptyMap()),
    pending: Int = 0,
): NowState {
    val child = store.currentChild(childId) ?: return NowState(null, emptyMap(), emptyList(), pending)
    val latest = listOf("feeding", "sleep", "diaper", "walk").associateWith { store.latest(child.id, it) }
    val day = Day.of(now, zone)
    val today = store.day(child.id, day.start, day.end)
    // The newest feedings are enough for the next breast and the last food; the whole history grows for years.
    val feedings = store.history.recent(child.id, "feeding", BreastSide.RECENT)
    val growthEvents = store.ofType(child.id, "growth")
    val growth = Growth.latest(growthEvents)
    val temperatures = Temperature.readings(store.ofType(child.id, "health"))
    val vaccines = store.ofType(child.id, "vaccine")
    return NowState(
        child,
        latest,
        store.running(child.id),
        pending,
        today,
        Day.summary(today, day.start, day.end, now),
        store.contacts(),
        store.children(),
        growth,
        vaccines.asReversed(),
        BreastSide.next(feedings),
        charts(store, child, Charts.shown(period), growthEvents, temperatures, now, zone).let { c ->
            c.copy(weightCurves = WhoCurves.of(who, WhoGrowth.Indicator.WEIGHT, child.sex, child.birthDate, c.from, c.to, zone))
        },
        store.latest(child.id, "medicine")?.let { nameOf(it) },
        lastFood(feedings),
        VaccinePlan.items(child.birthDate, child.sex, vaccines, now, zone),
        WhoGrowth.percentiles(who, child.sex, child.birthDate, growth, zone),
        temperatures,
        growthEvents.filter { !it.deleted }.sortedByDescending { it.startedAt },
        store.ofType(child.id, "medicine").filter { !it.deleted }.sortedByDescending { it.startedAt },
    )
}

/** The Charts tab: the records of the period, from the later of the birth date and the first record. */
private suspend fun charts(
    store: LocalStore,
    child: Child,
    period: ChartPeriod,
    growth: List<Event>,
    temperatures: List<Temperature.Reading>,
    now: Long,
    zone: ZoneId,
): Charts.Data {
    val first = Charts.firstDay(child.birthDate, store.history.firstStart(child.id), zone) ?: return Charts.Data(period)
    val (start, _) = Charts.span(period, now, zone, first)
    val events = store.day(child.id, start.atStartOfDay(zone).toInstant().toEpochMilli(), Day.of(now, zone).end)
    return Charts.data(period, events, growth, temperatures, first, now, zone)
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
    localOnly: Boolean = false,
    onConnectServer: () -> Unit = {},
    waiting: suspend () -> Int = { 0 },
    folder: FolderLink? = null,
) {
    var state by remember { mutableStateOf<NowState?>(null) }
    // A timer that ran for more than a day, waiting for the person to say when it ended.
    var longTimer by remember { mutableStateOf<Event?>(null) }
    var tick by remember { mutableLongStateOf(now()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources

    var editing by remember { mutableStateOf<Event?>(null) }
    // A record entered afterwards: when (the start offered), the form of the kind picked, and the time for the kinds with their own dialog.
    var adding by remember { mutableStateOf<Long?>(null) }
    var draft by remember { mutableStateOf<Event?>(null) }
    var dialogAt by remember { mutableStateOf<Long?>(null) }
    // null: no dialog; Pair(null, true): a new contact; Pair(c, true): change c.
    var contactDialog by remember { mutableStateOf<Pair<Contact?, Boolean>?>(null) }
    val currentChildId by rememberUpdatedState(childId)
    val currentPeriod by rememberUpdatedState(chartPeriod)
    var addingChild by remember { mutableStateOf(false) }
    val context0 = LocalContext.current
    var folderOn by remember { mutableStateOf(FolderPrefs(context0).address != null) }
    suspend fun refresh() {
        tick = now()
        state = loadNow(store, tick, zone, currentChildId, currentPeriod, who, waiting())
    }
    // One loop loads the screen and keeps it fresh; a new child or period restarts it, so an older load
    // never lands after a newer one and two loads never run at once.
    LaunchedEffect(childId, chartPeriod) {
        while (true) {
            refresh()
            delay(30_000)
        }
    }
    // A running timer shows in the notification shade with a Stop button; Android 13+ asks first, once, at the first timer.
    var notificationsOff by remember { mutableStateOf(!FeedingReminder.allowed(context0)) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notificationsOff = !ok }
    fun timerStarting() {
        val settings = Settings(context0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && notificationsOff && !settings.timerNotificationsAsked) {
            settings.timerNotificationsAsked = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            problem = try {
                block()
                onChanged()
                null
            } catch (e: InvalidRecordException) {
                problemText(res, e.error)
            } catch (e: TooLongException) {
                // Over a day: ask when it ended rather than refuse.
                longTimer = e.event
                null
            }
            refresh()
        }
    }

    // The time for a past record belongs to the one dialog it was picked for.
    LaunchedEffect(dialog) { if (dialog == null) dialogAt = null }
    var tab by rememberSaveable { mutableStateOf(Tab.NOW) }
    var diaryBack by rememberSaveable { mutableIntStateOf(0) }
    // -1 once the app is set up; 0, 1 and 2 are the first-run steps.
    var onboarding by rememberSaveable { mutableIntStateOf(0) }
    var editingChild by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var diary by remember { mutableStateOf<Diary?>(null) }
    var healthPart by rememberSaveable { mutableStateOf(HealthPart.GROWTH) }
    Scaffold(
        topBar = { TopAppBar(title = { ChildTitle(state?.child, tick, zone) }) },
        bottomBar = { if (state?.child != null && onboarding != 2) TabBar(tab) { tab = it } },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val s = state ?: return@Column
            val wide = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            if (s.child == null) {
                // First run: what the app is for, then the child; the tips follow once it is saved.
                if (onboarding == 0) {
                    OnboardingWelcome(wide) { onboarding = 1 }
                } else {
                    OnboardingChild(wide) { name, date, sex ->
                        act {
                            recorder.addChild(name, date, sex)
                            onboarding = 2
                        }
                    }
                    problem?.let { Text(stringResource(R.string.now_problem, it), color = MaterialTheme.colorScheme.error) }
                }
                return@Column
            }
            if (onboarding == 2) {
                OnboardingTips(wide, localOnly) { onboarding = -1 }
                return@Column
            }
            val child = s.child
            if (s.children.size > 1) ChildPicker(wide, s.children, child.id, onPickChild)
            problem?.let { Text(stringResource(R.string.now_problem, it), color = MaterialTheme.colorScheme.error) }
            val context = LocalContext.current
            when (tab) {
                Tab.NOW -> {
                    backupWarning(tick, localOnly && !folderOn)?.let { BackupWarning(wide, stringResource(it)) { tab = Tab.MORE } }
                    for (r in s.running) RunningBanner(wide, r, tick) { act { recorder.stop(r) } }
                    if (s.running.isNotEmpty() && notificationsOff && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Text(
                            stringResource(R.string.timer_no_notifications),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = wide.testTag("timer_no_notifications"),
                        )
                    }
                    @Composable
                    fun tile(m: Modifier, type: String, action: Action, onClick: () -> Unit) {
                        val running = s.running.firstOrNull { it.type == type }
                        val last = s.latest[type]
                        val since = when {
                            running != null -> stringResource(R.string.now_running, TimeAgo.of(tick - running.startedAt).text(res))
                            last != null -> TimeAgo.of(tick - (last.endedAt ?: last.startedAt)).text(res)
                            else -> stringResource(R.string.now_never)
                        }
                        val hint = if (type == "feeding" && running == null && s.nextBreast != null) {
                            stringResource(
                                R.string.now_next_breast,
                                stringResource(if (s.nextBreast == "left") R.string.next_side_left else R.string.next_side_right),
                            )
                        } else {
                            null
                        }
                        ActionTile(m, action, stringResource(typeTitle(type)), since, hint, "since_$type", onClick)
                    }
                    fun toggle(type: String, start: suspend () -> Unit) {
                        val running = s.running.firstOrNull { it.type == type }
                        if (running == null) timerStarting()
                        act { if (running != null) recorder.stop(running) else start() }
                    }
                    Row(wide, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        tile(Modifier.weight(1f), "feeding", Action.FEED) { dialog = "feed_menu" }
                        tile(Modifier.weight(1f), "sleep", Action.SLEEP) { toggle("sleep") { recorder.startSleep(child.id) } }
                    }
                    Row(wide, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        tile(Modifier.weight(1f), "diaper", Action.DIAPER) { dialog = "diaper_menu" }
                        tile(Modifier.weight(1f), "walk", Action.WALK) { toggle("walk") { recorder.startWalk(child.id) } }
                    }
                    val lastTemp = s.temperatures.lastOrNull()
                    ActionTile(
                        wide,
                        Action.HEALTH,
                        stringResource(R.string.now_temperature),
                        lastTemp?.let {
                            Temperature.text(it.celsius, Locale.getDefault()) + " · " + TimeAgo.of(tick - it.at).text(res)
                        } ?: stringResource(R.string.now_never),
                        lastTemp?.let { stringResource(levelRes(Temperature.level(it.celsius))) },
                        "since_temperature",
                    ) { dialog = "temperature" }
                    ButtonRow(wide) {
                        Big(R.string.now_health, "health", Action.HEALTH) { dialog = "health" }
                        Big(R.string.now_medicine, "medicine", Action.HEALTH) { dialog = "medicine" }
                    }
                    OutlinedButton(onClick = { adding = now() }, modifier = wide.testTag("btn_add_past")) {
                        Text(stringResource(R.string.add_past))
                    }
                    val day = Day.of(tick, zone)
                    DayBarCard(
                        wide,
                        DayBar.parts(s.today, day.start, day.end, tick),
                        DayBar.nowAt(day.start, day.end, tick),
                        s.summary,
                        stringResource(R.string.today_totals, s.summary.feedings, durationText(res, s.summary.sleepMs), s.summary.diapers),
                    )
                    nextVaccine(s.plan)?.let { NextVaccineCard(wide, it) { tab = Tab.HEALTH } }
                }

                Tab.DIARY -> {
                    LaunchedEffect(diaryBack, tick, child.id) { diary = loadDiary(store, child.id, diaryBack, tick, zone) }
                    val d = diary?.takeIf { it.daysBack == diaryBack }
                    if (d != null) {
                        DayStepper(wide, d, zone, child.birthDate) { diaryBack = it.coerceAtLeast(0) }
                        OutlinedButton(onClick = {
                            adding = When.start(When.date(d.range.start, zone), now(), zone)
                        }, modifier = wide.testTag("diary_add")) {
                            Text(stringResource(R.string.add_record))
                        }
                        TodayCard(wide, d.events, d.summary, zone, onShare = {
                            val text = DayReport.text(res, child.name, d.range, d.events, d.summary, zone, Locale.getDefault())
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, title = stringResource(R.string.diary_records)) { editing = it }
                    }
                }

                Tab.CHARTS -> ChartsTab(wide, s.charts, zone, tick, onChartPeriod)

                Tab.HEALTH -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (part in HealthPart.entries) {
                            FilterChip(
                                part == healthPart,
                                { healthPart = part },
                                label = { Text(stringResource(part.label)) },
                                modifier = Modifier.testTag("health_${part.name.lowercase()}"),
                            )
                        }
                    }
                    when (healthPart) {
                        HealthPart.GROWTH -> {
                            ButtonRow(wide) { Big(R.string.now_growth, "growth", Action.GROWTH) { dialog = "growth" } }
                            if (s.growth.isEmpty) {
                                EmptyHint(wide, R.string.hint_growth, "hint_growth", Action.GROWTH)
                            } else {
                                GrowthCard(wide, s.growth, zone, s.percentiles)
                                RecordList(wide, R.string.growth_history, s.growthRecords, zone, "growth_list") { editing = it }
                                if (child.sex == null || child.birthDate == null) {
                                    EmptyHint(wide, R.string.hint_growth_who, "hint_growth_who", Action.GROWTH)
                                }
                            }
                        }

                        HealthPart.TEMPERATURE -> TemperatureCard(
                            wide,
                            s.temperatures,
                            tick,
                            zone,
                            agoText = { TimeAgo.of(it).text(res) },
                            onMeasure = { dialog = "temperature" },
                            onOpen = { editing = it },
                        )

                        HealthPart.VACCINES -> {
                            ButtonRow(wide) { Big(R.string.now_vaccine, "vaccine", Action.HEALTH) { dialog = "vaccine" } }
                            if (child.birthDate == null) EmptyHint(wide, R.string.hint_plan, "hint_plan", Action.HEALTH)
                            if (s.plan.isNotEmpty()) {
                                VaccinePlanCard(wide, s.plan) { dose ->
                                    // Often given in the maternity hospital days ago: the form opens on now, with the date to move.
                                    draft = vaccineDraft(child.id, dose.series.code, dose.number, now())
                                }
                            }
                            if (s.vaccines.isNotEmpty()) VaccinesCard(wide, s.vaccines, zone) { editing = it }
                        }

                        HealthPart.MEDICINE -> {
                            ButtonRow(wide) {
                                Big(R.string.now_medicine, "medicine", Action.HEALTH) { dialog = "medicine" }
                                Big(R.string.now_health, "health", Action.HEALTH) { dialog = "health" }
                            }
                            s.lastMedicine?.let {
                                Text(stringResource(R.string.health_last_medicine, it), modifier = Modifier.testTag("last_medicine"))
                            }
                            RecordList(wide, R.string.medicine_history, s.medicines, zone, "medicine_list") { editing = it }
                            MedicineReminderSettings(wide)
                        }

                        HealthPart.DOCTOR -> {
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
                            ContactsCard(wide, s.contacts, onAdd = {
                                contactDialog = null to true
                            }, onEdit = { contactDialog = it to true })
                        }
                    }
                }

                Tab.MORE -> {
                    if (s.pending > 0) {
                        Text(stringResource(R.string.now_pending, s.pending), style = MaterialTheme.typography.bodySmall)
                    }
                    SectionTitle(wide, R.string.more_children)
                    if (editingChild) {
                        ChildForm(wide, child, R.string.child_edit_title, { name, date, sex ->
                            editingChild = false
                            act { recorder.updateChild(child, name, date, sex) }
                        }, onCancel = { editingChild = false })
                    } else {
                        ChildRow(wide, child, tick, zone) { editingChild = true }
                    }
                    if (addingChild) {
                        ChildForm(wide, null, R.string.now_add_child_title, { name, date, sex ->
                            addingChild = false
                            act { onPickChild(recorder.addChild(name, date, sex).id) }
                        }, onCancel = { addingChild = false })
                    } else {
                        TextButton(onClick = { addingChild = true }, modifier = Modifier.testTag("add_child")) {
                            Text(stringResource(R.string.child_add_another))
                        }
                    }
                    if (s.children.size > 1) {
                        TextButton(onClick = { merging = true }, modifier = Modifier.testTag("child_merge")) {
                            Text(stringResource(R.string.child_merge, child.name))
                        }
                    }
                    SectionTitle(wide, R.string.more_reminders)
                    ReminderSettings(wide, feedingReminder, onFeedingReminder)
                    SectionTitle(wide, R.string.more_look)
                    ThemeSettings(wide, themeMode, redNight, onTheme)
                    LanguageCard(wide)
                    SectionTitle(wide, R.string.more_data)
                    BackupCard(wide, store, now, zone, localOnly) { scope.launch { refresh() } }
                    AutoBackupCard(wide, zone) { scope.launch { refresh() } }
                    SectionTitle(wide, R.string.more_account)
                    if (localOnly) {
                        folder?.let { link ->
                            FolderCard(wide, link, zone) {
                                folderOn = FolderPrefs(context0).address != null
                                onChanged()
                                scope.launch { refresh() }
                            }
                        }
                        // One way at a time: a folder, or a server.
                        if (!folderOn) LocalOnlyCard(wide, onConnectServer)
                    } else {
                        Text(stringResource(R.string.home_signed_in_as, signedInAs), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        stringResource(R.string.app_version, version),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("app_version"),
                    )
                    if (!localOnly) {
                        TextButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out")) { Text(stringResource(R.string.sign_out)) }
                    }
                }
            }

            if (merging) {
                val others = s.children.filter { it.id != child.id }
                ChoiceDialog(
                    stringResource(R.string.child_merge_title, child.name),
                    others.map { it.id to it.name },
                    onDismiss = { merging = false },
                ) { id ->
                    merging = false
                    val into = others.first { it.id == id }
                    act {
                        recorder.mergeChild(child, into)
                        onPickChild(into.id)
                    }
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
            // Records near the one in the form, to warn of an overlap.
            val nearby = (s.today + diary?.events.orEmpty()).distinctBy { it.id }
            adding?.let { at ->
                AddRecordDialog(at, zone, now(), onDismiss = { adding = null }) { kind, time ->
                    adding = null
                    val d = draftOf(kind, child.id, time, now())
                    if (d != null) {
                        draft = d
                    } else {
                        dialogAt = time
                        dialog = kind
                    }
                }
            }
            draft?.let { d ->
                EditEventDialog(
                    d,
                    zone,
                    onDismiss = { draft = null },
                    onSave = { start, end, payload ->
                        draft = null
                        act { recorder.add(child.id, d.type, start, end, payload) }
                    },
                    onDelete = { draft = null },
                    now = now,
                    isNew = true,
                    others = nearby,
                )
            }
            editing?.let { e ->
                EditEventDialog(
                    e,
                    zone,
                    now = now,
                    others = nearby,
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
            longTimer?.let { e ->
                LongTimerDialog(e, zone, latestEnd(e, now()), onDismiss = { longTimer = null }) { end ->
                    longTimer = null
                    act { recorder.stop(e, end) }
                }
            }
            when (dialog) {
                "feed_menu" -> ChoiceDialog(
                    stringResource(R.string.now_feed_title),
                    listOf(
                        "breast_left" to stringResource(R.string.now_breast_left),
                        "breast_right" to stringResource(R.string.now_breast_right),
                        "formula" to stringResource(R.string.now_formula),
                        "bottle" to stringResource(R.string.now_bottle),
                        "solid" to stringResource(R.string.now_solid),
                        "pumping" to stringResource(R.string.now_pumping),
                    ),
                    onDismiss = { dialog = null },
                ) { pick ->
                    dialog = when (pick) {
                        "breast_left" -> null.also {
                            timerStarting()
                            act { recorder.startBreast(child.id, Recorder.Side.LEFT) }
                        }

                        "breast_right" -> null.also {
                            timerStarting()
                            act { recorder.startBreast(child.id, Recorder.Side.RIGHT) }
                        }

                        else -> pick
                    }
                }

                "diaper_menu" -> ChoiceDialog(
                    stringResource(R.string.now_diaper_title),
                    listOf(
                        "wet" to stringResource(R.string.now_wet),
                        "dirty" to stringResource(R.string.now_dirty),
                        "both" to stringResource(R.string.now_both),
                    ),
                    onDismiss = { dialog = null },
                ) { pick ->
                    dialog = null
                    act { recorder.diaper(child.id, wet = pick != "dirty", dirty = pick != "wet") }
                }

                "bottle" -> BottleDialog(onDismiss = { dialog = null }) { kind, ml ->
                    dialog = null
                    act { recorder.bottle(child.id, kind, ml) }
                }

                "formula" -> FormulaDialog(onDismiss = { dialog = null }) { ml ->
                    dialog = null
                    act { recorder.bottle(child.id, Recorder.Bottle.FORMULA, ml) }
                }

                "solid" -> SolidDialog(s.lastFood, onDismiss = { dialog = null }) { food ->
                    dialog = null
                    act { recorder.solid(child.id, food) }
                }

                "pumping" -> PumpingDialog(onDismiss = { dialog = null }) { ml, side ->
                    val at = dialogAt
                    dialog = null
                    act { recorder.pumping(child.id, ml, side, at) }
                }

                "temperature" -> TemperatureDialog(
                    s.temperatures.lastOrNull()?.celsius ?: Temperature.USUAL,
                    dialogAt ?: now(),
                    now(),
                    zone,
                    onDismiss = { dialog = null },
                ) { at, celsius ->
                    dialog = null
                    act { recorder.temperature(child.id, celsius, at) }
                }

                "health" -> HealthDialog(onDismiss = { dialog = null }) { kind, temp, note ->
                    dialog = null
                    act { recorder.health(child.id, kind, temp, note) }
                }

                "medicine" -> MedicineDialog(s.lastMedicine, onDismiss = { dialog = null }) { name, amount, note ->
                    val at = dialogAt
                    dialog = null
                    act { recorder.medicine(child.id, name, amount, note, at) }
                }

                "vaccine" -> VaccineDialog(onDismiss = { dialog = null }) { name, dose, note ->
                    val at = dialogAt
                    dialog = null
                    act { recorder.vaccine(child.id, name, dose, note, at) }
                }

                "growth" -> GrowthDialog(onDismiss = { dialog = null }) { weight, length, head ->
                    val at = dialogAt
                    dialog = null
                    act { recorder.growth(child.id, weight, length, head, at) }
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

/** The app's language: as on the phone, Russian, Ukrainian or English; the screen redraws in it at once. */
@Composable
private fun LanguageCard(modifier: Modifier) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(Language.current(context)) }
    Card(modifier.testTag("language")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleMedium)
            for (row in Language.tags.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tag in row) {
                        FilterChip(
                            current == tag,
                            {
                                current = tag
                                Language.apply(context, tag, context as? Activity)
                            },
                            label = { Text(Language.names[tag] ?: stringResource(R.string.language_system)) },
                            modifier = Modifier.testTag("language_${tag.ifEmpty { "system" }}"),
                        )
                    }
                }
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

/** The parts of the Health tab. */

// The most a bottle can hold, as the server takes it.
private const val MAX_BOTTLE_ML = 500

enum class HealthPart(val label: Int) {
    GROWTH(R.string.health_growth),
    TEMPERATURE(R.string.health_temp),
    VACCINES(R.string.health_vaccines),
    MEDICINE(R.string.health_medicine),
    DOCTOR(R.string.health_doctor),
}

/** A small heading over a group of settings. */
@Composable
private fun SectionTitle(modifier: Modifier, label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 8.dp),
    )
}

/** The warning for the Now tab when copies are not being saved; read again each [tick]. */
@Composable
private fun backupWarning(tick: Long, onlyHere: Boolean): Int? {
    val context = LocalContext.current
    val prefs = remember { BackupPrefs(context) }
    return tick.let {
        when {
            prefs.folder != null && prefs.problem != null -> R.string.warn_failed
            prefs.folder != null && prefs.drop != null -> R.string.warn_drop
            onlyHere && prefs.folder == null -> R.string.warn_no_folder
            else -> null
        }
    }
}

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

/** Without a server: what works, what doesn't, and the way to connect one. */
@Composable
private fun LocalOnlyCard(modifier: Modifier, onConnect: () -> Unit) {
    Card(modifier.testTag("local_only")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.local_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.local_text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onConnect, modifier = Modifier.testTag("connect_server")) { Text(stringResource(R.string.local_connect)) }
        }
    }
}

/** The bar's title: the child's name and, smaller, the age in brackets, read again each [tick]. */
@Composable
internal fun ChildTitle(child: Child?, tick: Long, zone: ZoneId) {
    if (child == null) {
        Text(stringResource(R.string.app_name))
        return
    }
    val age = Age.label(LocalContext.current.resources, child.birthDate, tick, zone)
    Text(
        buildAnnotatedString {
            append(child.name)
            if (age != null) withStyle(MaterialTheme.typography.titleSmall.toSpanStyle()) { append(" $age") }
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("child_title"),
    )
}

/** The current child in one line, with a button to change it. */
@Composable
private fun ChildRow(modifier: Modifier, child: Child, tick: Long, zone: ZoneId, onEdit: () -> Unit) {
    val sex = when (child.sex) {
        "female" -> stringResource(R.string.child_sex_female)
        "male" -> stringResource(R.string.child_sex_male)
        else -> null
    }
    Card(modifier.testTag("child_row")) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    Age.withName(LocalContext.current.resources, child.name, child.birthDate, tick, zone),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    listOfNotNull(child.birthDate, sex).joinToString(" · ").ifEmpty { stringResource(R.string.child_no_details) },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onEdit, modifier = Modifier.testTag("child_edit")) { Text(stringResource(R.string.child_edit)) }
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
                MlPicker(ml, { ml = it }, "bottle_ml")
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(kind, ml.toIntOrNull() ?: 0) },
                enabled = (ml.toIntOrNull() ?: 0) in 1..MAX_BOTTLE_ML,
                modifier = Modifier.testTag("bottle_save"),
            ) {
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
