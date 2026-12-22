package org.vetalguru.babylog.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.WireJson

@Serializable
data class VersionInfo(val version: String, val commit: String, val api: String)

@Serializable
data class User(
    val id: Long,
    val login: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("household_id") val householdId: Long,
)

@Serializable
data class LoginRequest(val login: String, val password: String, @SerialName("device_name") val deviceName: String)

@Serializable
data class LoginResponse(val token: String, val user: User)

@Serializable
data class SyncRequest(
    val since: Long,
    val children: List<Child>,
    val events: List<Event>,
    val contacts: List<Contact> = emptyList(),
    val photos: List<Photo> = emptyList(),
)

@Serializable
data class SyncResponse(
    val cursor: Long,
    val more: Boolean,
    val children: List<Child>,
    val events: List<Event>,
    val contacts: List<Contact> = emptyList(),
    val photos: List<Photo> = emptyList(),
)

/** The server's error body (api/openapi.yaml, Error). */
@Serializable
data class ApiErrorBody(val error: String, val field: String? = null, val message: String? = null)

/** The server answered with an error status. */
class ApiException(val status: Int, val body: ApiErrorBody?) :
    IOException("HTTP $status ${body?.error ?: ""}${body?.field?.let { " $it" } ?: ""}${body?.message?.let { ": $it" } ?: ""}")

/**
 * The babylog server's API over HttpURLConnection: no extra library, and
 * the same JSON as the server's contract.
 */
class ApiClient(private val baseUrl: String, private val token: () -> String? = { null }, private val timeoutMs: Int = 15_000) {
    suspend fun version(): VersionInfo = call("GET", "/api/version", null, VersionInfo.serializer(), auth = false)

    suspend fun login(login: String, password: String, deviceName: String): LoginResponse = call(
        "POST",
        "/api/v1/auth/login",
        WireJson.encodeToString(LoginRequest.serializer(), LoginRequest(login, password, deviceName)),
        LoginResponse.serializer(),
        auth = false,
    )

    suspend fun sync(req: SyncRequest): SyncResponse =
        call("POST", "/api/v1/sync", WireJson.encodeToString(SyncRequest.serializer(), req), SyncResponse.serializer(), auth = true)

    /** Uploads the JPEG of a photo whose record the server already has. */
    suspend fun putPhotoFile(id: String, jpeg: ByteArray) {
        exchange("PUT", "/api/v1/photos/$id/file", jpeg, "image/jpeg", accept = "application/json", auth = true)
    }

    /** Downloads the JPEG of a photo. */
    suspend fun getPhotoFile(id: String): ByteArray =
        exchange("GET", "/api/v1/photos/$id/file", null, null, accept = "image/jpeg, application/json", auth = true)

    private suspend fun <T> call(method: String, path: String, body: String?, ser: KSerializer<T>, auth: Boolean): T {
        val bytes = exchange(method, path, body?.toByteArray(Charsets.UTF_8), "application/json", "application/json", auth)
        return WireJson.decodeFromString(ser, bytes.toString(Charsets.UTF_8))
    }

    /** One request; the body of a 2xx answer, or ApiException with the server's error. */
    private suspend fun exchange(
        method: String,
        path: String,
        body: ByteArray?,
        contentType: String?,
        accept: String,
        auth: Boolean,
    ): ByteArray = withContext(Dispatchers.IO) {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", accept)
            if (auth) token()?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                contentType?.let { conn.setRequestProperty("Content-Type", it) }
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val status = conn.responseCode
            if (status !in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE) {
                val text = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }
                val err = text?.let { runCatching { lenient.decodeFromString(ApiErrorBody.serializer(), it) }.getOrNull() }
                throw ApiException(status, err)
            }
            if (status == HttpURLConnection.HTTP_NO_CONTENT) ByteArray(0) else conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        // Error bodies may grow new keys; the records may not.
        val lenient = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    }
}
