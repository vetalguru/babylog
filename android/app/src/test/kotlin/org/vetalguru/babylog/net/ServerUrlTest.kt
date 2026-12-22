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
