package org.vetalguru.babylog

/** The app's own version, as shown to the user. */
data class AppInfo(val versionName: String, val versionCode: Int) {
    /** "0.1.0 (100)", or "0.1.0 (100, debug)" for debug builds. */
    fun display(debug: Boolean): String =
        if (debug) "$versionName ($versionCode, debug)" else "$versionName ($versionCode)"

    companion object {
        /** The version this APK was built with. */
        fun current() = AppInfo(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
    }
}
