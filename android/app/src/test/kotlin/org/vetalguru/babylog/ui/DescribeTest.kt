package org.vetalguru.babylog.ui

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.WireJson

/** A record's one-line text, for every kind of record the server accepts. */
@RunWith(AndroidJUnit4::class)
class DescribeTest {
    private val res: Resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    private fun ev(type: String, payload: String) = Event(
        id = "00000000-0000-4000-8000-000000000001",
        childId = "c",
        type = type,
        startedAt = 1L,
        endedAt = 1L,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = 1L,
    )

    private fun validVectors(): List<Event> {
        val f = File("../../api/testdata/validation.json")
        return Json.parseToJsonElement(f.readText()).jsonObject.getValue("events").jsonObject.getValue("valid").jsonArray
            .map { WireJson.decodeFromJsonElement(Event.serializer(), it) }
    }

    @Test
    fun everyValidRecordHasAText() {
        val events = validVectors()
        assertTrue(events.map { it.type }.toSet().size >= 8, "every type is in the vectors")
        for (e in events) {
            val text = describe(res, e)
            assertTrue(text.isNotBlank() && !text.startsWith(",") && !text.contains(", ,"), "${e.type} ${e.payload}: \"$text\"")
        }
    }

    @Test
    fun aTemperatureMeasurementReadsAsTheNumberAndWhatItMeans() {
        assertEquals("36.6 °C, normal", describe(res, ev("health", """{"kind":"temperature","temperature_c":36.6}""")))
        assertEquals("37.6 °C, raised", describe(res, ev("health", """{"kind":"temperature","temperature_c":37.6}""")))
        assertEquals("38.4 °C, high, after the vaccine", describe(res, ev("health", """{"kind":"temperature","temperature_c":38.4,"note":"after the vaccine"}""")))
        assertEquals("Fever, 38.4 °C", describe(res, ev("health", """{"kind":"fever","temperature_c":38.4}""")), "a symptom stays a symptom")
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussianTheDecimalIsAComma() {
        assertEquals("36,6 °C, в норме", describe(res, ev("health", """{"kind":"temperature","temperature_c":36.6}""")))
    }

    @Test
    fun lastFoodIsTheNewestSolid() {
        val older = ev("feeding", """{"kind":"solid","food":"Кабачок"}""").copy(startedAt = 1_000L)
        val newer = ev("feeding", """{"kind":"solid","food":"Морква"}""").copy(startedAt = 2_000L)
        val formula = ev("feeding", """{"kind":"formula","amount_ml":90}""").copy(startedAt = 3_000L)
        assertEquals("Морква", lastFood(listOf(newer, older, formula)))
        assertEquals(null, lastFood(listOf(formula)))
        assertEquals(null, lastFood(listOf(newer.copy(deleted = true))))
        val unnamed = ev("feeding", """{"kind":"solid"}""").copy(startedAt = 4_000L)
        assertEquals(null, lastFood(listOf(older, unnamed)), "the newest solid named nothing")
    }

    @Test
    fun englishTexts() {
        val cases = listOf(
            ev("feeding", """{"kind":"breast","side":"both"}""") to "Breast, both",
            ev("feeding", """{"kind":"bottle_breastmilk","amount_ml":90}""") to "Bottle, breast milk, 90 ml",
            ev("feeding", """{"kind":"solid"}""") to "Solid food",
            ev("feeding", """{"kind":"solid","food":"zucchini"}""") to "Solid food, zucchini",
            ev("pumping", """{"amount_ml":90}""") to "Pumped 90 ml",
            ev("pumping", """{"amount_ml":120,"side":"left"}""") to "Pumped 120 ml, Left",
            ev("diaper", """{"wet":false,"dirty":true,"color":"white"}""") to "Dirty, white",
            ev("health", """{"kind":"fever","temperature_c":38}""") to "Fever, 38.0 °C",
            ev("growth", """{"head_mm":355}""") to "head 35.5 cm",
            ev("vaccine", """{"name":"BCG","note":"left shoulder"}""") to "BCG, left shoulder",
            ev("medicine", """{"name":"Vitamin D","amount":"1 drop"}""") to "Vitamin D, 1 drop",
            ev("sleep", "{}") to "Sleep",
        )
        for ((e, want) in cases) assertEquals(want, describe(res, e), e.payload.toString())
    }

    @Test
    @Config(qualifiers = "uk")
    fun ukrainianTexts() {
        assertEquals("Груди, обидві", describe(res, ev("feeding", """{"kind":"breast","side":"both"}""")))
        assertEquals("Пляшечка, суміш, 120 мл", describe(res, ev("feeding", """{"kind":"formula","amount_ml":120}""")))
        assertEquals("3450 г", describe(res, ev("growth", """{"weight_g":3450}""")))
    }
}
