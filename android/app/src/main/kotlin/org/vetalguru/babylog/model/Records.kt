package org.vetalguru.babylog.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * The records as the server's API carries them (api/openapi.yaml). Times are
 * milliseconds since the Unix epoch.
 */
@Serializable
data class Event(
    val id: String,
    @SerialName("child_id") val childId: String,
    val type: String,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("ended_at") val endedAt: Long? = null,
    val payload: JsonElement = JsonNull,
    @SerialName("device_id") val deviceId: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    // Read-only, set by the server.
    @SerialName("author_user_id") val authorUserId: Long? = null,
    @SerialName("server_seq") val serverSeq: Long? = null,
)

@Serializable
data class Child(
    val id: String,
    val name: String,
    @SerialName("birth_date") val birthDate: String? = null,
    val sex: String? = null,
    @SerialName("device_id") val deviceId: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    // Read-only, set by the server.
    @SerialName("server_seq") val serverSeq: Long? = null,
)

@Serializable
data class Contact(
    val id: String,
    val name: String,
    val role: String,
    val phone: String? = null,
    val telegram: String? = null,
    val note: String? = null,
    @SerialName("device_id") val deviceId: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    // Read-only, set by the server.
    @SerialName("server_seq") val serverSeq: Long? = null,
)

/**
 * A picture attached to an event. The JPEG goes up and down on its own
 * (/api/v1/photos/{id}/file); sha256 and size tie it to this version.
 */
@Serializable
data class Photo(
    val id: String,
    @SerialName("event_id") val eventId: String,
    @SerialName("taken_at") val takenAt: Long,
    val problem: Boolean = false,
    val note: String? = null,
    val sha256: String,
    val size: Long,
    @SerialName("device_id") val deviceId: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    // Read-only, set by the server.
    val uploaded: Boolean? = null,
    @SerialName("server_seq") val serverSeq: Long? = null,
)

/** The JSON settings for the server's API. */
val WireJson = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = false
}
