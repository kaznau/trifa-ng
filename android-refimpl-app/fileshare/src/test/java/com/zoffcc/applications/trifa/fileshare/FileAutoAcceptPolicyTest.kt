package com.zoffcc.applications.trifa.fileshare

import org.junit.Assert.assertEquals
import org.junit.Test

class FileAutoAcceptPolicyTest {

    private val mb = 1024L * 1024L

    private fun policy(
        images: Boolean = true,
        maxImageMb: Int = 12,
        videos: Boolean = true,
        maxVideoMb: Int = 40,
        any: Boolean = true,
        maxAnyMb: Int = 200,
    ) = FileAutoAcceptPolicy(
        acceptImages = images,
        maxImageBytes = maxImageMb * mb,
        acceptVideos = videos,
        maxVideoBytes = maxVideoMb * mb,
        acceptAnyFile = any,
        maxAnyBytes = maxAnyMb * mb,
    )

    @Test
    fun acceptsImageInsideItsLimit() {
        assertEquals(
            AutoAcceptReason.IMAGE,
            policy().decide(IncomingTransfer("image/jpeg", 3 * mb)),
        )
    }

    @Test
    fun fallsThroughToAnyWhenImageIsTooLarge() {
        assertEquals(
            AutoAcceptReason.ANY,
            policy().decide(IncomingTransfer("image/jpeg", 20 * mb)),
        )
    }

    @Test
    fun rejectsWhenNothingMatches() {
        assertEquals(
            AutoAcceptReason.NONE,
            policy(any = false).decide(IncomingTransfer("image/jpeg", 20 * mb)),
        )
    }

    @Test
    fun acceptsVideoInsideItsLimit() {
        assertEquals(
            AutoAcceptReason.VIDEO,
            policy().decide(IncomingTransfer("video/mp4", 30 * mb)),
        )
    }

    @Test
    fun imageIsCheckedBeforeVideo() {
        // A malicious/odd mime that pretends to be both must not skip the image rule.
        assertEquals(
            AutoAcceptReason.IMAGE,
            policy().decide(IncomingTransfer("image/svg+xml", 1 * mb)),
        )
    }

    @Test
    fun unknownMimeStillUsesTheAnyRule() {
        assertEquals(
            AutoAcceptReason.ANY,
            policy().decide(IncomingTransfer(null, 2 * mb)),
        )
    }

    @Test
    fun unknownMimeWithoutAnyRuleIsRejected() {
        assertEquals(
            AutoAcceptReason.NONE,
            policy(images = true, videos = true, any = false)
                .decide(IncomingTransfer(null, 2 * mb)),
        )
    }

    @Test
    fun unknownSizeIsNeverAccepted() {
        assertEquals(
            AutoAcceptReason.NONE,
            policy().decide(IncomingTransfer("image/jpeg", -1L)),
        )
    }

    @Test
    fun limitIsInclusive() {
        assertEquals(
            AutoAcceptReason.IMAGE,
            policy().decide(IncomingTransfer("image/png", 12 * mb)),
        )
        assertEquals(
            AutoAcceptReason.ANY,
            policy().decide(IncomingTransfer("image/png", 12 * mb + 1)),
        )
    }

    @Test
    fun disabledRulesAreIgnored() {
        assertEquals(
            AutoAcceptReason.ANY,
            policy(images = false).decide(IncomingTransfer("image/jpeg", 1 * mb)),
        )
        assertEquals(
            AutoAcceptReason.NONE,
            policy(images = false, any = false).decide(IncomingTransfer("image/jpeg", 1 * mb)),
        )
    }

    @Test
    fun mimeMatchingIsCaseInsensitive() {
        assertEquals(
            AutoAcceptReason.IMAGE,
            policy().decide(IncomingTransfer("IMAGE/PNG", 1 * mb)),
        )
    }

    @Test
    fun audioFilesGoThroughTheAnyRule() {
        assertEquals(
            AutoAcceptReason.ANY,
            policy().decide(IncomingTransfer("audio/ogg", 5 * mb)),
        )
    }

    @Test
    fun zeroSizeIsAcceptedByAnEnabledRule() {
        // 0 bytes is a valid (empty) file, not "unknown".
        assertEquals(
            AutoAcceptReason.ANY,
            policy().decide(IncomingTransfer("application/octet-stream", 0L)),
        )
    }

    @Test
    fun megabytesToBytesUses1024() {
        // Pins the bug that shipped in TRIfA/ToLoShare/ToFShare as "* 1014 *".
        assertEquals(2048L * 1024L * 1024L, FileAutoAcceptPolicy.megabytesToBytes(2048))
        assertEquals(0L, FileAutoAcceptPolicy.megabytesToBytes(0))
        assertEquals(0L, FileAutoAcceptPolicy.megabytesToBytes(-5))
    }

    @Test
    fun everythingDisabledNeverAccepts() {
        val p = policy(images = false, videos = false, any = false)
        assertEquals(AutoAcceptReason.NONE, p.decide(IncomingTransfer("image/png", 1L)))
        assertEquals(AutoAcceptReason.NONE, p.decide(IncomingTransfer("video/mp4", 1L)))
        assertEquals(AutoAcceptReason.NONE, p.decide(IncomingTransfer(null, 1L)))
    }
}
