package dev.rapidfire.about

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SystemInfoTest {

    @Test
    fun `known api levels get the release name`() {
        assertEquals("Android 14 (API 34)", SystemInfo.androidLabel(34))
        assertEquals("Android 15 (API 35)", SystemInfo.androidLabel(35))
    }

    @Test
    fun `unknown api levels fall back to the number`() {
        assertEquals("API 99", SystemInfo.androidLabel(99))
    }
}
