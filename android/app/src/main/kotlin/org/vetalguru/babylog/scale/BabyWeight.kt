package org.vetalguru.babylog.scale

/**
 * "Adult with the baby, minus the adult": first the adult steps on alone,
 * then holding the baby; the baby's weight is the difference. Each step
 * takes the first stable reading after the scale was empty, or once the
 * weight has changed by more than [STEP_G] (the adult picked the baby up
 * without stepping off), so one stay on the scale gives one weight.
 */
class BabyWeight {
    enum class Step { ADULT, WITH_BABY, DONE }

    var step: Step = Step.ADULT
        private set
    var adultG: Int? = null
        private set
    var togetherG: Int? = null
        private set

    /** The latest weight shown while the scale settles. */
    var live: Int? = null
        private set

    private var armed = true

    /** The baby's weight in grams once both steps are done and it makes sense. */
    val babyG: Int? get() = adultG?.let { a -> togetherG?.let { t -> (t - a).takeIf { it in MIN_BABY_G..MAX_BABY_G } } }

    /** True when both steps are done but the difference isn't a baby's weight. */
    val implausible: Boolean get() = step == Step.DONE && babyG == null

    /** Feeds one reading; true when it moved to the next step. */
    fun accept(r: MiScale.Reading): Boolean {
        if (r.removed) {
            armed = true
            live = null
            return false
        }
        live = r.grams
        val last = togetherG ?: adultG
        val changed = last != null && kotlin.math.abs(r.grams - last) > STEP_G
        if (!r.stable || !(armed || changed) || step == Step.DONE) return false
        armed = false
        when (step) {
            Step.ADULT -> {
                adultG = r.grams
                step = Step.WITH_BABY
            }

            Step.WITH_BABY -> {
                togetherG = r.grams
                step = Step.DONE
            }

            Step.DONE -> return false
        }
        return true
    }

    /** What to show now. */
    data class View(val step: Step, val live: Int?, val adultG: Int?, val togetherG: Int?, val babyG: Int?)

    fun view() = View(step, live, adultG, togetherG, babyG)

    /** Starts over from the adult alone. */
    fun reset() {
        step = Step.ADULT
        adultG = null
        togetherG = null
        live = null
        armed = true
    }

    companion object {
        const val MIN_BABY_G = 500
        const val MAX_BABY_G = 30_000
        const val STEP_G = 300
    }
}
