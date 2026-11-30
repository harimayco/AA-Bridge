package dev.caraalink.link

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings > Video stream cap. The part that must not go wrong: the size the encoder builds and
 * the size we tell the car are the same, or the car shows a cropped or squeezed picture -- so that
 * contract is pinned here, along with the ladder itself.
 */
class StreamLimitsTest {

    private fun request(width: Int, height: Int, fps: Int, bitRate: Int): CaptureConfig =
        CaptureConfig(width, height, fps, 1, bitRate, 1, 0, 0)

    @Test
    fun offMeansTheCarsOwnRequestIsUsedVerbatim() {
        val car = request(1920, 720, 30, 4_194_304)

        assertSame(car, car.clampedTo(null))
    }

    @Test
    fun aCarAskingLessThanTheCapIsLeftAlone() {
        val small = request(1024, 600, 30, 1_500_000)

        assertEquals(small, small.clampedTo(StreamLimits()))
    }

    @Test
    fun theForced1920By720RequestIsScaledDownKeepingAspect() {
        // CarbitLink's own logged request: 1920x720 @ 4.1 Mbps.
        val capped = request(1920, 720, 30, 4_194_304).clampedTo(StreamLimits())

        assertEquals(1280, capped.width)
        // 720 * 1280/1920 = 480: same 2.67:1 shape, so nothing is cropped.
        assertEquals(480, capped.height)
        assertEquals(2_500_000, capped.bitRate)
        assertEquals(30, capped.wantFps)
    }

    @Test
    fun aTallerCarIsBoundedByHeightInstead() {
        val capped = request(1080, 1920, 30, 4_000_000).clampedTo(StreamLimits())

        assertEquals(720, capped.height)
        // 1080 * 720/1920 = 405.
        assertEquals(405, capped.width)
    }

    @Test
    fun pullModeKeepsItsZeroFps() {
        // wantFps=0 means "the car pulls", not "0 frames": capping it to 0 would stop the picture.
        val capped = request(1920, 720, 0, 4_194_304).clampedTo(StreamLimits())

        assertEquals(0, capped.wantFps)
    }

    @Test
    fun aFasterRequestIsCappedToTheLimit() {
        assertEquals(30, request(1280, 720, 60, 2_000_000).clampedTo(StreamLimits()).wantFps)
    }

    @Test
    fun theSizeTheCameraIsToldToEncodeMatchesTheReplySentToTheCar() {
        // The reply carries encodeWidth/encodeHeight (aligned); the encoder is built from the same
        // CaptureConfig. Assert both come from one calculation rather than two.
        val capped = request(1920, 720, 30, 4_194_304).clampedTo(StreamLimits())

        assertEquals(1280, capped.encodeWidth)
        assertEquals(480, capped.encodeHeight)
    }

    @Test
    fun anUnusableSizeIsNotCappedIntoGarbage() {
        // A malformed or empty CONFIG_CAPTURE must pass through untouched, not be turned into 16x16.
        val broken = request(0, 0, 0, 0)

        assertEquals(broken, broken.clampedTo(StreamLimits()))
    }

    @Test
    fun theRequestIsParsedThenCapped() {
        // End to end across the wire layout: parse a real 1920x720 body, then apply the cap.
        val body = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(1920).putShort(720).putInt(0).putInt(2).putInt(0)
            .putShort(0).putShort(0).putInt(4_194_304).array()

        val capped = CaptureConfig.parse(body).clampedTo(StreamLimits())

        assertEquals(1280 to 480, capped.width to capped.height)
    }

    @Test
    fun offMeansNoCapAtAll() {
        assertNull(limitsFor(dev.caraalink.settings.AppSettings.StreamPreset.OFF))
    }

    @Test
    fun everyTierStepsPixelsDownAndKeepsTheCarsShape() {
        // CarbitLink's own 1920x720 (2.67:1) panel: each tier must keep that shape, so nothing is
        // cropped or squeezed -- only scaled. Exact pixels are deliberately not asserted: the
        // clamp is float arithmetic, and what matters is smaller each step, same aspect.
        val carAspect = 1920.0 / 720
        val car = request(1920, 720, 30, 4_194_304)
        val sizes = dev.caraalink.settings.AppSettings.StreamPreset.entries
            .filter { it != dev.caraalink.settings.AppSettings.StreamPreset.OFF }
            .map { car.clampedTo(limitsFor(it)) }
            .map { it.width to it.height }

        assertEquals(3, sizes.size)
        for (i in 1 until sizes.size) {
            assertTrue("tier $i is smaller: ${sizes[i]} vs ${sizes[i - 1]}", sizes[i].first < sizes[i - 1].first)
        }
        for ((w, h) in sizes) {
            assertEquals("aspect of ${w}x$h", carAspect, w.toDouble() / h, 0.01)
        }
    }

    @Test
    fun eachTierCarriesAtLeastAsManyBitsPerPixelAsTheOneAbove() {
        // The point of the ladder: going down a tier must never mean a blockier picture, only a
        // smaller one. Sized the way the app actually sends: [clampedTo] scales the car's request
        // but leaves wantFps=0 in pull mode, and CarSession is what turns that into a real rate.
        val car = request(1920, 720, 0, 4_194_304)
        fun density(preset: dev.caraalink.settings.AppSettings.StreamPreset): Double {
            val cfg = car.clampedTo(limitsFor(preset))
            val fps = limitsFor(preset)?.maxFps ?: 30
            return cfg.bitRate.toDouble() / (cfg.encodeWidth.toDouble() * cfg.encodeHeight * fps)
        }
        val light = density(dev.caraalink.settings.AppSettings.StreamPreset.LIGHT)
        val medium = density(dev.caraalink.settings.AppSettings.StreamPreset.MEDIUM)
        val strong = density(dev.caraalink.settings.AppSettings.StreamPreset.STRONG)
        assertTrue("medium $medium >= light $light", medium >= light)
        assertTrue("strong $strong >= medium $medium", strong >= medium)
    }

    @Test
    fun theStrongTierAlsoCutsTheFrameRate() {
        // A decoder that cannot sustain 30 fps looks better at a steady 24 than at a struggling 30.
        val capped = request(1920, 720, 30, 4_194_304)
            .clampedTo(limitsFor(dev.caraalink.settings.AppSettings.StreamPreset.STRONG))

        assertEquals(24, capped.wantFps)
    }

    @Test
    fun pullModeSurvivesEveryTier() {
        for (preset in dev.caraalink.settings.AppSettings.StreamPreset.entries) {
            assertEquals(
                "preset $preset",
                0,
                request(1920, 720, 0, 4_194_304).clampedTo(limitsFor(preset)).wantFps,
            )
        }
    }
}
