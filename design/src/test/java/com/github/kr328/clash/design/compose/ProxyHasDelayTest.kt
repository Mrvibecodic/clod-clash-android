package com.github.kr328.clash.design.compose

import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.compose.screen.hasDelay
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyHasDelayTest {
    private fun proxy(name: String, isGroup: Boolean = false, current: String = "") =
        Proxy(name, name, "", "", 0, isGroup, current = current)

    @Test
    fun withTunnelEveryRowIsChecked() {
        for (row in listOf(proxy("A"), proxy("DIRECT"), proxy("G", isGroup = true))) assertTrue(row.hasDelay(offline = false))
    }

    @Test
    fun withoutTunnelOnlyServersAreChecked() {
        assertTrue(proxy("A").hasDelay(offline = true))
        assertTrue(proxy("G", isGroup = true, current = "A").hasDelay(offline = true))
        assertFalse(proxy("G", isGroup = true).hasDelay(offline = true))
        assertFalse(proxy("G", isGroup = true, current = "DIRECT").hasDelay(offline = true))
        assertFalse(proxy("DIRECT").hasDelay(offline = true))
    }
}
