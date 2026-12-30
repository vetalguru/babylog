package org.vetalguru.babylog.ui

import android.content.res.Resources
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.FieldError

/**
 * What a refused record means, in the person's language: the field it is
 * about and what it takes, not the rule's English text.
 */
fun problemText(res: Resources, error: FieldError): String {
    val field = error.field.substringAfterLast('.')
    val text = when {
        field == "amount_ml" -> R.string.err_amount_ml
        field == "temperature_c" -> R.string.err_temperature
        field == "birth_date" -> R.string.err_birth_date
        field == "phone" -> R.string.err_phone
        field == "telegram" -> R.string.err_telegram
        field == "name" -> R.string.err_name
        field == "dose" -> R.string.err_dose
        field == "ended_at" && "24 hours after" in error.message -> R.string.err_longer_than_day
        field in setOf("started_at", "ended_at") -> R.string.err_times
        "weight_g" in error.message || field in setOf("weight_g", "length_mm", "head_mm") -> R.string.err_growth
        "wet and dirty" in error.message -> R.string.err_diaper
        field in setOf("note", "food", "amount") -> R.string.err_too_long
        else -> R.string.err_other
    }
    return res.getString(text)
}
