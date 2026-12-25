package org.vetalguru.babylog.backup

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Where the copies go and how the last one went, kept between starts. */
@RunWith(AndroidJUnit4::class)
class BackupPrefsTest {
    private fun prefs() = BackupPrefs(ApplicationProvider.getApplicationContext())

    @Test
    fun theFolderAndTheLastCopyAreKept() {
        val p = prefs()
        assertNull(p.folder)
        assertFalse(p.asked)
        assertEquals(0, p.lastOk)
        p.folder = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2Fbabylog"
        p.asked = true
        p.succeeded(42, "abc")
        assertEquals("abc", prefs().hash)
        assertEquals(42, prefs().lastOk)
        assertTrue(prefs().asked)

        p.failed("no permission for the folder")
        assertEquals("no permission for the folder", prefs().problem)
        assertEquals(42, prefs().lastOk, "the last good copy is still shown")
        p.succeeded(43, "abc")
        assertNull(prefs().problem)

        p.folder = "content://other/tree/x"
        assertNull(prefs().hash, "a new folder gets a copy at once")
    }

    @Test
    fun theFolderIsShownAsThePickerShowsIt() {
        assertEquals("Documents/babylog", folderLabel("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2Fbabylog"))
        assertEquals("Download", folderLabel("content://com.android.externalstorage.documents/tree/primary%3ADownload"))
        assertEquals("1234-ABCD", folderLabel("content://com.android.externalstorage.documents/tree/1234-ABCD%3A"))
    }
}
