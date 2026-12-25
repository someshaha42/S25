package com.example.core.export

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import com.example.core.model.EditorLayer
import com.example.core.model.LayerType

/**
 * Hardware/software decode capability tier reported by [MediaCodecList] for an input track.
 */
enum class CodecSupportTier {
    HARDWARE,
    SOFTWARE_ONLY,
    UNSUPPORTED
}

/**
 * Per-track codec inspection result computed prior to export startup.
 * Video and audio tracks are always classified independently.
 */
data class TrackCodecReport(
    val layerId: String,
    val mime: String,
    val isVideo: Boolean,
    val tier: CodecSupportTier,
    val preferredCodecName: String? = null
) {
    val requiresSoftwareDecodeBridge: Boolean
        get() = tier == CodecSupportTier.SOFTWARE_ONLY
}

/**
 * Full pre-export codec audit across all active input media layers.
 */
data class InputCodecAudit(
    val videoTracks: List<TrackCodecReport>,
    val audioTracks: List<TrackCodecReport>
) {
    val hasSoftwareDecodeFallback: Boolean
        get() = videoTracks.any { it.requiresSoftwareDecodeBridge } ||
            audioTracks.any { it.requiresSoftwareDecodeBridge }

    val hasUnsupportedCodec: Boolean
        get() = videoTracks.any { it.tier == CodecSupportTier.UNSUPPORTED } ||
            audioTracks.any { it.tier == CodecSupportTier.UNSUPPORTED }

    fun summaryLabel(): String {
        val parts = buildList {
            if (videoTracks.any { it.tier == CodecSupportTier.HARDWARE }) {
                add("HW Video Decode")
            } else if (videoTracks.any { it.tier == CodecSupportTier.SOFTWARE_ONLY }) {
                add("SW->HW Video Bridge")
            } else if (videoTracks.any { it.tier == CodecSupportTier.UNSUPPORTED }) {
                add("Unsupported Video")
            }
            if (audioTracks.any { it.tier == CodecSupportTier.HARDWARE }) {
                add("HW Audio Decode")
            } else if (audioTracks.any { it.tier == CodecSupportTier.SOFTWARE_ONLY }) {
                add("SW->HW Audio Bridge")
            } else if (audioTracks.any { it.tier == CodecSupportTier.UNSUPPORTED }) {
                add("Unsupported Audio")
            }
        }
        return parts.joinToString(" · ").ifBlank { "Native Pipeline" }
    }
}

/**
 * Pre-export input codec checker using [MediaCodecList].
 *
 * Strictly evaluates video and audio decoders independently and never assumes that
 * hardware support for video implies hardware support for audio (or vice versa).
 * Software decoders (e.g., FLAC, Vorbis, legacy video codecs) are flagged for the
 * smart software-decode -> hardware-encode bridge instead of failing export.
 */
internal object InputCodecSupportChecker {

    private val softwareTokens = listOf(
        "omx.google.",
        "c2.android.",
        ".google.",
        ".sw.",
        "ffmpeg"
    )

    private val preferredVendorTokens = listOf(
        "qti",
        "qcom",
        "mtk",
        "exynos",
        "unisoc",
        "sec",
        "hisilicon",
        "kirin"
    )

    /**
     * Pure classification function for JVM unit testing and runtime reuse.
     */
    fun classifyDecoder(
        layerId: String,
        mime: String,
        isVideo: Boolean,
        decoders: List<EncoderCandidateDescriptor>
    ): TrackCodecReport {
        val matching = decoders.filter { candidate ->
            !candidate.isEncoder &&
                candidate.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        if (matching.isEmpty()) {
            return TrackCodecReport(
                layerId = layerId,
                mime = mime,
                isVideo = isVideo,
                tier = CodecSupportTier.UNSUPPORTED,
                preferredCodecName = null
            )
        }

        val hardware = matching
            .filter { isHardwareDecoderCandidate(it) }
            .sortedBy { vendorPriority(it.name) }

        return if (hardware.isNotEmpty()) {
            TrackCodecReport(
                layerId = layerId,
                mime = mime,
                isVideo = isVideo,
                tier = CodecSupportTier.HARDWARE,
                preferredCodecName = hardware.first().name
            )
        } else {
            TrackCodecReport(
                layerId = layerId,
                mime = mime,
                isVideo = isVideo,
                tier = CodecSupportTier.SOFTWARE_ONLY,
                preferredCodecName = matching.first().name
            )
        }
    }

    /**
     * Audits every active video and audio input track in [layers] via [MediaExtractor]
     * and [MediaCodecList].
     */
    fun auditLayers(context: Context, layers: List<EditorLayer>): InputCodecAudit {
        val decoders = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder }
                .map { toDecoderDescriptor(it) }
        }.getOrDefault(emptyList())

