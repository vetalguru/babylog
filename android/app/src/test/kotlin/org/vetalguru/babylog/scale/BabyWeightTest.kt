package org.vetalguru.babylog.scale

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.vetalguru.babylog.scale.BabyWeight.Step

class BabyWeightTest {
    private fun r(grams: Int, stable: Boolean = true, removed: Boolean = false) = MiScale.Reading(grams, stable, removed, null)

    @Test
    fun adultThenAdultWithBaby() {
        val w = BabyWeight()
        assertFalse(w.accept(r(71_000, stable = false)))
        assertEquals(71_000, w.live)
        assertTrue(w.accept(r(72_350)))
        assertEquals(Step.WITH_BABY, w.step)
        // The same stay keeps sending the stable weight: it doesn't count twice.
        assertFalse(w.accept(r(72_350)))
        assertFalse(w.accept(r(72_340)))
        // Off the scale, then on with the baby.
        assertFalse(w.accept(r(72_350, removed = true)))
        assertNull(w.live)
        assertFalse(w.accept(r(77_000, stable = false)))
        assertTrue(w.accept(r(77_450)))
        assertEquals(Step.DONE, w.step)
        assertEquals(5_100, w.babyG)
        assertFalse(w.implausible)
        assertFalse(w.accept(r(80_000)), "done")
        assertEquals(BabyWeight.View(Step.DONE, 80_000, 72_350, 77_450, 5_100), w.view())
    }

    @Test
    fun pickingTheBabyUpWithoutSteppingOff() {
        val w = BabyWeight()
        w.accept(r(72_350))
        assertFalse(w.accept(r(72_600)), "a small sway isn't the baby")
        assertTrue(w.accept(r(77_450)))
        assertEquals(5_100, w.babyG)
    }

    @Test
    fun anImplausibleDifferenceAndStartingOver() {
        val w = BabyWeight()
        w.accept(r(72_350))
        w.accept(r(72_350, removed = true))
        w.accept(r(72_500))
        assertEquals(Step.DONE, w.step)
        assertNull(w.babyG, "150 g is no baby")
        assertTrue(w.implausible)
        w.reset()
        assertEquals(BabyWeight.View(Step.ADULT, null, null, null, null), w.view())
        assertFalse(w.implausible)
        w.accept(r(60_000))
        w.accept(r(60_000, removed = true))
        w.accept(r(95_000))
        assertNull(w.babyG, "35 kg is no baby either")
    }
}
