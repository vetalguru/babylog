package org.vetalguru.babylog.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.ui.VaccinePlanCard

@RunWith(AndroidJUnit4::class)
class VaccineReminderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private fun at(s: String) = Instant.parse(s).toEpochMilli()
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private val settings by lazy { Settings(context) }

    @Before
    fun open() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { at("2026-12-23T07:00:00Z") }
        settings.remindedVaccines = emptySet()
        settings.vaccineReminder = true
    }

    @After fun close() = db.close()

    private fun shown() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private var n = 0

    private suspend fun given(name: String, t: Long) {
        store.saveEvent(
            Event(
                id = "00000000-0000-4000-8000-%012d".format(++n),
                childId = kid,
                type = "vaccine",
                startedAt = t,
                endedAt = t,
                payload = Json.parseToJsonElement("""{"name":"$name"}"""),
                deviceId = "s26",
                updatedAt = t,
            ),
        )
    }

    @Test
    fun remindsOnceForEachDoseThatComesDue() = runTest {
        store.saveChild(Child(id = kid, name = "Sofiia", birthDate = "2026-10-01", deviceId = "s26", updatedAt = at("2026-12-22T00:00:00Z")))
        given("BCG", at("2026-10-03T08:00:00Z"))
        val ten = at("2026-12-23T08:00:00Z") // 10:00 Kyiv; the first six-in-one dose is due since Dec 1
        assertEquals(true, VaccineReminder.remindIfDue(context, store, ten, kyiv))
        val n = shown().single()
        assertEquals("Vaccination due for Sofiia", n.extras.getString("android.title"))
        assertEquals("DTaP-IPV-Hib-HepB, dose 1", n.extras.getCharSequence("android.text").toString())
        assertEquals(VaccineReminder.CHANNEL, n.channelId)
        assertEquals(false, VaccineReminder.remindIfDue(context, store, ten + 86_400_000, kyiv), "once for that dose")
        // The next dose, at 4 months, brings a new reminder.
        assertEquals(true, VaccineReminder.remindIfDue(context, store, at("2027-02-01T08:00:00Z"), kyiv))
        assertEquals(setOf("$kid:DTaP-IPV-Hib-HepB-1", "$kid:DTaP-IPV-Hib-HepB-2"), settings.remindedVaccines)
    }

    @Test
    fun nothingWhenOffWhenGivenOrWithoutABirthDate() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = at("2026-12-22T00:00:00Z")))
        val ten = at("2026-12-23T08:00:00Z")
        assertEquals(false, VaccineReminder.remindIfDue(context, store, ten, kyiv), "no birth date")
        store.saveChild(Child(id = kid, name = "A", birthDate = "2026-10-01", deviceId = "s26", updatedAt = at("2026-12-22T00:00:01Z")))
        given("БЦЖ", at("2026-10-03T08:00:00Z"))
        given("Hexaxim", at("2026-12-02T08:00:00Z"))
        assertEquals(false, VaccineReminder.remindIfDue(context, store, ten, kyiv), "all given")
        settings.vaccineReminder = false
        assertEquals(false, VaccineReminder.remindIfDue(context, store, at("2027-02-01T08:00:00Z"), kyiv), "off")
        assertEquals(0, shown().size)
    }

    @Test
    fun toRemindSkipsDoneAndReminded() {
        val plan = VaccinePlan.items(LocalDate.of(2026, 10, 1), null, emptyList(), LocalDate.of(2027, 2, 2))
        assertEquals(listOf("BCG-1", "DTaP-IPV-Hib-HepB-1", "DTaP-IPV-Hib-HepB-2"), VaccineReminder.toRemind(plan, "k", emptySet()).map { it.dose.id })
        assertEquals(listOf("DTaP-IPV-Hib-HepB-2"), VaccineReminder.toRemind(plan, "k", setOf("k:BCG-1", "k:DTaP-IPV-Hib-HepB-1")).map { it.dose.id })
        assertEquals(3, VaccineReminder.toRemind(plan, "other", setOf("k:BCG-1")).size, "another child's reminders don't count")
    }

    @Test
    fun theCardShowsWhatIsDueAndRecordsIt() {
        val plan = VaccinePlan.items(LocalDate.of(2026, 10, 1), null, emptyList(), LocalDate.of(2026, 12, 23))
        var given: VaccinePlan.Dose? = null
        var changed = 0
        compose.setContent { VaccinePlanCard(Modifier, plan, onRemindChanged = { changed++ }) { given = it } }
        compose.onNodeWithTag("plan_BCG-1").assertExists()
        compose.onNodeWithTag("plan_DTaP-IPV-Hib-HepB-1").assertExists()
        compose.onNodeWithTag("plan_DTaP-IPV-Hib-HepB-2").assertExists() // the next one, with its date
        compose.onNodeWithTag("plan_given_DTaP-IPV-Hib-HepB-2").assertDoesNotExist()
        compose.onNodeWithTag("plan_DTaP-IPV-Hib-HepB-3").assertDoesNotExist()
        compose.onNodeWithTag("plan_given_DTaP-IPV-Hib-HepB-1").performClick()
        assertEquals(VaccinePlan.DOSES[1], given)
        // The reminder switch is kept on the phone.
        compose.onNodeWithTag("plan_remind").assertIsOn().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("plan_remind").assertIsOff()
        assertEquals(false, settings.vaccineReminder)
        assertEquals(1, changed)
    }

    @Test
    fun allDoneSaysSo() {
        val born = LocalDate.of(2000, 1, 1)
        val plan = VaccinePlan.items(born, null, emptyList(), LocalDate.of(2026, 1, 1)).map { it.copy(state = VaccinePlan.State.DONE) }
        compose.setContent { VaccinePlanCard(Modifier, plan, onRemindChanged = {}) {} }
        compose.onNodeWithTag("plan_all_done").assertExists()
    }
}
