package com.example.core.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareFirstEncoderSelectorTest {

    private fun hw(name: String, mime: String) = EncoderCandidateDescriptor(
        name = name,
        isEncoder = true,
        supportedTypes = listOf(mime),
        isSoftwareOnlyFlag = false,
        isHardwareAcceleratedFlag = true
    )

    private fun sw(name: String, mime: String) = EncoderCandidateDescriptor(
        name = name,
        isEncoder = true,
        supportedTypes = listOf(mime),
        isSoftwareOnlyFlag = true,
        isHardwareAcceleratedFlag = false
    )

    @Test
    fun hardwareFirstPicksCompatibleHardwareAndSkipsSoftwareAndIncompatible() {
        val selector = IndependentEncoderSelector<String, String>(ExportEncoderKind.VIDEO)
        val attempted = mutableListOf<String>()
        var fallbackCalled = false

        val started = selector.selectAndStart(
            mime = "video/avc",
            config = "1280x720@25",
            discoverCandidates = {
                listOf(
                    sw("c2.android.avc.encoder", "video/avc"),
                    hw("c2.vendor.incompatible", "video/avc"),
                    hw("c2.qti.avc.encoder", "video/avc")
                )
            },
            isCompatible = { candidate, _, _ -> candidate.name != "c2.vendor.incompatible" },
            startByName = { name, _, _ ->
                attempted.add(name)
                EncoderStartAttempt(handle = "codec:$name", codecName = name)
            },
            startSystemFallback = { _, _, _ ->
                fallbackCalled = true
                error("Fallback should not be invoked when compatible hardware starts")
            },
            startLocked = { _, _ -> error("Not locked yet") }
        )

        assertEquals(ExportEncoderKind.VIDEO, started.kind)
        assertEquals(ExportEncoderOrigin.HARDWARE, started.origin)
        assertEquals("c2.qti.avc.encoder", started.codecName)
        assertEquals(listOf("c2.qti.avc.encoder"), attempted)
        assertFalse(fallbackCalled)
        assertFalse("Should not lock until media input starts", selector.isLocked)
    }

    @Test
    fun hardwareFailureDuringStartupFallsBackToAndroidSystem() {
        val selector = IndependentEncoderSelector<String, String>(ExportEncoderKind.AUDIO)
        val hwAttempts = mutableListOf<String>()
        var fallbackFailedSet: Set<String> = emptySet()

        val started = selector.selectAndStart(
            mime = "audio/mp4a-latm",
            config = "44100/2/96000",
            discoverCandidates = {
                listOf(
                    hw("c2.mtk.aac.encoder", "audio/mp4a-latm"),
                    hw("c2.vendor.aac.encoder", "audio/mp4a-latm")
                )
            },
            isCompatible = { _, _, _ -> true },
            startByName = { name, _, _ ->
                hwAttempts.add(name)
                throw IllegalStateException("start() failed on $name")
            },
            startSystemFallback = { _, _, failed ->
                fallbackFailedSet = failed
                EncoderStartAttempt(handle = "sys:c2.android.aac.encoder", codecName = "c2.android.aac.encoder")
            },
            startLocked = { _, _ -> error("Not locked yet") }
        )

        assertEquals(listOf("c2.mtk.aac.encoder", "c2.vendor.aac.encoder"), hwAttempts)
        assertEquals(setOf("c2.mtk.aac.encoder", "c2.vendor.aac.encoder"), fallbackFailedSet)
        assertEquals(ExportEncoderOrigin.SYSTEM_FALLBACK, started.origin)
        assertEquals("c2.android.aac.encoder", started.codecName)
    }

    @Test
    fun discoveryExceptionFallsBackToAndroidSystem() {
        val selector = IndependentEncoderSelector<String, String>(ExportEncoderKind.VIDEO)

        val started = selector.selectAndStart(
            mime = "video/avc",
            config = "1280x720@25",
            discoverCandidates = { throw RuntimeException("MediaCodecList unavailable") },
            isCompatible = { _, _, _ -> error("Should not verify when discovery threw") },
            startByName = { _, _, _ -> error("Should not start hardware when discovery threw") },
            startSystemFallback = { _, _, failed ->
                assertTrue(failed.isEmpty())
                EncoderStartAttempt(handle = "sys:fallback", codecName = "c2.android.avc.encoder")
            },
            startLocked = { _, _ -> error("Not locked yet") }
        )

        assertEquals(ExportEncoderOrigin.SYSTEM_FALLBACK, started.origin)
        assertEquals("c2.android.avc.encoder", started.codecName)
    }

    @Test
    fun lockAfterInputStartedStopsAllDiscoveryComparisonAndSwitching() {
        val selector = IndependentEncoderSelector<String, String>(ExportEncoderKind.VIDEO)
        var discoverCalls = 0
        var compatCalls = 0
        var startByNameCalls = 0
        var fallbackCalls = 0
        var lockedReuseCalls = 0

        val initial = selector.selectAndStart(
            mime = "video/avc",
            config = "1280x720@25",
            discoverCandidates = {
                discoverCalls++
                listOf(hw("c2.qti.avc.encoder", "video/avc"))
            },
            isCompatible = { _, _, _ ->
                compatCalls++
                true
            },
            startByName = { name, _, _ ->
                startByNameCalls++
                EncoderStartAttempt(handle = "hw:$name", codecName = name, colorFormat = 0x7F000789, fps = 25)
            },
            startSystemFallback = { _, _, _ ->
                fallbackCalls++
                error("Fallback should not be called")
            },
            startLocked = { _, _ -> error("Not locked on first call") }
        )

        val locked = selector.lockAfterInputStarted(initial)
        assertTrue(selector.isLocked)
        assertEquals("c2.qti.avc.encoder", locked.codecName)
        assertEquals(ExportEncoderOrigin.HARDWARE, locked.origin)
        assertEquals(1, discoverCalls)
        assertEquals(1, compatCalls)
        assertEquals(1, startByNameCalls)

        val reused = selector.selectAndStart(
            mime = "video/avc",
            config = "1280x720@25",
            discoverCandidates = {
                discoverCalls++
                error("Discovery MUST NOT run after lock")
            },
            isCompatible = { _, _, _ ->
                compatCalls++
                error("Compatibility comparison MUST NOT run after lock")
            },
            startByName = { _, _, _ ->
                startByNameCalls++
                error("Candidate probing MUST NOT run after lock")
            },
            startSystemFallback = { _, _, _ ->
                fallbackCalls++
                error("Fallback MUST NOT run after lock")
            },
            startLocked = { selection, _ ->
                lockedReuseCalls++
                EncoderStartAttempt(handle = "reused:${selection.codecName}", codecName = selection.codecName)
            }
        )

        assertEquals(1, discoverCalls)
        assertEquals(1, compatCalls)
        assertEquals(1, startByNameCalls)
        assertEquals(0, fallbackCalls)
        assertEquals(1, lockedReuseCalls)
        assertEquals("c2.qti.avc.encoder", reused.codecName)
        assertEquals(ExportEncoderOrigin.HARDWARE, reused.origin)
        assertEquals(25, reused.fps)
        assertEquals(0x7F000789, reused.colorFormat)
    }

    @Test
    fun videoAndAudioSelectionsFallbackAndLockCompletelyIndependently() {
        val videoSelector = IndependentEncoderSelector<String, String>(ExportEncoderKind.VIDEO)
        val audioSelector = IndependentEncoderSelector<String, String>(ExportEncoderKind.AUDIO)

        // Video: HW succeeds and locks
        val videoStarted = videoSelector.selectAndStart(
            mime = "video/avc",
            config = "1280x720@25",
            discoverCandidates = { listOf(hw("c2.qti.avc.encoder", "video/avc")) },
            isCompatible = { _, _, _ -> true },
            startByName = { name, _, _ -> EncoderStartAttempt("v:$name", name) },
            startSystemFallback = { _, _, _ -> error("Video should not fall back") },
            startLocked = { _, _ -> error("Unused") }
        )
        videoSelector.lockAfterInputStarted(videoStarted)

        // Audio: HW fails even though video HW succeeded -> audio falls back independently
        val audioStarted = audioSelector.selectAndStart(
            mime = "audio/mp4a-latm",
            config = "44100/2/96000",
            discoverCandidates = { listOf(hw("c2.qti.aac.encoder", "audio/mp4a-latm")) },
            isCompatible = { _, _, _ -> true },
            startByName = { _, _, _ -> throw IllegalStateException("DSP busy") },
            startSystemFallback = { _, _, _ ->
                EncoderStartAttempt("a:sys", "c2.android.aac.encoder")
            },
            startLocked = { _, _ -> error("Unused") }
        )

        assertTrue(videoSelector.isLocked)
        assertFalse("Locking video must not lock audio", audioSelector.isLocked)
        assertNotNull(videoSelector.lockedSelection)
        assertNull(audioSelector.lockedSelection)
        assertEquals(ExportEncoderOrigin.HARDWARE, videoStarted.origin)
        assertEquals(ExportEncoderOrigin.SYSTEM_FALLBACK, audioStarted.origin)

        audioSelector.lockAfterInputStarted(audioStarted)
        assertTrue(audioSelector.isLocked)
        assertEquals(ExportEncoderOrigin.HARDWARE, videoSelector.lockedSelection?.origin)
        assertEquals(ExportEncoderOrigin.SYSTEM_FALLBACK, audioSelector.lockedSelection?.origin)
    }

    @Test
    fun hardwarePolicyFiltersSoftwareTokensDecodersAndApi29Flags() {
        assertFalse(ExportEncoderPolicy.isStrictHardwareCandidate(sw("c2.android.avc.encoder", "video/avc")))
        assertFalse(ExportEncoderPolicy.isStrictHardwareCandidate(hw("OMX.google.aac.encoder", "audio/mp4a-latm")))
        assertFalse(ExportEncoderPolicy.isStrictHardwareCandidate(hw("c2.vendor.ffmpeg.encoder", "audio/mp4a-latm")))
        assertFalse(ExportEncoderPolicy.isStrictHardwareCandidate(hw("c2.vendor.avc.sw.encoder", "video/avc")))
        assertFalse(
            ExportEncoderPolicy.isStrictHardwareCandidate(
                EncoderCandidateDescriptor(
                    name = "c2.qti.avc.decoder",
                    isEncoder = false,
                    supportedTypes = listOf("video/avc"),
                    isSoftwareOnlyFlag = false,
                    isHardwareAcceleratedFlag = true
                )
            )
        )
        assertFalse(
            ExportEncoderPolicy.isStrictHardwareCandidate(
                EncoderCandidateDescriptor(
                    name = "c2.custom.avc.encoder",
                    isEncoder = true,
                    supportedTypes = listOf("video/avc"),
                    isSoftwareOnlyFlag = true,
                    isHardwareAcceleratedFlag = true
                )
            )
        )
        assertFalse(
            ExportEncoderPolicy.isStrictHardwareCandidate(
                EncoderCandidateDescriptor(
                    name = "c2.custom.avc.encoder",
                    isEncoder = true,
                    supportedTypes = listOf("video/avc"),
                    isSoftwareOnlyFlag = false,
                    isHardwareAcceleratedFlag = false
                )
            )
        )
        assertTrue(ExportEncoderPolicy.isStrictHardwareCandidate(hw("c2.qti.avc.encoder", "video/avc")))
        assertTrue(ExportEncoderPolicy.isStrictHardwareCandidate(hw("c2.mtk.aac.encoder", "audio/mp4a-latm")))
    }

    @Test
    fun exportEncoderKindContainsExactlyVideoAndAudio() {
        assertEquals(
            listOf(ExportEncoderKind.VIDEO, ExportEncoderKind.AUDIO),
            ExportEncoderKind.entries
        )
    }

    @Test
    fun exportEncoderSessionExposesOnlyVideoAndAudioSelectorsIndependently() {
        val session = ExportEncoderSession()
        assertEquals(ExportEncoderKind.VIDEO, session.video.kind)
        assertEquals(ExportEncoderKind.AUDIO, session.audio.kind)
        assertFalse(session.video.isLocked)
        assertFalse(session.audio.isLocked)
    }
}
