package org.vetalguru.babylog.net

import java.net.URI
import java.net.URISyntaxException

/**
 * The server's address as the user types it in Settings, made canonical:
 * scheme and host in lower case, no trailing slash, no query or fragment.
 * Release builds speak HTTPS only; plain HTTP is for debug builds and the
 * emulator's host.
 */
object ServerUrl {
    sealed interface Result {
        data class Ok(val url: String) : Result
        data class Error(val reason: String) : Result
    }

    fun parse(input: String, allowHttp: Boolean): Result {
        val s = input.trim()
        if (s.isEmpty()) return Result.Error("empty")
        val withScheme = if ("://" in s) s else "https://$s"
        val uri = try {
            URI(withScheme)
        } catch (_: URISyntaxException) {
            return Result.Error("invalid")
        }
        val scheme = uri.scheme?.lowercase() ?: return Result.Error("invalid")
        if (scheme != "https" && scheme != "http") return Result.Error("scheme")
        if (scheme == "http" && !allowHttp) return Result.Error("https_only")
        val host = uri.host?.lowercase() ?: return Result.Error("invalid")
        if (uri.rawQuery != null || uri.rawFragment != null || uri.rawUserInfo != null) return Result.Error("invalid")
        val port = if (uri.port == -1) "" else ":${uri.port}"
        val path = (uri.rawPath ?: "").trimEnd('/')
        return Result.Ok("$scheme://$host$port$path")
    }
}
