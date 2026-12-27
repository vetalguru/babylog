package org.vetalguru.babylog.sync

import android.content.Context
import android.content.SharedPreferences

/**
 * The folder on a NAS and how the last sync with it went, kept with the
 * app's settings. The password and the code stay on this phone: they are in
 * no copy, and the system's backup of the app is off.
 */
class FolderPrefs(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("babylog", Context.MODE_PRIVATE)

    /** Null when no folder is connected. */
    val address: FolderAddress? get() = prefs.getString(KEY_ADDRESS, null)?.let(FolderAddress::parse)
    val user: String get() = prefs.getString(KEY_USER, null).orEmpty()
    val password: String get() = prefs.getString(KEY_PASSWORD, null).orEmpty()

    /** Opens the records in the folder on another phone. Kept after [disconnect], so that this phone can come back. */
    var code: String?
        get() = prefs.getString(KEY_CODE, null)
        set(v) {
            prefs.edit().putString(KEY_CODE, v).commit()
        }

    /** The code was made here and the person has not said they put it away. */
    var codeIsNew: Boolean
        get() = prefs.getBoolean(KEY_CODE_NEW, false)
        set(v) {
            prefs.edit().putBoolean(KEY_CODE_NEW, v).commit()
        }

    /** When the last sync went well (ms); 0 for never. */
    val lastOk: Long get() = prefs.getLong(KEY_OK, 0)

    /** Why the last try failed, or null when it went well. */
    val problem: FolderProblem?
        get() = prefs.getString(KEY_PROBLEM, null)?.let { runCatching { FolderProblem.valueOf(it) }.getOrDefault(FolderProblem.OTHER) }

    fun connect(address: FolderAddress, user: String, password: String) {
        prefs.edit().putString(KEY_ADDRESS, address.text).putString(KEY_USER, user).putString(KEY_PASSWORD, password).commit()
    }

    fun disconnect() {
        listOf(KEY_ADDRESS, KEY_USER, KEY_PASSWORD, KEY_CODE_NEW, KEY_OK, KEY_PROBLEM)
            .fold(prefs.edit()) { e, key -> e.remove(key) }.commit()
    }

    fun synced(at: Long, problem: FolderProblem?) {
        prefs.edit().putLong(KEY_OK, at).putString(KEY_PROBLEM, problem?.name).commit()
    }

    fun failed(problem: FolderProblem) {
        prefs.edit().putString(KEY_PROBLEM, problem.name).commit()
    }

    private companion object {
        const val KEY_ADDRESS = "folder_address"
        const val KEY_USER = "folder_user"
        const val KEY_PASSWORD = "folder_password"
        const val KEY_CODE = "folder_code"
        const val KEY_CODE_NEW = "folder_code_new"
        const val KEY_OK = "folder_ok_at"
        const val KEY_PROBLEM = "folder_problem"
    }
}
