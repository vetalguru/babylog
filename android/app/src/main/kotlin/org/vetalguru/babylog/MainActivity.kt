package org.vetalguru.babylog

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.backup.BackupPrefs
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Rules
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.WhoGrowth
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.reminder.MedicineReminder
import org.vetalguru.babylog.reminder.VaccineReminder
import org.vetalguru.babylog.settings.Language
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn
import org.vetalguru.babylog.sync.FolderLink
import org.vetalguru.babylog.sync.Remote
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.BackupSetupScreen
import org.vetalguru.babylog.ui.FolderSetupScreen
import org.vetalguru.babylog.ui.NowScreen
import org.vetalguru.babylog.ui.SignInScreen
import org.vetalguru.babylog.widget.BabyWidget

class MainActivity : ComponentActivity() {
    private val db by lazy { BabyDatabase.get(applicationContext) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppInfo.current().display(BuildConfig.DEBUG)
        val settings = Settings(applicationContext)
        val clock = { System.currentTimeMillis() }
        val store = LocalStore(db, clock)
        val photoFiles = PhotoFiles.of(applicationContext)
        val recorder = Recorder(store, clock, photoFiles = photoFiles)
        // The records of an older version come over to the library now, not at the first tap.
        lifecycleScope.launch { store.prepare() }
        // Plain HTTP to any host only in debug builds (the emulator's test server); release builds allow it to home-network addresses.
        val signIn = SignIn(
            settings,
            allowHttp = BuildConfig.DEBUG,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(Rules.MAX_TEXT),
        )

        // Sync in the background: soon after each change, at start and after
        // sign-in, and every 15 minutes; WorkManager waits for a network.
        fun syncNow() {
            BabyWidget.refresh(applicationContext)
            FeedingReminder.reschedule(applicationContext)
            MedicineReminder.reschedule(applicationContext)
            VaccineReminder.reschedule(applicationContext)
            // The automatic copy, if a folder was picked: a minute after the change.
            AutoBackupWorker.soon(applicationContext)
            if (!Remote.isOn(applicationContext)) return
            SyncWorker.schedulePeriodic(applicationContext)
            SyncWorker.syncSoon(applicationContext)
        }
        syncNow()

        setContent { App(settings, store, recorder, photoFiles, signIn, clock, version, ::syncNow) }
    }
}

/** The app's screens: sign-in, then the "now" screen; the settings kept in [settings]. */
@Composable
private fun App(
    settings: Settings,
    store: LocalStore,
    recorder: Recorder,
    photoFiles: PhotoFiles,
    signIn: SignIn,
    clock: () -> Long,
    version: String,
    syncNow: () -> Unit,
) {
    val app = LocalContext.current.applicationContext
    var themeMode by remember { mutableStateOf(settings.themeMode) }
    var redNight by remember { mutableStateOf(settings.redNight) }
    var reminder by remember { mutableStateOf(settings.feedingReminderMinutes) }
    var childId by remember { mutableStateOf(settings.currentChildId) }
    var localOnly by remember { mutableStateOf(settings.localOnly) }
    var connecting by remember { mutableStateOf(false) }
    // The first start with a folder on a NAS instead of a server.
    var choosingFolder by remember { mutableStateOf(false) }
    val folder = remember { FolderLink(app, store, photoFiles) }
    val scope = rememberCoroutineScope()
    val backupPrefs = remember { BackupPrefs(app) }
    var backupAsked by remember { mutableStateOf(backupPrefs.asked || backupPrefs.folder != null) }
    var chartPeriod by remember { mutableStateOf(settings.chartPeriod) }
    // The WHO growth tables, when the build has them (third_party/who-growth).
    val who = remember { WhoGrowth.load { name -> runCatching { app.assets.open(name) }.getOrNull() } }
    BabylogTheme(themeMode, redNight) {
        var session by remember { mutableStateOf(settings.session) }
        val s = session
        if (s == null && !localOnly && choosingFolder) {
            FolderSetupScreen(folder, onCancel = { choosingFolder = false }) {
                settings.localOnly = true
                localOnly = true
                choosingFolder = false
                syncNow()
            }
        } else if ((s == null && !localOnly) || connecting) {
            // First start: this phone only, or a server. Later, from More: connect one;
            // the records made on this phone are still waiting and go up with the first sync.
            SignInScreen(
                signIn,
                settings.lastServerUrl ?: "",
                onLocal = if (connecting) {
                    null
                } else {
                    {
                        settings.localOnly = true
                        localOnly = true
                    }
                },
                onFolder = { choosingFolder = true },
                onCancel = if (connecting) ({ connecting = false }) else null,
            ) {
                settings.localOnly = false
                localOnly = false
                connecting = false
                session = settings.session
                syncNow()
            }
        } else if (s == null && !backupAsked) {
            // Without a server: where the copies go, and the newest one loaded after a new install.
            BackupSetupScreen {
                backupAsked = true
                syncNow()
            }
        } else {
            NowScreen(
                store = store, recorder = recorder, now = clock, photoFiles = photoFiles,
                signedInAs = s?.user?.displayName.orEmpty(), version = version,
                localOnly = s == null,
                waiting = { if (s == null) 0 else Remote.of(app, store)?.unsent() ?: 0 },
                folder = folder,
                onConnectServer = { connecting = true },
                onSignOut = {
                    SyncWorker.cancelAll(app)
                    val server = Remote.of(app, store)
                    settings.signOut()
                    session = null
                    scope.launch { server?.forget() }
                },
                onChanged = { syncNow() },
                themeMode = themeMode,
                redNight = redNight,
                childId = childId,
                chartPeriod = chartPeriod,
                onChartPeriod = { p ->
                    settings.chartPeriod = p
                    chartPeriod = p
                },
                who = who,
                onPickChild = { id ->
                    settings.currentChildId = id
                    childId = id
                    BabyWidget.refresh(app)
                    FeedingReminder.reschedule(app)
                    MedicineReminder.reschedule(app)
                    VaccineReminder.reschedule(app)
                },
                feedingReminder = reminder,
                onFeedingReminder = { minutes ->
                    settings.feedingReminderMinutes = minutes
                    reminder = minutes
                    FeedingReminder.reschedule(app)
                },
                onTheme = { m, r ->
                    settings.themeMode = m
                    settings.redNight = r
                    themeMode = m
                    redNight = r
                },
            )
        }
    }
}
