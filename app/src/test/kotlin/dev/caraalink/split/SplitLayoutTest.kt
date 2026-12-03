package dev.caraalink.split

import dev.caraalink.aa.AaServiceDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitLayoutTest {

    @Test
    fun clampKeepsThirtyPercentEachSide() {
        assertEquals(0.3f, SplitLayout.clamp(0.1f))
        assertEquals(0.7f, SplitLayout.clamp(0.95f))
        assertEquals(0.6f, SplitLayout.clamp(0.6f))
    }

    @Test
    fun aaWidthExcludesDivider() = assertEquals(1138, SplitLayout.aaWidth(1920, 0.6f)) // (1920-24)*0.6 = 1137.6

    @Test
    fun fractionFromDividerDependsOnSide() {
        assertEquals(0.3f, SplitLayout.fractionAt(480f, 1920, AaSide.LEFT), 0.01f) // ~0.25, clamped
        assertEquals(0.7f, SplitLayout.fractionAt(480f, 1920, AaSide.RIGHT), 0.01f)
        assertEquals(0.5f, SplitLayout.fractionAt(960f, 1920, AaSide.LEFT), 0.01f)
    }

    @Test
    fun areaIsFullScreenWhenDisabledPortraitOrUnknown() {
        assertEquals(1920 to 720, SplitLayout.aaArea(1920, 720, false, 0.6f))
        assertEquals(720 to 1280, SplitLayout.aaArea(720, 1280, true, 0.6f))
        assertEquals(0 to 0, SplitLayout.aaArea(0, 0, true, 0.6f))
        assertEquals(1138 to 720, SplitLayout.aaArea(1920, 720, true, 0.6f))
    }

    @Test
    fun marginForSplitAreaNarrowsAndroidAuto() {
        val (wm, hm) = AaServiceDiscovery.autoMargin(AaServiceDiscovery.AaResolution.R1920X1080, 1138, 720)
        assertTrue(wm > 0) // 1138x720 (1.58:1) is narrower than 16:9 -> crop width
        assertEquals(0, hm)
    }

    @Test
    fun refitOnlyWhenWidthReallyChanged() {
        val t = RefitTracker(1138)
        assertFalse(t.needsRefit(1142))
        assertTrue(t.needsRefit(900))
        t.applied(900)
        assertFalse(t.needsRefit(900))
    }

    @Test
    fun refitWaitsWhileOneIsInProgress() {
        val t = RefitTracker(1138)
        t.inProgress = true
        assertFalse(t.needsRefit(700)) // caller retries once inProgress clears
    }
}
