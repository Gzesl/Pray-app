package com.example

import com.example.update.AppUpdateRepository.Companion.isNewerVersion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionTest {
    @Test
    fun newerPatchIsDetected() {
        assertTrue(isNewerVersion("1.0.12", "1.0.9"))
        assertTrue(isNewerVersion("v1.0.3", "1.0"))
        assertTrue(isNewerVersion("1.1", "1.0.40"))
    }

    @Test
    fun sameOrOlderIsNotNewer() {
        assertFalse(isNewerVersion("v1.0.5", "1.0.5"))
        assertFalse(isNewerVersion("1.0", "1.0.0"))
        assertFalse(isNewerVersion("1.0.4", "1.0.5"))
        assertFalse(isNewerVersion("garbage", "1.0"))
    }
}
