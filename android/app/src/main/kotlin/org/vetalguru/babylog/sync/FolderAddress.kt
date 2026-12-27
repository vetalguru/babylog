package org.vetalguru.babylog.sync

import org.vetalguru.babylog.net.ServerUrl

/**
 * Where the shared folder is, as a person writes it: `//nas/share/babylog`
 * (also with `\\` or `smb:`) for a network folder, `https://nas/dav/babylog`
 * for WebDAV. The kind is seen from the address.
 */
sealed interface FolderAddress {
    /** How to show it, and how to keep it. */
    val text: String

    data class WebDav(val url: String) : FolderAddress {
        override val text get() = url

        /** The password goes unencrypted; [ServerUrl] lets that be only at home. */
        val plain get() = url.startsWith("http:")
    }

    data class Smb(val host: String, val share: String, val path: String) : FolderAddress {
        override val text get() = "//$host/$share" + if (path.isEmpty()) "" else "/$path"
    }

    companion object {
        /** Tailscale's names, and its addresses 100.64.0.0/10. */
        private val TAILSCALE = Regex("""[a-z0-9.-]+\.ts\.net|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])(\.\d{1,3}){2}""")

        /** Null when [input] is no address, or is an unencrypted one outside the home network. */
        fun parse(input: String): FolderAddress? {
            val s = input.trim().replace('\\', '/')
            return when {
                s.startsWith("smb:", ignoreCase = true) -> smb(s.drop("smb:".length))
                s.startsWith("//") -> smb(s)
                "://" in s -> (ServerUrl.parse(s, allowHttp = false) as? ServerUrl.Result.Ok)?.let { WebDav(it.url) }
                else -> null
            }
        }

        private fun smb(s: String): Smb? {
            val parts = s.split('/').filter { it.isNotBlank() }
            val host = parts.firstOrNull()?.takeIf { h -> h.none { it.isWhitespace() || it in "@:" } } ?: return null
            // SMB is not for the open internet; Tailscale encrypts on the way.
            if (parts.size < 2 || !(ServerUrl.isHomeNetwork(host) || TAILSCALE.matches(host.lowercase()))) return null
            return Smb(host.lowercase(), parts[1], parts.drop(2).joinToString("/"))
        }
    }
}
