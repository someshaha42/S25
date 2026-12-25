package com.example.core.export

import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputCodecSupportCheckerTest {

    private fun decoder(
        name: String,
        mime: String,
        isSoftwareOnly: Boolean? = null,
        isHardwareAccelerated: Boolean? = null
    ) = EncoderCandidateDescriptor(
        name = name,
        isEncoder = false,
        supportedTypes = listOf(mime),
        isSoftwareOnlyFlag = isSoftwareOnly,
        isHardwareAcceleratedFlag = isHardwareAccelerated
    )

    @Test
    fun hardwareVideoDoesNotImplyHardwareAudio() {
        val decoders = listOf(
            decoder("c2.qti.avc.decoder", "video/avc", isSoftwareOnly = false, isHardwareAccelerated = true),
            decoder("c2.android.flac.decoder", "audio/flac", isSoftwareOnly = true, isHardwareAccelerated = false)
        )

        val videoReport = InputCodecSupportChecker.classifyDecoder("v1", "video/avc", isVideo = true, decoders = decoders)
        val audioReport = InputCodecSupportChecker.classifyDecoder("a1", "audio/flac", isVideo = false, decoders = decoders)

        assertEquals(CodecSupportTier.HARDWARE, videoReport.tier)
        assertEquals("c2.qti.avc.decoder", videoReport.preferredCodecName)
        assertFalse(videoReport.requiresSoftwareDecodeBridge)

        assertEquals(CodecSupportTier.SOFTWARE_ONLY, audioReport.tier)
        assertEquals("c2.android.flac.decoder", audioReport.preferredCodecName)
        assertTrue(audioReport.requiresSoftwareDecodeBridge)

        val audit = InputCodecAudit(listOf(videoReport), listOf(audioReport))
        assertTrue(audit.hasSoftwareDecodeFallback)
        assertFalse(audit.hasUnsupportedCodec)
        assertEquals("HW Video Decode · SW->HW Audio Bridge", audit.summaryLabel())
    }

    @Test
    fun rejectsSoftwareNamedDecodersFromHardwareTier() {
        val decoders = listOf(
            decoder("OMX.google.h264.decoder", "video/avc"),
            decoder("c2.android.avc.decoder", "video/avc"),
            decoder("ffmpeg.avc.decoder", "video/avc"),
            decoder("custom.sw.avc.decoder", "video/avc")
        )

        val report = InputCodecSupportChecker.classifyDecoder("v1", "video/avc", isVideo = true, decoders = decoders)

        assertEquals(CodecSupportTier.SOFTWARE_ONLY, report.tier)
        assertTrue(report.requiresSoftwareDecodeBridge)
    }

    @Test
    fun prefersVendorHardwareDecoderOverGenericHardwareDecoder() {
        val decoders = listOf(
            decoder("vendor.custom.avc.decoder", "video/avc", isSoftwareOnly = false, isHardwareAccelerated = true),
            decoder("c2.qti.avc.decoder", "video/avc", isSoftwareOnly = false, isHardwareAccelerated = true)
        )

        val report = InputCodecSupportChecker.classifyDecoder("v1", "video/avc", isVideo = true, decoders = decoders)

        assertEquals(CodecSupportTier.HARDWARE, report.tier)
        assertEquals("c2.qti.avc.decoder", report.preferredCodecName)
    }

    @Test
    fun reportsUnsupportedWhenNoMatchingDecoderExists() {
        val decoders = listOf(
            decoder("c2.qti.avc.decoder", "video/avc", isSoftwareOnly = false, isHardwareAccelerated = true)
        )

        val report = InputCodecSupportChecker.classifyDecoder("a1", "audio/x-unknown", isVideo = false, decoders = decoders)

        assertEquals(CodecSupportTier.UNSUPPORTED, report.tier)
        assertNull(report.preferredCodecName)

        val audit = InputCodecAudit(emptyList(), listOf(report))
        assertTrue(audit.hasUnsupportedCodec)
        assertEquals("Unsupported Audio", audit.summaryLabel())
    }

    @Test
    fun media3EligibilityAllowsCleanSingleVideoAndRejectsBlurOrOverlays() {
        val cleanVideo = EditorLayer(
            id = "v1",
            name = "Clip",
            type = LayerType.VIDEO,
            mediaUri = "content://media/video/1",
            startTimeUs = 0L,
            durationUs = 5_000_000L,
            baseTransform = TransformState()
        )
        val project = EditorProject(
            id = "p1",
            name = "Test",
            createdAtMillis = 0L,
            modifiedAtMillis = 0L,
            canvasBackground = CanvasBackgroundSettings(mode = CanvasBackgroundMode.SOLID_COLOR, colorArgb = 0xFF000000),
            layers = listOf(cleanVideo)
        )
        assertNotNull(Media3TransformerExporter.findEligibleVideoLayer(project))

        val blurredVideo = cleanVideo.copy(filter = FilterSettings(blur = 0.4f))
        assertNull(Media3TransformerExporter.findEligibleVideoLayer(project.copy(layers = listOf(blurredVideo))))

        val withOverlay = project.copy(
            layers = listOf(
                cleanVideo,
                EditorLayer(id = "t1", name = "Text", type = LayerType.TEXT, startTimeUs = 0L, durationUs = 5_000_000L)
            )
        )
        assertNull(Media3TransformerExporter.findEligibleVideoLayer(withOverlay))
    }
}
