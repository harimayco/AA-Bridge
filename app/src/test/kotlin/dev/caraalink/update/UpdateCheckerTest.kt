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
    fun theFinalReleaseIsNeverOfferedOverItsOwnBeta() {
        // Deliberate: GitHub release metadata has no versionCode, so the app cannot tell whether
        // installing the final release over the beta would be refused as a downgrade. The beta
        // tester installs it by hand instead of being handed a download that fails.
        assertFalse(UpdateChecker.isNewer(latest = "1.5.0", installed = "1.5.0-beta1"))
        // A genuinely higher number is still offered.
        assertTrue(UpdateChecker.isNewer(latest = "1.6.0", installed = "1.5.0-beta1"))
    }

    @Test
    fun aPrereleaseIsRecognised() {
        assertTrue(UpdateChecker.isPrerelease("1.5.0-beta1"))
        assertTrue(UpdateChecker.isPrerelease("1.5.0-rc2"))
        assertFalse(UpdateChecker.isPrerelease("1.5.0"))
        assertFalse(UpdateChecker.isPrerelease("1.5"))
    }
}