        val videoReports = mutableListOf<TrackCodecReport>()
        val audioReports = mutableListOf<TrackCodecReport>()

        for (layer in layers) {
            if (layer.isHidden) continue
            if (layer.type != LayerType.VIDEO && layer.type != LayerType.AUDIO) continue
            val uriStr = layer.mediaUri ?: continue
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: continue

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                var recordedVideo = false
                var recordedAudio = false
                for (i in 0 until extractor.trackCount) {
                    val mime = extractor.getTrackFormat(i)
                        .getString(MediaFormat.KEY_MIME)
                        ?.lowercase()
                        ?: continue
                    if (layer.type == LayerType.VIDEO && !recordedVideo && mime.startsWith("video/")) {
                        videoReports.add(classifyDecoder(layer.id, mime, isVideo = true, decoders = decoders))
                        recordedVideo = true
                    } else if (
                        !recordedAudio &&
                        mime.startsWith("audio/") &&
                        !layer.audio.isMuted &&
                        layer.audio.volume > 0.001f
                    ) {
                        audioReports.add(classifyDecoder(layer.id, mime, isVideo = false, decoders = decoders))
                        recordedAudio = true
                    }
                }
            } catch (_: Exception) {
                // Individual unreadable layers are skipped cleanly; export fallback handles them.
            } finally {
                runCatching { extractor.release() }
            }
        }

        return InputCodecAudit(
            videoTracks = videoReports,
            audioTracks = audioReports
        )
    }

    /**
     * Checks whether the device exposes at least one compatible software/platform decoder
     * (including `audio/raw` pass-through PCM) for [mime].
     */
    fun findCompatibleAudioDecoders(mime: String): List<MediaCodecInfo> {
        val targetMime = mime.lowercase()
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info ->
                    !info.isEncoder &&
                        info.supportedTypes.any { it.equals(targetMime, ignoreCase = true) }
                }
                .sortedWith(
                    compareBy<MediaCodecInfo> { !isHardwareDecoderDescriptor(toDecoderDescriptor(it)) }
                        .thenBy { vendorPriority(it.name) }
                )
        }.getOrDefault(emptyList())
    }

    private fun isHardwareDecoderCandidate(candidate: EncoderCandidateDescriptor): Boolean {
        if (candidate.isEncoder) return false
        return isHardwareDecoderDescriptor(candidate)
    }

    private fun isHardwareDecoderDescriptor(candidate: EncoderCandidateDescriptor): Boolean {
        val nameLower = candidate.name.lowercase()
        if (softwareTokens.any { nameLower.contains(it) }) return false
        if (candidate.isSoftwareOnlyFlag == true) return false
        if (candidate.isHardwareAcceleratedFlag == false) return false
        return true
    }

    private fun vendorPriority(codecName: String): Int {
        val lower = codecName.lowercase()
        val idx = preferredVendorTokens.indexOfFirst { lower.contains(it) }
        return if (idx >= 0) idx else preferredVendorTokens.size
    }

    private fun toDecoderDescriptor(info: MediaCodecInfo): EncoderCandidateDescriptor {
        val softwareFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isSoftwareOnly
        } else {
            null
        }
        val hardwareFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            null
        }
        return EncoderCandidateDescriptor(
            name = info.name,
            isEncoder = info.isEncoder,
            supportedTypes = info.supportedTypes.toList(),
            isSoftwareOnlyFlag = softwareFlag,
            isHardwareAcceleratedFlag = hardwareFlag
        )
    }
}
