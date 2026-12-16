package dev.rapidfire.about

object SystemInfo {

    private val ANDROID_RELEASES = mapOf(33 to 13, 34 to 14, 35 to 15, 36 to 16, 37 to 17)

    /** "Android 14 (API 34)", or just "API n" when the release is not known. */
    fun androidLabel(api: Int): String =
        ANDROID_RELEASES[api]?.let { "Android $it (API $api)" } ?: "API $api"
}
