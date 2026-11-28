package com.zoffcc.applications.trifa.fileshare

/**
 * Decision of the auto-accept ladder for one incoming transfer.
 *
 * The reason is kept instead of a plain boolean so that the caller can log
 * *why* a transfer was accepted, which is what makes support cases ("why did
 * the 60 MB video not download?") answerable.
 */
enum class AutoAcceptReason {
    /** matched the image rule */
    IMAGE,

    /** matched the video rule */
    VIDEO,

    /** matched the "everything up to N MB" rule */
    ANY,

    /** no rule matched - the user has to accept manually */
    NONE,
}

/** Metadata the decision depends on. */
data class IncomingTransfer(
    /** mime type guessed from the file name, `null` when unknown */
    val mimeType: String?,
    /** announced size in bytes, `-1` when unknown */
    val sizeBytes: Long,
)

/**
 * Pure implementation of the auto-accept rules.
 *
 * Rules are evaluated in a fixed order - image, video, everything - and the
 * first match wins, exactly like the legacy ladder. A rule matches when it is
 * enabled *and* the transfer is not larger than that rule's limit (inclusive).
 *
 * Unknown sizes (`sizeBytes < 0`) never match: accepting an unknown amount of
 * data on the user's mobile connection is worse than a manual confirmation.
 */
class FileAutoAcceptPolicy(
    private val acceptImages: Boolean,
    private val maxImageBytes: Long,
    private val acceptVideos: Boolean,
    private val maxVideoBytes: Long,
    private val acceptAnyFile: Boolean,
    private val maxAnyBytes: Long,
) {

    fun decide(transfer: IncomingTransfer): AutoAcceptReason {
        val size = transfer.sizeBytes
        if (size < 0L) return AutoAcceptReason.NONE
        val mime = transfer.mimeType

        if (acceptImages && mime != null && mime.startsWith("image/", ignoreCase = true) &&
            size <= maxImageBytes
        ) {
            return AutoAcceptReason.IMAGE
        }
        if (acceptVideos && mime != null && mime.startsWith("video/", ignoreCase = true) &&
            size <= maxVideoBytes
        ) {
            return AutoAcceptReason.VIDEO
        }
        if (acceptAnyFile && size <= maxAnyBytes) {
            return AutoAcceptReason.ANY
        }
        return AutoAcceptReason.NONE
    }

    companion object {
        /** Converts a "MB" setting into bytes the way the settings UI means it. */
        @JvmStatic
        fun megabytesToBytes(megabytes: Int): Long =
            if (megabytes <= 0) 0L else megabytes.toLong() * 1024L * 1024L
    }
}
