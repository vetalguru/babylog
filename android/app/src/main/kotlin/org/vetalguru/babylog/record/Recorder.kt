package org.vetalguru.babylog.record

import java.util.UUID
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.vetalguru.babylog.contacts.ContactLinks
import org.vetalguru.babylog.data.InvalidRecordException
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.FieldError
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.photos.PhotoFiles

/**
 * What the buttons on the "now" screen do. Every record is saved on the
 * phone at once (offline first) and checked with the server's rules; the
 * store gives it this phone's id and the time of the change, so new
 * records are made here without them.
 * Timers: one running timer per type; starting a new one stops the old one.
 */
class Recorder(
    private val store: LocalStore,
    private val now: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val photoFiles: PhotoFiles? = null,
) {
    enum class Side(val wire: String) { LEFT("left"), RIGHT("right"), BOTH("both") }
    enum class Bottle(val wire: String) { BREAST_MILK("bottle_breastmilk"), FORMULA("formula") }

    suspend fun addChild(name: String, birthDate: String?, sex: String? = null): Child = store.saveChild(
        Child(id = newId(), name = name.trim(), birthDate = birthDate, sex = sex, deviceId = "", updatedAt = 0),
    )

    /**
     * Moves every record of [from] to [into] and removes [from]: for the same
     * child added on this phone before a server that already had them.
     */
    suspend fun mergeChild(from: Child, into: Child): Int {
        require(from.id != into.id) { "a child can't be merged into itself" }
        val events = store.day(from.id, 0, Long.MAX_VALUE)
        for (e in events) store.saveEvent(e.copy(childId = into.id))
        store.saveChild(from.copy(deleted = true))
        return events.size
    }

    /** Changes a child's name, birth date or sex (female, male, or null for not said). */
    suspend fun updateChild(child: Child, name: String, birthDate: String?, sex: String?): Child =
        store.saveChild(child.copy(name = name.trim(), birthDate = birthDate, sex = sex))

    /**
     * Adds a contact, or changes [existing]. The phone keeps digits and a
     * leading + only, Telegram the bare username; empty fields are left out.
     */
    suspend fun saveContact(existing: Contact?, name: String, role: String, phone: String, telegram: String, note: String): Contact {
        val c = Contact(
            id = existing?.id ?: newId(),
            name = name.trim(),
            role = role,
            phone = ContactLinks.normalizePhone(phone),
            telegram = ContactLinks.normalizeTelegram(telegram),
            note = note.trim().ifEmpty { null },
            deviceId = "",
            updatedAt = 0,
        )
        return store.saveContact(c)
    }

    /** Deletes a contact: a change like any other, so it syncs. */
    suspend fun deleteContact(c: Contact): Contact = store.saveContact(c.copy(deleted = true))

    /**
     * Attaches a photo (a JPEG from PhotoImport) to an event: the file is
     * kept first, then its record, which syncs; the file follows it.
     */
    suspend fun addPhoto(eventId: String, jpeg: ByteArray): Photo {
        val files = requireNotNull(photoFiles) { "no photo folder" }
        val sha = files.write(jpeg)
        val p = Photo(
            id = newId(),
            eventId = eventId,
            takenAt = now(),
            sha256 = sha,
            size = jpeg.size.toLong(),
            deviceId = "",
            updatedAt = 0,
        )
        return store.savePhoto(p)
    }

    /** Marks a photo as a problem to show the doctor, or not, with a note. */
    suspend fun markPhoto(p: Photo, problem: Boolean, note: String): Photo =
        store.savePhoto(p.copy(problem = problem, note = note.trim().ifEmpty { null }))

    /** Deletes a photo; its file goes at the next sync. */
    suspend fun deletePhoto(p: Photo): Photo = store.savePhoto(p.copy(deleted = true))

    /** Starts breastfeeding on a side. */
    suspend fun startBreast(childId: String, side: Side): Event = startTimer(
        childId,
        "feeding",
        buildJsonObject {
            put("kind", JsonPrimitive("breast"))
            put("side", JsonPrimitive(side.wire))
        },
    )

    suspend fun startSleep(childId: String): Event = startTimer(childId, "sleep", JsonObject(emptyMap()))
    suspend fun startWalk(childId: String): Event = startTimer(childId, "walk", JsonObject(emptyMap()))

    /**
     * Stops a running timer: now, or at [at] picked by the person. A record is at most a day
     * long, so a timer that has run for longer can't end now: [TooLongException] says so and
     * nothing is saved; the person then picks when it really ended, after its start, at most a
     * day later and not in the future.
     */
    suspend fun stop(e: Event, at: Long? = null): Event {
        val t = now()
        if (at == null) {
            if (tooLong(e, t)) throw TooLongException(e)
            return store.saveEvent(e.copy(endedAt = maxOf(t, e.startedAt)))
        }
        if (at !in e.startedAt..latestEnd(e, t)) {
            throw InvalidRecordException(FieldError("ended_at", "must be after started_at, at most 24 hours later and not in the future"))
        }
        return store.saveEvent(e.copy(endedAt = at))
    }

    /** A bottle given now. */
    suspend fun bottle(childId: String, kind: Bottle, ml: Int): Event = moment(
        childId,
        "feeding",
        buildJsonObject {
            put("kind", JsonPrimitive(kind.wire))
            put("amount_ml", JsonPrimitive(ml))
        },
    )

    /** A diaper changed now. */
    suspend fun diaper(childId: String, wet: Boolean, dirty: Boolean): Event = moment(
        childId,
        "diaper",
        buildJsonObject {
            put("wet", JsonPrimitive(wet))
            put("dirty", JsonPrimitive(dirty))
        },
    )

    /** A health note now: rash, fever, vomiting, cough or other. */
    suspend fun health(childId: String, kind: String, temperatureC: Double?, note: String?): Event = moment(
        childId,
        "health",
        buildJsonObject {
            put("kind", JsonPrimitive(kind))
            temperatureC?.let { put("temperature_c", JsonPrimitive(it)) }
            note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", JsonPrimitive(it)) }
        },
    )

    /** A temperature measurement, in °C to one decimal, now or at [at]. */
    suspend fun temperature(childId: String, celsius: Double, at: Long? = null): Event = moment(
        childId,
        "health",
        buildJsonObject {
            put("kind", JsonPrimitive(Temperature.KIND))
            put("temperature_c", JsonPrimitive(Temperature.round1(celsius)))
        },
        at,
    )

    /** A growth measurement: weight in grams, length and head circumference in millimetres. */
    suspend fun growth(childId: String, weightG: Int?, lengthMm: Int?, headMm: Int?, at: Long? = null): Event = moment(
        childId,
        "growth",
        buildJsonObject {
            weightG?.let { put("weight_g", JsonPrimitive(it)) }
            lengthMm?.let { put("length_mm", JsonPrimitive(it)) }
            headMm?.let { put("head_mm", JsonPrimitive(it)) }
        },
        at,
    )

    /** A vaccination given: the vaccine's name, the dose number if known, a note. */
    suspend fun vaccine(childId: String, name: String, dose: Int?, note: String?, at: Long? = null): Event = moment(
        childId,
        "vaccine",
        buildJsonObject {
            put("name", JsonPrimitive(name.trim()))
            dose?.let { put("dose", JsonPrimitive(it)) }
            note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", JsonPrimitive(it)) }
        },
        at,
    )

    /** Milk pumped now: the amount and optionally which breast. */
    suspend fun pumping(childId: String, ml: Int, side: Side?, at: Long? = null): Event = moment(
        childId,
        "pumping",
        buildJsonObject {
            put("amount_ml", JsonPrimitive(ml))
            side?.let { put("side", JsonPrimitive(it.wire)) }
        },
        at,
    )

    /** Solid food eaten now, optionally what it was ("zucchini"). */
    suspend fun solid(childId: String, food: String?): Event = moment(
        childId,
        "feeding",
        buildJsonObject {
            put("kind", JsonPrimitive("solid"))
            food?.trim()?.takeIf { it.isNotEmpty() }?.let { put("food", JsonPrimitive(it)) }
        },
    )

    /** A dose of a medicine: the name, the amount as written ("1 drop"), a note. */
    suspend fun medicine(childId: String, name: String, amount: String?, note: String?, at: Long? = null): Event = moment(
        childId,
        "medicine",
        buildJsonObject {
            put("name", JsonPrimitive(name.trim()))
            amount?.trim()?.takeIf { it.isNotEmpty() }?.let { put("amount", JsonPrimitive(it)) }
            note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", JsonPrimitive(it)) }
        },
        at,
    )

    /**
     * Changes a record's times and details, made on this phone or the other
     * one. The server's rules apply (end not before start, a moment has its
     * end equal to its start, valid details); nothing is stored if they fail.
     */
    suspend fun edit(e: Event, startedAt: Long, endedAt: Long?, payload: JsonElement): Event =
        store.saveEvent(e.copy(startedAt = startedAt, endedAt = endedAt, payload = payload))

    /** Deletes a record: a change like any other, so it syncs. */
    suspend fun delete(e: Event): Event = store.saveEvent(e.copy(deleted = true))

    private suspend fun startTimer(childId: String, type: String, payload: JsonObject): Event {
        store.running(childId).filter { it.type == type }.forEach { stop(it) }
        val t = now()
        return store.saveEvent(
            Event(id = newId(), childId = childId, type = type, startedAt = t, payload = payload, deviceId = "", updatedAt = 0),
        )
    }

    private suspend fun moment(childId: String, type: String, payload: JsonObject, at: Long? = null): Event {
        val t = at ?: now()
        val e = Event(
            id = newId(),
            childId = childId,
            type = type,
            startedAt = t,
            endedAt = t,
            payload = payload,
            deviceId = "",
            updatedAt = 0,
        )
        return store.saveEvent(e)
    }

    /**
     * A record entered by hand afterwards, with its own start and end (a
     * moment has them equal); running timers stay as they are. The rules
     * apply as for any record: the end not before the start, nothing more
     * than a day in the future.
     */
    suspend fun add(childId: String, type: String, startedAt: Long, endedAt: Long?, payload: JsonElement): Event {
        val e = Event(
            id = newId(),
            childId = childId,
            type = type,
            startedAt = startedAt,
            endedAt = endedAt,
            payload = payload,
            deviceId = "",
            updatedAt = 0,
        )
        return store.saveEvent(e)
    }
}
