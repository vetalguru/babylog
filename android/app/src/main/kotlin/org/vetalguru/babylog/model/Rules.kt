package org.vetalguru.babylog.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A wrong field, named by its JSON path, such as payload.amount_ml. */
data class FieldError(val field: String, val message: String) {
    fun prefix(path: String): FieldError = FieldError(if (field.isEmpty()) path else "$path.$field", message)
}

/**
 * The rules every record must meet. They are the server's rules
 * (server/internal/events), word for word: both sides are tested against
 * api/testdata/validation.json.
 */
object Rules {
    /** 2000-01-01T00:00:00Z. */
    const val MIN_TIME = 946_684_800_000L
    const val DAY = 24L * 3600 * 1000
    const val MAX_ML = 500

    /** Names and device ids, in characters. */
    const val MAX_TEXT = 64

    /** Contact notes, in characters. */
    const val MAX_CONTACT_NOTE = 500

    /** Health notes, in characters. */
    const val MAX_NOTE = 2000

    const val MAX_DOSE = 10L
    const val MAX_AMOUNT = 32
    const val MIN_WEIGHT_G = 300L
    const val MAX_WEIGHT_G = 30_000L
    const val MIN_LENGTH_MM = 300L
    const val MAX_LENGTH_MM = 1_300L
    const val MIN_HEAD_MM = 200L
    const val MAX_HEAD_MM = 600L

    /** The largest photo file the server keeps, in bytes. */
    const val MAX_PHOTO_BYTES = 8L * 1024 * 1024
    const val MIN_TEMP_C = 34.0
    const val MAX_TEMP_C = 43.0

    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    /** Characters as the server counts them: Unicode code points. */
    private fun chars(s: String): Int = s.codePointCount(0, s.length)

    private fun fail(field: String, message: String) = FieldError(field, message)

    /** Checks one event. Times up to 24 hours ahead of [nowMs] are accepted. */
    fun validate(e: Event, nowMs: Long): FieldError? {
        val limit = nowMs + DAY
        if (!uuid.matches(e.id)) return fail("id", "must be a lower-case UUID")
        if (!uuid.matches(e.childId)) return fail("child_id", "must be a lower-case UUID")
        val moment = when (e.type) {
            "feeding", "sleep", "walk" -> false
            "diaper", "health", "growth", "vaccine", "medicine", "pumping" -> true
            else -> return fail("type", "must be one of feeding, sleep, diaper, walk, health, growth, vaccine, medicine, pumping")
        }
        if (e.startedAt < MIN_TIME || e.startedAt > limit) {
            return fail("started_at", "must be between 2000-01-01 and 24 hours from now")
        }
        if (moment && e.endedAt != e.startedAt) return fail("ended_at", "must equal started_at")
        e.endedAt?.let { end ->
            when {
                end < e.startedAt -> return fail("ended_at", "must not be before started_at")
                end > limit -> return fail("ended_at", "must not be more than 24 hours from now")
                end - e.startedAt > DAY -> return fail("ended_at", "must be at most 24 hours after started_at")
            }
        }
        if (chars(e.deviceId) !in 1..MAX_TEXT) return fail("device_id", "must be 1 to 64 characters")
        if (e.updatedAt < MIN_TIME || e.updatedAt > limit) {
            return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
        }
        return validatePayload(e.type, e.payload)?.prefix("payload")
    }

