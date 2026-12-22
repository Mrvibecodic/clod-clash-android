package com.github.kr328.clash.design.compose.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowAlphaTest {
    @Test
    fun goesUpAndBackWithinThePeriod() {
        assertEquals(0.25f, glowAlpha(0f), 0.001f)
        assertEquals(0.55f, glowAlpha(1.4f), 0.001f)
        assertEquals(0.25f, glowAlpha(2.8f), 0.001f)
        assertEquals(glowAlpha(0.5f), glowAlpha(2.3f), 0.001f)
        assertEquals(glowAlpha(0.5f), glowAlpha(2.8f + 0.5f), 0.001f)
    }

    @Test
    fun stoppedClockGlowsEvenly() {
        assertEquals(0.4f, glowAlpha(Float.NaN), 0.001f)
    }

    @Test
    fun neverLeavesItsRange() {
        generateSequence(0f) { it + 0.033f }.takeWhile { it < 60f }.forEach {
            assertTrue("at $it", glowAlpha(it) in 0.2499f..0.5501f)
        }
    }
}
