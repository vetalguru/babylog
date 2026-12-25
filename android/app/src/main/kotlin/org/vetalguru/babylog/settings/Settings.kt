package org.vetalguru.babylog.settings

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import org.vetalguru.babylog.net.User
import org.vetalguru.babylog.record.ChartPeriod

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Who is signed in on this phone, and where. */
data class Session(val serverUrl: String, val token: String, val user: User)

/**
 * The phone's settings, in the app's private storage (not backed up:
 * allowBackup is off, so the token never leaves the phone).
 */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("babylog", Context.MODE_PRIVATE)

    /**
     * This installation's id: the device_id on every record it writes, and
     * the tie-breaker when two phones change a record in the same
     * millisecond. Made once, kept until the app's data is cleared.
     */
    val deviceId: String
        get() = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE, it).commit()
        }

    /** The last server address typed, kept after a sign-out to save typing. */
    val lastServerUrl: String? get() = prefs.getString(KEY_URL, null)

    val session: Session?
        get() {
            val url = prefs.getString(KEY_URL, null) ?: return null
            val token = prefs.getString(KEY_TOKEN, null) ?: return null
            val user = User(
                id = prefs.getLong(KEY_USER_ID, -1),
                login = prefs.getString(KEY_LOGIN, null) ?: return null,
                displayName = prefs.getString(KEY_NAME, null) ?: return null,
                householdId = prefs.getLong(KEY_HOUSEHOLD, -1),
            )
            return Session(url, token, user)
        }

    fun saveSession(s: Session) {
        prefs.edit()
            .putString(KEY_URL, s.serverUrl)
            .putString(KEY_TOKEN, s.token)
            .putLong(KEY_USER_ID, s.user.id)
            .putString(KEY_LOGIN, s.user.login)
            .putString(KEY_NAME, s.user.displayName)
            .putLong(KEY_HOUSEHOLD, s.user.householdId)
            .commit()
    }

    /** Light, dark, or follow the system. */
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        set(v) {
            prefs.edit().putString(KEY_THEME, v.name).commit()
        }

    /** Red, dim colours for night feedings; applies only while the theme is dark. */
    var redNight: Boolean
        get() = prefs.getBoolean(KEY_RED_NIGHT, false)
        set(v) {
            prefs.edit().putBoolean(KEY_RED_NIGHT, v).commit()
        }

    /** The child this phone shows (the app, the widget, the reminder); null: the first by name. */
    var currentChildId: String?
        get() = prefs.getString(KEY_CHILD, null)
        set(v) {
            prefs.edit().putString(KEY_CHILD, v).commit()
        }

    /** Minutes after the start of the last feeding to remind of the next; 0 is off. */
    var feedingReminderMinutes: Int
        get() = prefs.getInt(KEY_FEED_REMIND, 0)
        set(v) {
            prefs.edit().putInt(KEY_FEED_REMIND, v).commit()
        }

    /** The feeding (its start) the last reminder was about, so it comes once. */
    var remindedForFeeding: Long
        get() = prefs.getLong(KEY_REMINDED_FOR, 0L)
        set(v) {
            prefs.edit().putLong(KEY_REMINDED_FOR, v).commit()
        }

    /** The hour of the daily medicine reminder, or -1 when it is off. */
    var medicineReminderHour: Int
        get() = prefs.getInt(KEY_MED_REMIND, -1)
        set(v) {
            prefs.edit().putInt(KEY_MED_REMIND, v).commit()
        }

    /** The day (yyyy-mm-dd) the medicine reminder was last shown, so it comes once a day. */
    var remindedMedicineDay: String
        get() = prefs.getString(KEY_MED_REMINDED, "") ?: ""
        set(v) {
            prefs.edit().putString(KEY_MED_REMINDED, v).commit()
        }

    /** Whether to remind on this phone when a vaccination of the plan comes due; on unless turned off. */
    var vaccineReminder: Boolean
        get() = prefs.getBoolean(KEY_VAX_REMIND, true)
        set(v) {
            prefs.edit().putBoolean(KEY_VAX_REMIND, v).commit()
        }

    /** The planned doses ("child id:dose id") already reminded about, so each comes once. */
    var remindedVaccines: Set<String>
        get() = prefs.getStringSet(KEY_VAX_REMINDED, emptySet()).orEmpty().toSet()
        set(v) {
            prefs.edit().putStringSet(KEY_VAX_REMINDED, v).commit()
        }

    /** The period the charts show, kept on this phone. */
    var chartPeriod: ChartPeriod
        get() = ChartPeriod.of(prefs.getString(KEY_CHART_PERIOD, null))
        set(v) {
            prefs.edit().putString(KEY_CHART_PERIOD, v.name).commit()
        }

    /**
     * Records stay on this phone only, with no server, until one is
     * connected in More; everything works on its own then but sync.
     */
    var localOnly: Boolean
        get() = prefs.getBoolean(KEY_LOCAL_ONLY, false)
        set(v) {
            prefs.edit().putBoolean(KEY_LOCAL_ONLY, v).commit()
        }

    /** The phone asked once for notifications when the first timer started (they show it with a Stop button). */
    var timerNotificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_TIMER_ASKED, false)
        set(v) {
            prefs.edit().putBoolean(KEY_TIMER_ASKED, v).commit()
        }

    /** Forgets the token and the user; the server address stays. */
    fun signOut() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_USER_ID).remove(KEY_LOGIN).remove(KEY_NAME).remove(KEY_HOUSEHOLD).commit()
    }

    private companion object {
        const val KEY_DEVICE = "device_id"
        const val KEY_URL = "server_url"
        const val KEY_TOKEN = "token"
        const val KEY_USER_ID = "user_id"
        const val KEY_LOGIN = "login"
        const val KEY_NAME = "display_name"
        const val KEY_HOUSEHOLD = "household_id"
        const val KEY_THEME = "theme_mode"
        const val KEY_CHART_PERIOD = "chart_period"
        const val KEY_LOCAL_ONLY = "local_only"
        const val KEY_TIMER_ASKED = "timer_notifications_asked"
        const val KEY_RED_NIGHT = "red_night"
        const val KEY_FEED_REMIND = "feeding_reminder_minutes"
        const val KEY_CHILD = "current_child"
        const val KEY_REMINDED_FOR = "reminded_for_feeding"
        const val KEY_MED_REMIND = "medicine_reminder_hour"
        const val KEY_MED_REMINDED = "reminded_medicine_day"
        const val KEY_VAX_REMIND = "vaccine_reminder"
        const val KEY_VAX_REMINDED = "reminded_vaccines"
    }
}
