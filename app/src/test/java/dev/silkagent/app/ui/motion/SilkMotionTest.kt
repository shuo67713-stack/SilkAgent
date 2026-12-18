package dev.silkagent.app.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SilkMotionTest {

    @Test
    fun springCurvesStartAtZeroAndSettleAtOne() {
        for (preset in SilkMotion.SpringPreset.entries) {
            val curve = SilkMotion.curve(preset)
            assertEquals(0f, curve.transform(0f), 0.0001f)
            assertEquals(1f, curve.transform(1f), 0.0001f)
            assertTrue("${preset.name} duration should be reasonable", curve.durationMs in 200..1200)
        }
    }

    @Test
    fun popSpringHasControlledBounceAndSoftHasNone() {
        val popPeak = SilkMotion.curve(SilkMotion.SpringPreset.POP).points.maxOrNull() ?: 0f
        val snapPeak = SilkMotion.curve(SilkMotion.SpringPreset.SNAP).points.maxOrNull() ?: 0f
        val softPeak = SilkMotion.curve(SilkMotion.SpringPreset.SOFT).points.maxOrNull() ?: 0f

        assertTrue("POP should have controlled overshoot (~1.03-1.06), was $popPeak", popPeak in 1.015f..1.08f)
        assertTrue("SNAP should have subtle micro-bounce (< POP), was $snapPeak vs $popPeak", snapPeak < popPeak)
        assertTrue("SOFT should stay critically/over-damped (<= 1.005), was $softPeak", softPeak <= 1.005f)
    }

    @Test
    fun scaledMsHonorsSpeedConstant() {
        assertEquals(155, SilkMotion.scaledMs(170))
        assertEquals(91, SilkMotion.scaledMs(100))
        assertEquals(182, SilkMotion.scaledMs(200))
    }
}
