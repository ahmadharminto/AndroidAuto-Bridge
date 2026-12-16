package dev.caraalink.split

import dev.caraalink.video.CarScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefitFlagTest {

    @Test
    fun closedDuringRefitEndsItSoAndroidAutoCanReopen() {
        val f = RefitFlag()
        assertTrue(f.begin(streaming = true))
        assertTrue(f.onScreen(CarScreen.CLOSED))
        assertFalse(f.active)
    }

    @Test
    fun startingKeepsTheRefitGoing() {
        val f = RefitFlag()
        f.begin(streaming = true)
        assertFalse(f.onScreen(CarScreen.STARTING))
        assertTrue(f.active)
    }

    @Test
    fun noRefitWhileAndroidAutoIsStillHandshaking() {
        val f = RefitFlag()
        assertFalse(f.begin(streaming = false))
        assertFalse(f.active)
    }

    @Test
    fun secondRefitRefusedWhileOneRuns() {
        val f = RefitFlag()
        f.begin(streaming = true)
        assertFalse(f.begin(streaming = true))
    }

    @Test
    fun firstVideoFrameEndsTheRefitOnce() {
        val f = RefitFlag()
        f.begin(streaming = true)
        assertTrue(f.end())
        assertFalse(f.end())
    }
}
