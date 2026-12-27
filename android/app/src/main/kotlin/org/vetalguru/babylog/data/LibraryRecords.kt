package org.vetalguru.babylog.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.WireJson
import org.vetalguru.offlinesync.Draft
import org.vetalguru.offlinesync.Record
import org.vetalguru.offlinesync.Stamp

/** babylog's records as offline-sync keeps them, and back. */
object LibraryRecords {
    /** The role of babylog's only space. */
    const val HOME = "home"
    const val CHILD = "child"
    const val EVENT = "event"
    const val CONTACT = "contact"
    const val PHOTO = "photo"

    // What offline-sync keeps next to the body, and what is the server's own.
    private val outside = setOf("id", "device_id", "updated_at", "deleted", "server_seq", "author_user_id", "uploaded")

    // A phone with a newer version may put more into a record of a shared folder.
    private val lenient = Json(WireJson) { ignoreUnknownKeys = true }

    fun of(space: String, c: Child) = record(space, CHILD, Child.serializer(), c, c.id, Stamp(c.updatedAt, c.deviceId), c.deleted)
    fun of(space: String, e: Event) = record(space, EVENT, Event.serializer(), e, e.id, Stamp(e.updatedAt, e.deviceId), e.deleted)
        // The serializer writes 38.20 as 38.2: the details stay as they are.
        .let { it.copy(body = JsonObject(it.body + ("payload" to e.payload))) }
    fun of(space: String, c: Contact) = record(space, CONTACT, Contact.serializer(), c, c.id, Stamp(c.updatedAt, c.deviceId), c.deleted)
    fun of(space: String, p: Photo) = record(space, PHOTO, Photo.serializer(), p, p.id, Stamp(p.updatedAt, p.deviceId), p.deleted)

    /** For [org.vetalguru.offlinesync.RecordStore.save]: the store gives the stamp itself. */
    fun Record.draft() = Draft(space, kind, id, body, deleted)

    fun child(r: Record): Child = model(r, Child.serializer())
    fun event(r: Record): Event = model(r, Event.serializer())
    fun contact(r: Record): Contact = model(r, Contact.serializer())
    fun photo(r: Record): Photo = model(r, Photo.serializer())

    private fun <T> record(space: String, kind: String, ser: KSerializer<T>, value: T, id: String, stamp: Stamp, deleted: Boolean): Record {
        val body = JsonObject((WireJson.encodeToJsonElement(ser, value) as JsonObject).filterKeys { it !in outside })
        return Record(space, kind, id, body, stamp, deleted)
    }

    private fun <T> model(r: Record, ser: KSerializer<T>): T {
        val around: Map<String, JsonElement> = mapOf(
            "id" to JsonPrimitive(r.id),
            "device_id" to JsonPrimitive(r.stamp.by),
            "updated_at" to JsonPrimitive(r.stamp.at),
            "deleted" to JsonPrimitive(r.deleted),
        )
        return lenient.decodeFromJsonElement(ser, JsonObject(r.body + around))
    }
}
