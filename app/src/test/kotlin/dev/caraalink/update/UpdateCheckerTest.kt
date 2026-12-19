package dev.caraalink.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun aHigherReleaseIsOffered() {
        assertTrue(UpdateChecker.isNewer("v1.4.1", "1.4.0"))
        assertTrue(UpdateChecker.isNewer("1.5.0", "1.4.9"))
        assertTrue(UpdateChecker.isNewer("2.0.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewer("v1.10.0", "1.9.0")) // numbers, not text
    }

    @Test
    fun theSameOrAnOlderReleaseIsNot() {
        assertFalse(UpdateChecker.isNewer("v1.4.0", "1.4.0"))
        assertFalse(UpdateChecker.isNewer("v1.4.0", "1.4.1"))
        assertFalse(UpdateChecker.isNewer("1.3.9", "1.4.0"))
    }

    @Test
    fun aShorterVersionCountsMissingPartsAsZero() {
        assertFalse(UpdateChecker.isNewer("1.4", "1.4.0"))
        assertTrue(UpdateChecker.isNewer("1.4.1", "1.4"))
    }

    @Test
    fun aTagThatIsNotAVersionIsNeverOffered() {
        assertFalse(UpdateChecker.isNewer("nightly", "1.4.0"))
        assertFalse(UpdateChecker.isNewer("", "1.4.0"))
    }
}
