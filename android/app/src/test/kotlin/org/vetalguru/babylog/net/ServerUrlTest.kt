package org.vetalguru.babylog.net

import kotlin.test.assertEquals
import org.junit.Test
import org.vetalguru.babylog.net.ServerUrl.Result

class ServerUrlTest {
    @Test
    fun canonicalForms() {
        val cases = mapOf(
            "nas.tail1234.ts.net" to "https://nas.tail1234.ts.net",
            "  HTTPS://NAS.Tail1234.ts.net:8443/ " to "https://nas.tail1234.ts.net:8443",
            "https://example.org/babylog/" to "https://example.org/babylog",
            "100.101.102.103:8080" to "https://100.101.102.103:8080",
        )
        for ((input, want) in cases) assertEquals(Result.Ok(want), ServerUrl.parse(input, allowHttp = false), input)
    }

    @Test
    fun httpOnlyWhereAllowed() {
        assertEquals(Result.Error("https_only"), ServerUrl.parse("http://10.0.2.2:8080", allowHttp = false))
        assertEquals(Result.Ok("http://10.0.2.2:8080"), ServerUrl.parse("http://10.0.2.2:8080", allowHttp = true))
    }

    @Test
    fun httpToHomeNetworkInRelease() {
        val ok = listOf(
            "http://192.168.1.20:8080",
            "http://10.0.0.5:8080",
            "http://172.16.0.1",
            "http://172.31.255.254:8080",
            "http://nas:8080",
            "http://NAS.local:8080",
            "http://nas.lan",
            "http://nas.home.arpa:8080",
        )
        for (u in ok) assertEquals(Result.Ok(u.lowercase()), ServerUrl.parse(u, allowHttp = false), u)
        val refused = listOf(
            "http://8.8.8.8",
            "http://172.32.0.1",
            "http://172.15.0.1",
            "http://192.169.1.1",
            "http://100.101.102.103:8080",
            "http://example.org",
            "http://nas.tail1234.ts.net",
            "http://evil.local.example.org",
            "http://192.168.1",
            "http://256.168.1.1",
        )
        for (u in refused) assertEquals(Result.Error("https_only"), ServerUrl.parse(u, allowHttp = false), u)
    }

    @Test
    fun homeNetworkHosts() {
        for (h in listOf("192.168.0.1", "10.255.255.255", "172.20.1.1", "nas", "babylog.local", "nas.lan.")) {
            assertEquals(true, ServerUrl.isHomeNetwork(h), h)
        }
        for (h in listOf("", "1.2.3.4", "192.168.1.1.1", "babylog.ts.net", ".local", "x.lanx", "0177.0.0.1")) {
            assertEquals(false, ServerUrl.isHomeNetwork(h), h)
        }
    }

    @Test
    fun refused() {
        val cases = mapOf(
            "" to "empty",
            "   " to "empty",
            "ftp://nas" to "scheme",
            "https://" to "invalid",
            "https://nas/?x=1" to "invalid",
            "https://nas/#top" to "invalid",
            "https://user:pw@nas" to "invalid",
            "https://na s" to "invalid",
        )
        for ((input, want) in cases) assertEquals(Result.Error(want), ServerUrl.parse(input, allowHttp = true), "'$input'")
    }
}
