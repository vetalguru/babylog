package org.vetalguru.babylog.record

import android.content.res.Resources
import org.vetalguru.babylog.R

/**
 * "How long ago" in hours and minutes. The units are abbreviated in every
 * language, so no plural forms are needed: "2 h 05 min", "2 год 05 хв".
 */
sealed interface TimeAgo {
    data object JustNow : TimeAgo
    data class Minutes(val m: Long) : TimeAgo
    data class HoursMinutes(val h: Long, val m: Long) : TimeAgo

    fun text(res: Resources): String = when (this) {
        JustNow -> res.getString(R.string.ago_just_now)
        is Minutes -> res.getString(R.string.ago_minutes, m)
        is HoursMinutes -> res.getString(R.string.ago_hours_minutes, h, m)
    }

    companion object {
        /** Under a minute, or a time ahead of the clock, is "just now". */
        fun of(elapsedMs: Long): TimeAgo {
            val minutes = elapsedMs / 60_000
            return when {
                minutes < 1 -> JustNow
                minutes < 60 -> Minutes(minutes)
                else -> HoursMinutes(minutes / 60, minutes % 60)
            }
        }
    }
}
