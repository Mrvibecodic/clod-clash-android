package com.github.kr328.clash.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlwaysOnStartTest {
    @Test
    fun startByAlwaysOnVpnIsRecognized() {
        assertTrue(isAlwaysOnStart("android.net.VpnService"))
    }

    @Test
    fun startWithoutActionIsNot() {
        assertFalse(isAlwaysOnStart(null))
    }
}
