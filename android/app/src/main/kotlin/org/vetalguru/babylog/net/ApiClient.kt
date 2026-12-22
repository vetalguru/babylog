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
data class SyncRequest(val since: Long, val children: List<Child>, val events: List<Event>, val contacts: List<Contact> = emptyList())

@Serializable
data class SyncResponse(
    val cursor: Long,
    val more: Boolean,
    val children: List<Child>,
    val events: List<Event>,
    val contacts: List<Contact> = emptyList(),
    // Read now so a newer server does not break sync; kept from the photos
    // release on.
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

    private suspend fun <T> call(method: String, path: String, body: String?, ser: KSerializer<T>, auth: Boolean): T =
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("Accept", "application/json")
                if (auth) token()?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val status = conn.responseCode
                if (status !in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE) {
                    val text = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }
                    val err = text?.let { runCatching { lenient.decodeFromString(ApiErrorBody.serializer(), it) }.getOrNull() }
                    throw ApiException(status, err)
                }
                val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                WireJson.decodeFromString(ser, text)
            } finally {
                conn.disconnect()
            }
        }

    private companion object {
        // Error bodies may grow new keys; the records may not.
        val lenient = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    }
}
