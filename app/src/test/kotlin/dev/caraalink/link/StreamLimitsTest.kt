package dev.caraalink.link

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * "Lighter stream" caps what the car receives. The part that must not go wrong: the size the
 * encoder builds and the size we tell the car are the same, or the car shows a cropped or
 * squeezed picture -- so that contract is pinned here.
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
}
