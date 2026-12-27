package org.vetalguru.babylog.sync

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.vetalguru.babylog.sync.FolderAddress.Smb
import org.vetalguru.babylog.sync.FolderAddress.WebDav

class FolderAddressTest {
    @Test
    fun networkFolders() {
        val want = Smb("nas", "Public", "home/babylog")
        for (s in listOf("//nas/Public/home/babylog", """\\NAS\Public\home\babylog\""", " smb://nas/Public/home/babylog ")) {
            assertEquals(want, FolderAddress.parse(s), s)
        }
        assertEquals("//nas/Public/home/babylog", want.text)
        assertEquals("//192.168.1.5/share", FolderAddress.parse("//192.168.1.5/share")?.text)
        // Tailscale encrypts on the way.
        assertEquals("nas.tail1234.ts.net", (FolderAddress.parse("//nas.tail1234.ts.net/share") as Smb).host)
        assertEquals("100.101.102.103", (FolderAddress.parse("//100.101.102.103/share") as Smb).host)
    }

    @Test
    fun webDav() {
        assertEquals(WebDav("https://example.org/dav/babylog"), FolderAddress.parse("https://example.org/dav/babylog/"))
        assertEquals(true, (FolderAddress.parse("http://nas:5005/babylog") as WebDav).plain)
        assertEquals(false, (FolderAddress.parse("https://nas:5006/babylog") as WebDav).plain)
    }

    @Test
    fun refused() {
        for (s in listOf("", "nas", "/storage/x", "//nas", "//example.org/share", "//8.8.8.8/share", "//100.128.0.1/share", "//user:pw@nas/share", "http://example.org/dav", "ftp://nas/x")) {
            assertNull(FolderAddress.parse(s), s)
        }
    }
}
