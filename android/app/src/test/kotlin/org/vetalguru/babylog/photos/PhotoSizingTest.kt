package org.vetalguru.babylog.photos

import kotlin.test.assertEquals
import org.junit.Test

class PhotoSizingTest {
    @Test
    fun sampleSizeKeepsTheLongSideAtLeastTheTarget() {
        assertEquals(1, PhotoSizing.sampleSize(2048, 1536))
        assertEquals(1, PhotoSizing.sampleSize(4095, 3000))
        assertEquals(2, PhotoSizing.sampleSize(4096, 3072))
        // A 50 MP camera (8160x6120): 4 gives 2040 < 2048, so 2.
        assertEquals(2, PhotoSizing.sampleSize(8160, 6120))
        assertEquals(4, PhotoSizing.sampleSize(8192, 6144))
        assertEquals(1, PhotoSizing.sampleSize(640, 480))
        assertEquals(4, PhotoSizing.sampleSize(3000, 4000, maxSide = 1000))
    }

    @Test
    fun targetSizeShrinksTheLongSideAndKeepsTheRatio() {
        assertEquals(2048 to 1536, PhotoSizing.targetSize(4080, 3060))
        assertEquals(1536 to 2048, PhotoSizing.targetSize(3060, 4080))
        assertEquals(2048 to 1152, PhotoSizing.targetSize(4000, 2250))
        assertEquals(640 to 480, PhotoSizing.targetSize(640, 480))
        assertEquals(2048 to 2048, PhotoSizing.targetSize(2048, 2048))
        assertEquals(2048 to 1, PhotoSizing.targetSize(10000, 2))
    }

    @Test
    fun rotationFromExif() {
        assertEquals(listOf(0, 0, 0, 180, 0, 0, 90, 0, 270), (0..8).map { PhotoSizing.rotation(it) })
    }

    @Test
    fun sha256IsLowerCaseHex() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", PhotoFiles.sha256("abc".toByteArray()))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", PhotoFiles.sha256(ByteArray(0)))
    }
}
