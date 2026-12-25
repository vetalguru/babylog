package org.vetalguru.babylog.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

/** Where the automatic copies go and how the last one went, kept with the app's settings. */
class BackupPrefs(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("babylog", Context.MODE_PRIVATE)

    /** The folder picked for the copies (a document tree), or null. */
    var folder: String?
        get() = prefs.getString(KEY_FOLDER, null)
        set(v) {
            prefs.edit().putString(KEY_FOLDER, v).remove(KEY_HASH).commit()
        }

    /** The user saw the offer to pick a folder at the start (picked one or chose later). */
    var asked: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(v) {
            prefs.edit().putBoolean(KEY_ASKED, v).commit()
        }

    /** When the last copy was written, or the last check found the copy current (ms); 0 for never. */
    val lastOk: Long get() = prefs.getLong(KEY_OK, 0)

    /** Why the last try failed, or null when it went well. */
    val problem: String? get() = prefs.getString(KEY_PROBLEM, null)

    /** The hash of the data in the newest copy, to skip writing the same again. */
    val hash: String? get() = prefs.getString(KEY_HASH, null)

    fun succeeded(at: Long, hash: String) {
        prefs.edit().putLong(KEY_OK, at).putString(KEY_HASH, hash).remove(KEY_PROBLEM).commit()
    }

    fun failed(problem: String) {
        prefs.edit().putString(KEY_PROBLEM, problem).commit()
    }

    private companion object {
        const val KEY_FOLDER = "backup_folder"
        const val KEY_ASKED = "backup_asked"
        const val KEY_OK = "backup_ok_at"
        const val KEY_PROBLEM = "backup_problem"
        const val KEY_HASH = "backup_hash"
    }
}

/** The folder's place as the picker shows it: "Documents/babylog" from primary:Documents/babylog. */
fun folderLabel(tree: String): String {
    val id = Uri.decode(tree.substringAfterLast("/tree/", tree))
    return id.substringAfter(':').ifEmpty { id.substringBefore(':') }
}
