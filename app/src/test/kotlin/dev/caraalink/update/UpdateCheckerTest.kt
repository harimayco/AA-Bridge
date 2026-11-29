package dev.caraalink.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The update check must never offer a download older than what is installed: Android refuses that
 * install (INSTALL_FAILED_VERSION_DOWNGRADE) and it reads as a broken app. A build ahead of the
 * latest release is normal here -- testers install branch builds.
 */
class UpdateCheckerTest {

    @Test
    fun aStrictlyNewerReleaseIsOffered() {
        assertTrue(UpdateChecker.isNewer(latest = "1.4.0", installed = "1.3.0"))
        assertTrue(UpdateChecker.isNewer(latest = "1.3.1", installed = "1.3.0"))
    }

    @Test
    fun theSameVersionIsNotAnUpdate() {
        assertFalse(UpdateChecker.isNewer(latest = "1.3.0", installed = "1.3.0"))
    }

    @Test
    fun aBuildAheadOfTheLatestReleaseIsNeverDowngraded() {
        // The regression this guards: a tester on 1.4.0 was offered the published 1.3.0.
        assertFalse(UpdateChecker.isNewer(latest = "1.3.0", installed = "1.4.0"))
        assertFalse(UpdateChecker.isNewer(latest = "1.9.9", installed = "1.10.0"))
    }

    @Test
    fun partsCompareNumericallyNotAsText() {
        // "1.10" sorts before "1.9" as a string; as version parts it is newer.
        assertTrue(UpdateChecker.isNewer(latest = "1.10.0", installed = "1.9.0"))
        assertFalse(UpdateChecker.isNewer(latest = "1.9.0", installed = "1.10.0"))
    }

    @Test
    fun missingAndSuffixedPartsCountAsZero() {
        assertTrue(UpdateChecker.isNewer(latest = "1.4", installed = "1.3.9"))
        assertFalse(UpdateChecker.isNewer(latest = "1.4.0", installed = "1.4"))
        assertFalse(UpdateChecker.isNewer(latest = "1.4.0-beta1", installed = "1.4.0"))
    }

    @Test
    fun theFinalReleaseIsNewerThanItsOwnBeta() {
        // Same numbers, but 1.4.0 supersedes 1.4.0-beta1, so a tester on the beta is told.
        assertTrue(UpdateChecker.isNewer(latest = "1.4.0", installed = "1.4.0-beta1"))
        // And one beta is newer than the previous beta.
        assertFalse(UpdateChecker.isNewer(latest = "1.4.0-beta1", installed = "1.4.0-beta1"))
    }

    @Test
    fun aPrereleaseIsRecognised() {
        assertTrue(UpdateChecker.isPrerelease("1.4.0-beta1"))
        assertTrue(UpdateChecker.isPrerelease("1.4.0-rc2"))
        assertFalse(UpdateChecker.isPrerelease("1.4.0"))
        assertFalse(UpdateChecker.isPrerelease("1.4"))
    }
}
