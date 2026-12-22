package org.vetalguru.babylog.photos

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhotoFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun writesByShaOnceAndLeavesNoTemporaryFile() {
        val dir = File(tmp.root, "photos")
        val files = PhotoFiles(dir)
        val sha = files.write("abc".toByteArray())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha)
        assertEquals(sha, files.write("abc".toByteArray()))
        assertEquals(listOf("$sha.jpg"), dir.list()!!.toList())
        assertEquals("abc", files.read(sha).toString(Charsets.UTF_8))
        assertTrue(files.has(sha))
    }

    @Test
    fun keepOnlyRemovesOldFilesNoPhotoUses() {
        val dir = tmp.newFolder("photos")
        val files = PhotoFiles(dir)
        val now = 1_797_969_600_000L
        val live = files.write(byteArrayOf(1))
        val dead = files.write(byteArrayOf(2))
        val young = files.write(byteArrayOf(3))
        File(dir, "$live.jpg").setLastModified(now - 2 * PhotoFiles.GRACE_MS)
        File(dir, "$dead.jpg").setLastModified(now - 2 * PhotoFiles.GRACE_MS)
        File(dir, "$young.jpg").setLastModified(now - 1000)
        File(dir, ".photo-1.tmp").writeText("x")
        File(dir, ".photo-1.tmp").setLastModified(now - 2 * PhotoFiles.GRACE_MS)

        assertEquals(1, files.keepOnly(setOf(live), now))
        assertEquals(listOf(".photo-1.tmp", "$live.jpg", "$young.jpg").sorted(), dir.list()!!.sorted())
    }
}
