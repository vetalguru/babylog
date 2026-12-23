package org.vetalguru.babylog.settings

import java.io.IOException
import java.net.HttpURLConnection
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.ApiException
import org.vetalguru.babylog.net.ServerUrl
import org.vetalguru.babylog.net.User

/** HTTP 422, which HttpURLConnection has no constant for. */
private const val HTTP_UNPROCESSABLE = 422
private const val HTTP_TOO_MANY_REQUESTS = 429

/**
 * Signs this phone in: checks the address, that a babylog server with API
 * v1 answers there, then the login and password. Only a success changes
 * the settings.
 */
class SignIn(
    private val settings: Settings,
    private val allowHttp: Boolean,
    private val deviceName: String,
    private val apiFor: (String) -> ApiClient = { ApiClient(it) },
) {
    enum class Problem {
        URL_EMPTY,
        URL_INVALID,
        URL_SCHEME,
        URL_HTTPS_ONLY,
        UNREACHABLE,
        NOT_BABYLOG,
        WRONG_LOGIN_OR_PASSWORD,
        LOGIN_FORMAT,
        TOO_MANY_ATTEMPTS,
        SERVER_ERROR,
    }

    sealed interface Outcome {
        data class SignedIn(val user: User) : Outcome
        data class Failed(val problem: Problem) : Outcome
    }

    suspend fun run(serverUrl: String, login: String, password: String): Outcome {
        val url = when (val r = ServerUrl.parse(serverUrl, allowHttp)) {
            is ServerUrl.Result.Ok -> r.url

            is ServerUrl.Result.Error -> return Outcome.Failed(
                when (r.reason) {
                    "empty" -> Problem.URL_EMPTY
                    "scheme" -> Problem.URL_SCHEME
                    "https_only" -> Problem.URL_HTTPS_ONLY
                    else -> Problem.URL_INVALID
                },
            )
        }
        val api = apiFor(url)
        try {
            if (api.version().api != "v1") return Outcome.Failed(Problem.NOT_BABYLOG)
        } catch (_: ApiException) {
            return Outcome.Failed(Problem.NOT_BABYLOG)
        } catch (_: IOException) {
            return Outcome.Failed(Problem.UNREACHABLE)
        } catch (_: kotlinx.serialization.SerializationException) {
            return Outcome.Failed(Problem.NOT_BABYLOG)
        }
        val res = try {
            api.login(login, password, deviceName)
        } catch (e: ApiException) {
            return Outcome.Failed(
                when (e.status) {
                    HttpURLConnection.HTTP_UNAUTHORIZED -> Problem.WRONG_LOGIN_OR_PASSWORD
                    HTTP_UNPROCESSABLE -> Problem.LOGIN_FORMAT
                    HTTP_TOO_MANY_REQUESTS -> Problem.TOO_MANY_ATTEMPTS
                    else -> Problem.SERVER_ERROR
                },
            )
        } catch (_: IOException) {
            return Outcome.Failed(Problem.UNREACHABLE)
        }
        settings.saveSession(Session(url, res.token, res.user))
        return Outcome.SignedIn(res.user)
    }
}