    /** Checks a child profile. A birth date may be one day ahead (time zones). */
    fun validateChild(c: Child, nowMs: Long): FieldError? {
        val limit = nowMs + DAY
        if (!uuid.matches(c.id)) return fail("id", "must be a lower-case UUID")
        if (chars(c.name.trim()) < 1 || chars(c.name) > MAX_TEXT) return fail("name", "must be 1 to 64 characters")
        c.birthDate?.let { s ->
            val d = try {
                LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE)
            } catch (_: DateTimeParseException) {
                return fail("birth_date", "must be a date as YYYY-MM-DD")
            }
            val tomorrow = LocalDate.ofEpochDay(Math.floorDiv(nowMs, DAY) + 1)
            if (d.isAfter(tomorrow)) return fail("birth_date", "must not be in the future")
        }
        if (c.sex != null && c.sex != "female" && c.sex != "male") return fail("sex", "must be female or male")
        if (chars(c.deviceId) !in 1..MAX_TEXT) return fail("device_id", "must be 1 to 64 characters")
        if (c.updatedAt < MIN_TIME || c.updatedAt > limit) {
            return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
        }
        return null
    }

    private val phoneRe = Regex("^\\+?[0-9]{5,20}$")
    private val telegramRe = Regex("^[A-Za-z][A-Za-z0-9_]{4,31}$")

    /** Checks a contact, such as the pediatrician. */
    fun validateContact(c: Contact, nowMs: Long): FieldError? {
        val limit = nowMs + DAY
        if (!uuid.matches(c.id)) return fail("id", "must be a lower-case UUID")
        if (chars(c.name.trim()) < 1 || chars(c.name) > MAX_TEXT) return fail("name", "must be 1 to 64 characters")
        if (c.role !in setOf("pediatrician", "doctor", "nurse", "other")) {
            return fail("role", "must be one of pediatrician, doctor, nurse, other")
        }
        if (c.phone != null && !phoneRe.matches(c.phone)) return fail("phone", "must be an optional + and 5 to 20 digits")
        if (c.telegram != null && !telegramRe.matches(c.telegram)) {
            return fail("telegram", "must be a Telegram username without @: 5 to 32 letters, digits or _, a letter first")
        }
        if (c.note != null && chars(c.note) > MAX_CONTACT_NOTE) return fail("note", "must be at most 500 characters")
        if (chars(c.deviceId) !in 1..MAX_TEXT) return fail("device_id", "must be 1 to 64 characters")
        if (c.updatedAt < MIN_TIME || c.updatedAt > limit) {
            return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
        }
        return null
    }

    private val sha256Re = Regex("^[0-9a-f]{64}$")

    /** Checks a photo record (the file itself is checked by the server on upload). */
    fun validatePhoto(p: Photo, nowMs: Long): FieldError? {
        val limit = nowMs + DAY
        if (!uuid.matches(p.id)) return fail("id", "must be a lower-case UUID")
        if (!uuid.matches(p.eventId)) return fail("event_id", "must be a lower-case UUID")
        if (p.takenAt < MIN_TIME || p.takenAt > limit) {
            return fail("taken_at", "must be between 2000-01-01 and 24 hours from now")
        }
        if (p.note != null && chars(p.note) > MAX_CONTACT_NOTE) return fail("note", "must be at most 500 characters")
        if (!sha256Re.matches(p.sha256)) return fail("sha256", "must be 64 lower-case hex digits")
        if (p.size !in 1..MAX_PHOTO_BYTES) return fail("size", "must be 1 to 8388608 bytes")
        if (chars(p.deviceId) !in 1..MAX_TEXT) return fail("device_id", "must be 1 to 64 characters")
        if (p.updatedAt < MIN_TIME || p.updatedAt > limit) {
            return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
        }
        return null
    }

    private fun validatePayload(type: String, payload: JsonElement): FieldError? {
        val o = payload as? JsonObject ?: return fail("", "must be a JSON object")
        val allowed = when (type) {
            "feeding" -> setOf("kind", "side", "amount_ml", "food")
            "diaper" -> setOf("wet", "dirty", "color")
            "health" -> setOf("kind", "temperature_c", "note")
            "growth" -> GROWTH.map { it.key }.toSet()
            "vaccine" -> setOf("name", "dose", "note")
            "medicine" -> setOf("name", "amount", "note")
            "pumping" -> setOf("amount_ml", "side")
            else -> emptySet()
        }
        o.keys.sorted().firstOrNull { it !in allowed }?.let { return fail(it, "unknown field") }
        return when (type) {
            "feeding" -> feeding(o)
            "diaper" -> diaper(o)
            "health" -> health(o)
            "growth" -> growth(o)
            "vaccine" -> vaccine(o)
            "medicine" -> medicine(o)
            "pumping" -> pumping(o)
            else -> null
        }
    }

    /** Milk pumped: the amount and optionally which breast. */
    private fun pumping(o: JsonObject): FieldError? {
        val ml = integer(o, "amount_ml")
        if (ml is Read.Wrong) return ml.error
        val side = str(o, "side")
        if (side is Read.Wrong) return side.error
        return when {
            ml is Read.Absent -> fail("amount_ml", "is required")
            (ml as Read.Present).value !in 1L..MAX_ML -> fail("amount_ml", "must be 1 to 500")
            side is Read.Present && side.value !in setOf("left", "right", "both") -> fail("side", "must be one of left, right, both")
            else -> null
        }
    }

    /** A growth field and its range: weight in grams, length and head in millimetres. */
    data class GrowthRange(val key: String, val min: Long, val max: Long)

    /** A premature newborn to a five-year-old, as on the server. */
    val GROWTH = listOf(
        GrowthRange("weight_g", MIN_WEIGHT_G, MAX_WEIGHT_G),
        GrowthRange("length_mm", MIN_LENGTH_MM, MAX_LENGTH_MM),
        GrowthRange("head_mm", MIN_HEAD_MM, MAX_HEAD_MM),
    )

    private fun requiredName(o: JsonObject): FieldError? = when (val n = str(o, "name")) {
        is Read.Wrong -> n.error

        Read.Absent -> fail("name", "is required")

        is Read.Present -> if (chars(n.value.trim()) !in 1..MAX_TEXT || n.value.trim() != n.value) {
            fail("name", "must be 1 to 64 characters, without spaces at the ends")
        } else {
            null
        }
    }

    private fun optionalNote(o: JsonObject): FieldError? = when (val n = str(o, "note")) {
        is Read.Wrong -> n.error
        is Read.Present -> if (chars(n.value) > MAX_NOTE) fail("note", "must be at most 2000 characters") else null
        Read.Absent -> null
    }

    private fun vaccine(o: JsonObject): FieldError? {
        requiredName(o)?.let { return it }
        when (val d = integer(o, "dose")) {
            is Read.Wrong -> return d.error
            is Read.Present -> if (d.value !in 1L..MAX_DOSE) return fail("dose", "must be 1 to 10")
            Read.Absent -> {}
        }
        return optionalNote(o)
    }

    private fun medicine(o: JsonObject): FieldError? {
        requiredName(o)?.let { return it }
        when (val a = str(o, "amount")) {
            is Read.Wrong -> return a.error

            is Read.Present -> if (chars(a.value.trim()) !in 1..MAX_AMOUNT || a.value.trim() != a.value) {
                return fail("amount", "must be 1 to 32 characters, without spaces at the ends")
            }

            Read.Absent -> {}
        }
        return optionalNote(o)
    }

    private fun growth(o: JsonObject): FieldError? {
        var seen = 0
        for (r in GROWTH) {
            when (val v = integer(o, r.key)) {
                is Read.Absent -> continue
                is Read.Wrong -> return v.error
                is Read.Present -> if (v.value !in r.min..r.max) return fail(r.key, "must be ${r.min} to ${r.max}")
            }
            seen++
        }
        return if (seen == 0) fail("", "at least one of weight_g, length_mm and head_mm is required") else null
    }

    /** A value read from the payload: absent, present, or of the wrong type. */
    private sealed interface Read<out T> {
        data object Absent : Read<Nothing>
        data class Present<T>(val value: T) : Read<T>
        data class Wrong(val error: FieldError) : Read<Nothing>
    }

    private fun primitive(o: JsonObject, key: String): JsonPrimitive? {
        val v = o[key] ?: return null
        return if (v is JsonPrimitive && v !is JsonNull) v else JsonNull
    }

    private fun str(o: JsonObject, key: String): Read<String> {
        if (key !in o) return Read.Absent
        val p = primitive(o, key)
        return if (p != null && p !is JsonNull && p.isString) Read.Present(p.content) else Read.Wrong(fail(key, "must be a string"))
    }

    private fun bool(o: JsonObject, key: String): Read<Boolean> {
        if (key !in o) return Read.Absent
        val p = primitive(o, key)
        return when {
            p == null || p is JsonNull || p.isString -> Read.Wrong(fail(key, "must be a boolean"))
            p.content == "true" -> Read.Present(true)
            p.content == "false" -> Read.Present(false)
            else -> Read.Wrong(fail(key, "must be a boolean"))
        }
    }

    private fun integer(o: JsonObject, key: String): Read<Long> {
        if (key !in o) return Read.Absent
        val p = primitive(o, key)
        val v = if (p == null || p is JsonNull || p.isString) null else p.content.toLongOrNull()
        return if (v != null) Read.Present(v) else Read.Wrong(fail(key, "must be an integer"))
    }

    private fun number(o: JsonObject, key: String): Read<Double> {
        if (key !in o) return Read.Absent
        val p = primitive(o, key)
        val isBoolean = p != null && (p.content == "true" || p.content == "false")
        val v = if (p == null || p is JsonNull || p.isString || isBoolean) null else p.content.toDoubleOrNull()
        return if (v != null) Read.Present(v) else Read.Wrong(fail(key, "must be a number"))
    }

    private fun feeding(o: JsonObject): FieldError? {
        val kind = when (val r = str(o, "kind")) {
            is Read.Wrong -> return r.error
            is Read.Present -> r.value
            Read.Absent -> ""
        }
        if (kind !in setOf("breast", "bottle_breastmilk", "formula", "solid")) {
            return fail("kind", "must be one of breast, bottle_breastmilk, formula, solid")
        }
        val side = str(o, "side")
        if (side is Read.Wrong) return side.error
        val ml = integer(o, "amount_ml")
        if (ml is Read.Wrong) return ml.error
        val bottle = kind == "bottle_breastmilk" || kind == "formula"
        return when {
            kind == "breast" && side is Read.Absent -> fail("side", "is required for breast")

            kind == "breast" && (side as Read.Present).value !in setOf("left", "right", "both") ->
                fail("side", "must be one of left, right, both")

            kind != "breast" && side is Read.Present -> fail("side", "is only for breast")

            bottle && ml is Read.Absent -> fail("amount_ml", "is required for bottle_breastmilk and formula")

            bottle && (ml as Read.Present).value !in 1L..MAX_ML -> fail("amount_ml", "must be 1 to 500")

            !bottle && ml is Read.Present -> fail("amount_ml", "is only for bottle_breastmilk and formula")

            else -> solidFood(o, kind)
        }
    }

    /** What a solid feeding was, such as "zucchini": optional, only for solid. */
    private fun solidFood(o: JsonObject, kind: String): FieldError? = when (val f = str(o, "food")) {
        is Read.Wrong -> f.error

        Read.Absent -> null

        is Read.Present -> when {
            kind != "solid" -> fail("food", "is only for solid")

            chars(f.value.trim()) !in 1..MAX_TEXT || f.value.trim() != f.value ->
                fail("food", "must be 1 to 64 characters, without spaces at the ends")

            else -> null
        }
    }

    private fun diaper(o: JsonObject): FieldError? {
        val wet = when (val r = bool(o, "wet")) {
            is Read.Wrong -> return r.error
            Read.Absent -> return fail("wet", "is required")
            is Read.Present -> r.value
        }
        val dirty = when (val r = bool(o, "dirty")) {
            is Read.Wrong -> return r.error
            Read.Absent -> return fail("dirty", "is required")
            is Read.Present -> r.value
        }
        if (!wet && !dirty) return fail("", "at least one of wet and dirty must be true")
        return when (val c = str(o, "color")) {
            is Read.Wrong -> c.error

            Read.Absent -> null

            is Read.Present ->
                if (c.value in setOf("yellow", "green", "brown", "black", "red", "white", "gray", "orange")) {
                    null
                } else {
                    fail("color", "must be one of yellow, green, brown, black, red, white, gray, orange")
                }
        }
    }

    private fun health(o: JsonObject): FieldError? {
        val kind = when (val r = str(o, "kind")) {
            is Read.Wrong -> return r.error
            is Read.Present -> r.value
            Read.Absent -> ""
        }
        if (kind !in setOf("rash", "fever", "vomiting", "cough", "temperature", "other")) {
            return fail("kind", "must be one of rash, fever, vomiting, cough, temperature, other")
        }
        when (val t = number(o, "temperature_c")) {
            is Read.Wrong -> return t.error
            is Read.Present -> if (t.value < MIN_TEMP_C || t.value > MAX_TEMP_C) return fail("temperature_c", "must be 34.0 to 43.0")
            Read.Absent -> if (kind == "temperature") return fail("temperature_c", "is required for a temperature")
        }
        return when (val n = str(o, "note")) {
            is Read.Wrong -> n.error
            is Read.Present -> if (chars(n.value) > MAX_NOTE) fail("note", "must be at most 2000 characters") else null
            Read.Absent -> null
        }
    }
}
