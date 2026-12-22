package org.vetalguru.babylog.model

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test

/**
 * The server's validation vectors (api/testdata/validation.json, written by
 * the server's tests): the app must accept and refuse exactly the same
 * records with exactly the same field and message.
 */
class RulesVectorsTest {
    private val root: JsonObject = run {
        // Unit tests run in android/app.
        val f = File("../../api/testdata/validation.json")
        assertTrue(f.isFile, "missing ${f.absolutePath}")
        Json.parseToJsonElement(f.readText()).jsonObject
    }
    private val now = root["now"]!!.jsonPrimitive.long

    @Test
    fun nowIsTheServersClock() {
        assertEquals(1_797_969_600_000L, now)
    }

    @Test
    fun validEvents() {
        val list = root["events"]!!.jsonObject["valid"]!!.jsonArray
        assertEquals(16, list.size)
        list.forEachIndexed { i, raw ->
            val e = WireJson.decodeFromJsonElement(Event.serializer(), raw)
            assertNull(Rules.validate(e, now), "events.valid[$i] $raw")
        }
    }

    @Test
    fun invalidEvents() {
        val list = root["events"]!!.jsonObject["invalid"]!!.jsonArray
        assertEquals(46, list.size)
        for (v in list) {
            val o = v.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val e = WireJson.decodeFromJsonElement(Event.serializer(), o["record"]!!)
            val want = FieldError(o["field"]!!.jsonPrimitive.content, o["message"]!!.jsonPrimitive.content)
            assertEquals(want, Rules.validate(e, now), name)
        }
    }

    @Test
    fun validChildren() {
        val list = root["children"]!!.jsonObject["valid"]!!.jsonArray
        assertEquals(7, list.size)
        list.forEachIndexed { i, raw ->
            val c = WireJson.decodeFromJsonElement(Child.serializer(), raw)
            assertNull(Rules.validateChild(c, now), "children.valid[$i] $raw")
        }
    }

    @Test
    fun invalidChildren() {
        val list = root["children"]!!.jsonObject["invalid"]!!.jsonArray
        assertEquals(9, list.size)
        for (v in list) {
            val o = v.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val c = WireJson.decodeFromJsonElement(Child.serializer(), o["record"]!!)
            val want = FieldError(o["field"]!!.jsonPrimitive.content, o["message"]!!.jsonPrimitive.content)
            assertEquals(want, Rules.validateChild(c, now), name)
        }
    }

    @Test
    fun validContacts() {
        val list = root["contacts"]!!.jsonObject["valid"]!!.jsonArray
        assertEquals(7, list.size)
        list.forEachIndexed { i, raw ->
            val c = WireJson.decodeFromJsonElement(Contact.serializer(), raw)
            assertNull(Rules.validateContact(c, now), "contacts.valid[$i] $raw")
        }
    }

    @Test
    fun invalidContacts() {
        val list = root["contacts"]!!.jsonObject["invalid"]!!.jsonArray
        assertEquals(17, list.size)
        for (v in list) {
            val o = v.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val c = WireJson.decodeFromJsonElement(Contact.serializer(), o["record"]!!)
            val want = FieldError(o["field"]!!.jsonPrimitive.content, o["message"]!!.jsonPrimitive.content)
            assertEquals(want, Rules.validateContact(c, now), name)
        }
    }

    @Test
    fun validPhotos() {
        val list = root["photos"]!!.jsonObject["valid"]!!.jsonArray
        assertEquals(6, list.size)
        list.forEachIndexed { i, raw ->
            val p = WireJson.decodeFromJsonElement(Photo.serializer(), raw)
            assertNull(Rules.validatePhoto(p, now), "photos.valid[$i] $raw")
        }
    }

    @Test
    fun invalidPhotos() {
        val list = root["photos"]!!.jsonObject["invalid"]!!.jsonArray
        assertEquals(12, list.size)
        for (v in list) {
            val o = v.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val p = WireJson.decodeFromJsonElement(Photo.serializer(), o["record"]!!)
            val want = FieldError(o["field"]!!.jsonPrimitive.content, o["message"]!!.jsonPrimitive.content)
            assertEquals(want, Rules.validatePhoto(p, now), name)
        }
    }
}
