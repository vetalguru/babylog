package org.vetalguru.babylog.data

import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.offlinesync.RecordStore

/** An empty database becomes the phone [id]: every change made in it carries that id. */
fun BabyDatabase.asPhone(id: String): BabyDatabase = apply { RecordStore(SupportDb(openHelper.writableDatabase), newId = { id }) }

/** Takes in versions with the times and devices they have, as from the other phone. */
fun LocalStore.receive(vararg events: Event) = with(library) { records.load(events.map { LibraryRecords.of(home, it) }) }

/** Everything of a kind the phone holds, deleted ones too. */
suspend fun LocalStore.everyChild(): List<Child> = backups().everything().children
suspend fun LocalStore.everyEvent(): List<Event> = backups().everything().events
suspend fun LocalStore.everyContact(): List<Contact> = backups().everything().contacts
suspend fun LocalStore.everyPhoto(): List<Photo> = backups().everything().photos
