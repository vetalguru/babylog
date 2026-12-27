package org.vetalguru.babylog.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event

/** Two children: the phone shows the one picked, each with its own records. */
@RunWith(AndroidJUnit4::class)
class ChildrenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_797_969_600_000L
    private val anna = Child(id = "11111111-1111-4111-8111-111111111111", name = "Anna", deviceId = "s26", updatedAt = now)
    private val bohdan = Child(id = "22222222-2222-4222-8222-222222222222", name = "Bohdan", deviceId = "s26", updatedAt = now)
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After fun close() = db.close()

    private fun diaper(n: Int, child: String, at: Long) = Event(
        id = "00000000-0000-4000-8000-%012d".format(n),
        childId = child,
        type = "diaper",
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false}"""),
        deviceId = "s26",
        updatedAt = now,
    )

    @Test
    fun theCurrentChildIsThePickedOneOrTheFirst() = runTest {
        assertEquals(null, store.currentChild(null))
        store.saveChild(bohdan)
        store.saveChild(anna)
        assertEquals(anna, store.currentChild(null), "first by name")
        assertEquals(bohdan, store.currentChild(bohdan.id))
        assertEquals(anna, store.currentChild("33333333-3333-4333-8333-333333333333"), "a child that is gone")
    }

    @Test
    fun eachChildHasItsOwnScreen() = runTest {
        store.saveChild(anna)
        store.saveChild(bohdan)
        store.saveEvent(diaper(1, anna.id, now - 600_000))
        store.saveEvent(diaper(2, bohdan.id, now - 60_000))
        val a = loadNow(store, now, ZoneOffset.UTC, anna.id)
        val b = loadNow(store, now, ZoneOffset.UTC, bohdan.id)
        assertEquals(listOf(anna, bohdan), a.children)
        assertEquals(listOf(anna.id, now - 600_000), listOf(a.child?.id, a.latest["diaper"]?.startedAt))
        assertEquals(listOf(bohdan.id, now - 60_000), listOf(b.child?.id, b.latest["diaper"]?.startedAt))
        assertEquals(listOf("00000000-0000-4000-8000-000000000002"), b.today.map { it.id })
    }

    @Test
    fun pickerSwitchesChildren() {
        var picked: String? = null
        compose.setContent { ChildPicker(Modifier, listOf(anna, bohdan), anna.id) { picked = it } }
        compose.onNodeWithTag("child_${anna.id}").assertIsSelected()
        compose.onNodeWithTag("child_${bohdan.id}").performClick()
        assertEquals(bohdan.id, picked)
    }
}
