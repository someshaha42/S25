package com.example.core.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Surface

/**
 * The two—and only two—independent export encoder selections maintained per export session.
 */
enum class ExportEncoderKind {
    VIDEO,
    AUDIO
}

/**
 * Tracks whether the selected encoder came from hardware-first discovery or Android system fallback.
 */
enum class ExportEncoderOrigin {
    HARDWARE,
    SYSTEM_FALLBACK
}

/**
 * Immutable snapshot of an encoder selection locked after it successfully begins processing media input.
 */
data class LockedEncoderSelection(
    val kind: ExportEncoderKind,
    val mime: String,
    val codecName: String,
    val origin: ExportEncoderOrigin,
    val colorFormat: Int? = null,
    val fps: Int? = null
)

/**
 * A started encoder instance paired with its selection metadata and optional Surface input.
 */
data class StartedEncoder<Handle>(
    val handle: Handle,
    val kind: ExportEncoderKind,
    val mime: String,
    val codecName: String,
    val origin: ExportEncoderOrigin,
    val surface: Surface? = null,
    val colorFormat: Int? = null,
    val fps: Int? = null
) {
    fun toLockedSelection(): LockedEncoderSelection = LockedEncoderSelection(
        kind = kind,
        mime = mime,
        codecName = codecName,
        origin = origin,
        colorFormat = colorFormat,
        fps = fps
    )
}

/**
 * Pure descriptor for an encoder candidate used for deterministic sorting, hardware filtering,
 * compatibility checks, and JVM unit testing.
 */
data class EncoderCandidateDescriptor(
    val name: String,
    val isEncoder: Boolean,
    val supportedTypes: List<String>,
    val isSoftwareOnlyFlag: Boolean? = null,
    val isHardwareAcceleratedFlag: Boolean? = null
)

/**
 * Result of attempting to start a candidate or system-selected encoder.
 */
data class EncoderStartAttempt<Handle>(
    val handle: Handle,
    val codecName: String,
    val surface: Surface? = null,
    val colorFormat: Int? = null,
    val fps: Int? = null
)

/**
 * Codec classification and vendor priority rules shared by hardware-first discovery.
 * Never assumes hardware support for one [ExportEncoderKind] implies support for the other.
 */
internal object ExportEncoderPolicy {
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

    fun isStrictHardwareCandidate(candidate: EncoderCandidateDescriptor): Boolean {
        if (!candidate.isEncoder) return false
        val nameLower = candidate.name.lowercase()
        if (softwareTokens.any { nameLower.contains(it) }) return false
        if (candidate.isSoftwareOnlyFlag == true) return false
        if (candidate.isHardwareAcceleratedFlag == false) return false
        return true
    }

    fun supportsMime(candidate: EncoderCandidateDescriptor, mime: String): Boolean {
        return candidate.supportedTypes.any { it.equals(mime, ignoreCase = true) }
    }

    fun vendorPriority(codecName: String): Int {
        val lower = codecName.lowercase()
        val idx = preferredVendorTokens.indexOfFirst { lower.contains(it) }
        return if (idx >= 0) idx else preferredVendorTokens.size
    }

    fun isStrictHardwareCodec(info: MediaCodecInfo): Boolean {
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
        return isStrictHardwareCandidate(
            EncoderCandidateDescriptor(
                name = info.name,
                isEncoder = info.isEncoder,
                supportedTypes = info.supportedTypes.toList(),
                isSoftwareOnlyFlag = softwareFlag,
                isHardwareAcceleratedFlag = hardwareFlag
            )
        )
    }

    fun toDescriptor(info: MediaCodecInfo): EncoderCandidateDescriptor {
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

/**
 * Pure, thread-safe, single-kind encoder selection state machine.
 *
 * Guarantees:
 * 1. Hardware-first selection: compatible hardware encoders are discovered, verified, initialized,
 *    configured, and started first.
 * 2. Android system fallback: if hardware discovery, compatibility verification, initialization,
 *    configuration, or startup fails, the failed encoder is released and selection is handed over
 *    to the Android system ([startSystemFallback]), continuing across available alternatives if needed.
 * 3. Lock after successful startup: once [lockAfterInputStarted] is called after the encoder begins
 *    processing media input, all further codec discovery, comparison, testing, and switching stop
 *    for the remainder of the export session.
 * 4. Complete independence: separate instances exist for [ExportEncoderKind.VIDEO] and
 *    [ExportEncoderKind.AUDIO] with zero shared mutable state.
 */
internal class IndependentEncoderSelector<Handle, Config>(
    val kind: ExportEncoderKind
) {
    private val stateLock = Any()
    private var locked: LockedEncoderSelection? = null

    val isLocked: Boolean
        get() = synchronized(stateLock) { locked != null }

    val lockedSelection: LockedEncoderSelection?
        get() = synchronized(stateLock) { locked }

    /**
     * Marks [started] as locked for the remainder of the export session once it has started
     * processing media input. Repeated calls after locking are no-ops.
     */
    fun lockAfterInputStarted(started: StartedEncoder<Handle>): LockedEncoderSelection {
        synchronized(stateLock) {
            val existing = locked
            if (existing != null) return existing
            val next = started.toLockedSelection()
            locked = next
            return next
        }
    }

    /**
     * Selects, initializes, configures, and starts an encoder for [mime] and [config].
     *
     * When already locked, this method performs zero discovery, zero candidate comparison, and
     * zero fallback—it strictly reuses [onStartLocked].
     */
    fun selectAndStart(
        mime: String,
        config: Config,
        discoverCandidates: () -> List<EncoderCandidateDescriptor>,
        isCompatible: (EncoderCandidateDescriptor, String, Config) -> Boolean,
        startByName: (String, String, Config) -> EncoderStartAttempt<Handle>,
        startSystemFallback: (String, Config, Set<String>) -> EncoderStartAttempt<Handle>,
        startLocked: (LockedEncoderSelection, Config) -> EncoderStartAttempt<Handle>
    ): StartedEncoder<Handle> {
        val currentLock = synchronized(stateLock) { locked }
        if (currentLock != null) {
            val attempt = startLocked(currentLock, config)
            return StartedEncoder(
                handle = attempt.handle,
                kind = kind,
                mime = currentLock.mime,
                codecName = currentLock.codecName,
                origin = currentLock.origin,
                surface = attempt.surface,
                colorFormat = attempt.colorFormat ?: currentLock.colorFormat,
                fps = attempt.fps ?: currentLock.fps
            )
        }

        val failedNames = linkedSetOf<String>()
        var lastError: Exception? = null

        // Phase 1: Hardware-first discovery, compatibility verification, initialization, and startup.
        val hardwareCandidates = try {
            discoverCandidates()
                .filter { candidate ->
                    ExportEncoderPolicy.supportsMime(candidate, mime) &&
                        ExportEncoderPolicy.isStrictHardwareCandidate(candidate)
                }
                .sortedBy { ExportEncoderPolicy.vendorPriority(it.name) }
        } catch (e: Exception) {
            lastError = e
            emptyList()
        }

        for (candidate in hardwareCandidates) {
            val compatible = try {
                isCompatible(candidate, mime, config)
            } catch (e: Exception) {
                lastError = e
                false
            }
            if (!compatible) {
                continue
            }

            try {
                val attempt = startByName(candidate.name, mime, config)
                return StartedEncoder(
                    handle = attempt.handle,
                    kind = kind,
                    mime = mime,
                    codecName = attempt.codecName,
                    origin = ExportEncoderOrigin.HARDWARE,
                    surface = attempt.surface,
                    colorFormat = attempt.colorFormat,
                    fps = attempt.fps
                )
            } catch (e: Exception) {
                failedNames.add(candidate.name)
                lastError = e
            }
        }

        // Phase 2: Android system fallback (independent of the other encoder's state).
        return try {
            val fallback = startSystemFallback(mime, config, failedNames)
            StartedEncoder(
                handle = fallback.handle,
                kind = kind,
                mime = mime,
                codecName = fallback.codecName,
                origin = ExportEncoderOrigin.SYSTEM_FALLBACK,
                surface = fallback.surface,
                colorFormat = fallback.colorFormat,
                fps = fallback.fps
            )
        } catch (fallbackErr: Exception) {
            if (lastError != null && fallbackErr !== lastError) {
                fallbackErr.addSuppressed(lastError)
            }
            throw fallbackErr
        }
    }
}

/**
 * Configuration parameters used to verify compatibility and start a video encoder.
 */
internal data class VideoEncoderConfig(
    val width: Int,
    val height: Int,
    val requestedFps: Int,
    val bitrateBps: Int,
    val useSurface: Boolean,
    val mime: String = LockedVideoFormatConfig.VIDEO_MIME
)

/**
 * Configuration parameters used to verify compatibility and start an audio encoder.
 */
internal data class AudioEncoderConfig(
    val format: MediaFormat,
    val sampleRateHz: Int,
    val channelCount: Int,
    val bitrateBps: Int,
    val aacProfile: Int? = null,
    val mime: String = "audio/mp4a-latm"
)

/**
 * Per-export-session coordinator holding exactly TWO independent encoder selections:
 * 1. [video] ([ExportEncoderKind.VIDEO])
 * 2. [audio] ([ExportEncoderKind.AUDIO])
 *
 * Neither selector reads, mutates, or depends on the state of the other.
 */
internal class ExportEncoderSession {
    val video = IndependentEncoderSelector<MediaCodec, VideoEncoderConfig>(ExportEncoderKind.VIDEO)
    val audio = IndependentEncoderSelector<MediaCodec, AudioEncoderConfig>(ExportEncoderKind.AUDIO)

    fun acquireAndStartVideoEncoder(config: VideoEncoderConfig): StartedEncoder<MediaCodec> {
        return video.selectAndStart(
            mime = config.mime,
            config = config,
            discoverCandidates = { AndroidEncoderBackend.listRegularEncoders() },
            isCompatible = { candidate, mime, cfg ->
                AndroidEncoderBackend.isVideoCodecCompatible(candidate.name, mime, cfg)
            },
            startByName = { codecName, mime, cfg ->
                AndroidEncoderBackend.startVideoEncoderByName(codecName, mime, cfg)
            },
            startSystemFallback = { mime, cfg, failedNames ->
                AndroidEncoderBackend.startVideoSystemFallback(mime, cfg, failedNames)
            },
            startLocked = { locked, cfg ->
                AndroidEncoderBackend.startLockedVideoEncoder(locked, cfg)
            }
        )
    }

    fun lockVideoEncoder(started: StartedEncoder<MediaCodec>): LockedEncoderSelection {
        return video.lockAfterInputStarted(started)
    }

    fun acquireAndStartAudioEncoder(config: AudioEncoderConfig): StartedEncoder<MediaCodec> {
        return audio.selectAndStart(
            mime = config.mime,
            config = config,
            discoverCandidates = { AndroidEncoderBackend.listRegularEncoders() },
            isCompatible = { candidate, mime, cfg ->
                AndroidEncoderBackend.isAudioCodecCompatible(candidate.name, mime, cfg)
            },
            startByName = { codecName, mime, cfg ->
                AndroidEncoderBackend.startAudioEncoderByName(codecName, mime, cfg)
            },
            startSystemFallback = { mime, cfg, failedNames ->
                AndroidEncoderBackend.startAudioSystemFallback(mime, cfg, failedNames)
            },
            startLocked = { locked, cfg ->
                AndroidEncoderBackend.startLockedAudioEncoder(locked, cfg)
            }
        )
    }

    fun lockAudioEncoder(started: StartedEncoder<MediaCodec>): LockedEncoderSelection {
        return audio.lockAfterInputStarted(started)
    }
}

/**
 * Android [MediaCodec] and [MediaCodecList] operations for hardware-first encoder selection
 * and Android system fallback. Releases any failed encoder (and input [Surface]) immediately.
 */
internal object AndroidEncoderBackend {

    fun listRegularEncoders(): List<EncoderCandidateDescriptor> {
        return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder }
            .map { ExportEncoderPolicy.toDescriptor(it) }
    }

    private fun findCodecInfo(codecName: String): MediaCodecInfo? {
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull {
                it.isEncoder && it.name == codecName
            }
        }.getOrNull()
    }

    // ---- Video ----

    fun isVideoCodecCompatible(
        codecName: String,
        mime: String,
        config: VideoEncoderConfig
    ): Boolean {
        val info = findCodecInfo(codecName) ?: return false
        val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: return false
        if (resolveVideoColorFormats(caps, config.useSurface).isEmpty()) return false
        val videoCaps = caps.videoCapabilities ?: return true
        val fpsCandidates = videoFpsCandidates(config.requestedFps)
        val sizeSupported = runCatching {
            videoCaps.isSizeSupported(config.width, config.height)
        }.getOrDefault(false)
        if (!sizeSupported) return false
        val rateSupported = fpsCandidates.any { fps ->
            runCatching {
                videoCaps.areSizeAndRateSupported(config.width, config.height, fps.toDouble())
            }.getOrDefault(false)
        }
        return rateSupported
    }

    fun startVideoEncoderByName(
        codecName: String,
        mime: String,
        config: VideoEncoderConfig,
        preferredColorFormat: Int? = null,
        preferredFps: Int? = null
    ): EncoderStartAttempt<MediaCodec> {
        val info = findCodecInfo(codecName)
        val caps = info?.let { runCatching { it.getCapabilitiesForType(mime) }.getOrNull() }
        val colorFormats = if (preferredColorFormat != null) {
            listOf(preferredColorFormat)
        } else if (caps != null) {
            resolveVideoColorFormats(caps, config.useSurface)
        } else {
            defaultVideoColorFormats(config.useSurface)
        }
        if (colorFormats.isEmpty()) {
            throw IllegalStateException("No compatible color format for $codecName ($mime).")
        }
        val fpsCandidates = if (preferredFps != null) {
            listOf(preferredFps)
        } else {
            videoFpsCandidates(config.requestedFps)
        }
        return configureAndStartVideoWithFactory(
            createCodec = { MediaCodec.createByCodecName(codecName) },
            fallbackName = codecName,
            mime = mime,
            config = config,
            colorFormats = colorFormats,
            fpsCandidates = fpsCandidates
        )
    }

    fun startVideoSystemFallback(
        mime: String,
        config: VideoEncoderConfig,
        failedNames: Set<String>
    ): EncoderStartAttempt<MediaCodec> {
        val tried = failedNames.toMutableSet()
        var lastError: Exception? = null

        // Step 1: Hand over selection to Android system via createEncoderByType.
        try {
            val systemCodec = MediaCodec.createEncoderByType(mime)
            val systemName = runCatching { systemCodec.name }.getOrDefault(mime)
            if (systemName in tried) {
                runCatching { systemCodec.release() }
            } else {
                tried.add(systemName)
                val caps = runCatching { systemCodec.codecInfo.getCapabilitiesForType(mime) }.getOrNull()
                val colorFormats = caps?.let { resolveVideoColorFormats(it, config.useSurface) }
                    ?.ifEmpty { defaultVideoColorFormats(config.useSurface) }
                    ?: defaultVideoColorFormats(config.useSurface)
                try {
                    return configureAndStartVideoOnInstance(
                        initialCodec = systemCodec,
                        resolvedName = systemName,
                        mime = mime,
                        config = config,
                        colorFormats = colorFormats,
                        fpsCandidates = videoFpsCandidates(config.requestedFps)
                    )
                } catch (e: Exception) {
                    lastError = e
                }
            }
        } catch (e: Exception) {
            lastError = e
        }

        // Step 2: If Android's default encoder failed or matched an already-failed hardware codec,
        // allow selection to continue across any remaining compatible alternative encoders.
        val alternatives = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                info.isEncoder &&
                    info.name !in tried &&
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
        }.getOrDefault(emptyList())

        for (info in alternatives) {
            val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
            val colorFormats = resolveVideoColorFormats(caps, config.useSurface)
            if (colorFormats.isEmpty()) continue
            tried.add(info.name)
            try {
                return configureAndStartVideoWithFactory(
                    createCodec = { MediaCodec.createByCodecName(info.name) },
                    fallbackName = info.name,
                    mime = mime,
                    config = config,
                    colorFormats = colorFormats,
                    fpsCandidates = videoFpsCandidates(config.requestedFps)
                )
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw lastError
            ?: IllegalStateException("No compatible video encoder available for $mime (${config.width}×${config.height}).")
    }

    fun startLockedVideoEncoder(
        locked: LockedEncoderSelection,
        config: VideoEncoderConfig
    ): EncoderStartAttempt<MediaCodec> {
        if (locked.origin == ExportEncoderOrigin.SYSTEM_FALLBACK && locked.codecName == locked.mime) {
            val colorFormats = listOfNotNull(locked.colorFormat).ifEmpty {
                defaultVideoColorFormats(config.useSurface)
            }
            val fpsCandidates = listOfNotNull(locked.fps).ifEmpty {
                videoFpsCandidates(config.requestedFps)
            }
            return configureAndStartVideoWithFactory(
                createCodec = { MediaCodec.createEncoderByType(locked.mime) },
                fallbackName = locked.mime,
                mime = locked.mime,
                config = config,
                colorFormats = colorFormats,
                fpsCandidates = fpsCandidates
            )
        }
        return startVideoEncoderByName(
            codecName = locked.codecName,
            mime = locked.mime,
            config = config,
            preferredColorFormat = locked.colorFormat,
            preferredFps = locked.fps
        )
    }

    private fun configureAndStartVideoWithFactory(
        createCodec: () -> MediaCodec,
        fallbackName: String,
        mime: String,
        config: VideoEncoderConfig,
        colorFormats: List<Int>,
        fpsCandidates: List<Int>
    ): EncoderStartAttempt<MediaCodec> {
        var lastError: Exception? = null
        for (colorFmt in colorFormats) {
            for (fps in fpsCandidates) {
                var codec: MediaCodec? = null
                var inputSurface: Surface? = null
                try {
                    codec = createCodec()
                    val caps = runCatching { codec.codecInfo.getCapabilitiesForType(mime) }.getOrNull()
                    LockedVideoFormatConfig.configureEncoder(
                        encoder = codec,
                        width = config.width,
                        height = config.height,
                        colorFormat = colorFmt,
                        bitrateBps = config.bitrateBps,
                        fps = fps,
                        encoderCaps = caps?.encoderCapabilities
                    )
                    if (config.useSurface) {
                        inputSurface = codec.createInputSurface()
                    }
                    codec.start()
                    val actualName = runCatching { codec.name }.getOrDefault(fallbackName)
                    return EncoderStartAttempt(
                        handle = codec,
                        codecName = actualName,
                        surface = inputSurface,
                        colorFormat = colorFmt,
                        fps = fps
                    )
                } catch (e: Exception) {
                    lastError = e
                    runCatching { inputSurface?.release() }
                    runCatching { codec?.release() }
                }
            }
        }
        throw lastError ?: IllegalStateException("Failed to initialize video encoder $fallbackName ($mime).")
    }

    private fun configureAndStartVideoOnInstance(
        initialCodec: MediaCodec,
        resolvedName: String,
        mime: String,
        config: VideoEncoderConfig,
        colorFormats: List<Int>,
        fpsCandidates: List<Int>
    ): EncoderStartAttempt<MediaCodec> {
        var lastError: Exception? = null
        var firstAttempt = true
        for (colorFmt in colorFormats) {
            for (fps in fpsCandidates) {
                var codec: MediaCodec? = null
                var inputSurface: Surface? = null
                try {
                    codec = if (firstAttempt) {
                        firstAttempt = false
                        initialCodec
                    } else {
                        MediaCodec.createByCodecName(resolvedName)
                    }
                    val caps = runCatching { codec.codecInfo.getCapabilitiesForType(mime) }.getOrNull()
                    LockedVideoFormatConfig.configureEncoder(
                        encoder = codec,
                        width = config.width,
                        height = config.height,
                        colorFormat = colorFmt,
                        bitrateBps = config.bitrateBps,
                        fps = fps,
                        encoderCaps = caps?.encoderCapabilities
                    )
                    if (config.useSurface) {
                        inputSurface = codec.createInputSurface()
                    }
                    codec.start()
                    return EncoderStartAttempt(
                        handle = codec,
                        codecName = resolvedName,
                        surface = inputSurface,
                        colorFormat = colorFmt,
                        fps = fps
                    )
                } catch (e: Exception) {
                    lastError = e
                    runCatching { inputSurface?.release() }
                    runCatching { codec?.release() }
                }
            }
        }
        throw lastError ?: IllegalStateException("Failed to start system video encoder $resolvedName ($mime).")
    }

    private fun resolveVideoColorFormats(
        caps: MediaCodecInfo.CodecCapabilities,
        useSurface: Boolean
    ): List<Int> {
        return if (useSurface) {
            if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) {
                listOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            } else {
                emptyList()
            }
        } else {
            buildList {
                if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
                    add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                }
                if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)) {
                    add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)
                }
                if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)) {
                    add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)
                }
            }
        }
    }

    private fun defaultVideoColorFormats(useSurface: Boolean): List<Int> {
        return if (useSurface) {
            listOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        } else {
            listOf(
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            )
        }
    }

    private fun videoFpsCandidates(requestedFps: Int): List<Int> {
        return if (requestedFps > 30) listOf(requestedFps, 30) else listOf(requestedFps)
    }

    // ---- Audio ----

    fun isAudioCodecCompatible(
        codecName: String,
        mime: String,
        config: AudioEncoderConfig
    ): Boolean {
        val info = findCodecInfo(codecName) ?: return false
        val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: return false
        val audioCaps = caps.audioCapabilities
        if (audioCaps != null) {
            if (audioCaps.maxInputChannelCount < config.channelCount) return false
            val rateOk = runCatching { audioCaps.isSampleRateSupported(config.sampleRateHz) }
                .getOrDefault(true)
            if (!rateOk) return false
            val bitrateOk = runCatching { audioCaps.bitrateRange.contains(config.bitrateBps) }
                .getOrDefault(true)
            if (!bitrateOk) return false
        }
        val reqProfile = config.aacProfile
        if (reqProfile != null && caps.profileLevels.isNotEmpty()) {
            val profileSupported = caps.profileLevels.any { it.profile == reqProfile }
            if (!profileSupported) return false
        }
        return true
    }

    fun startAudioEncoderByName(
        codecName: String,
        mime: String,
        config: AudioEncoderConfig
    ): EncoderStartAttempt<MediaCodec> {
        var codec: MediaCodec? = null
        return try {
            codec = MediaCodec.createByCodecName(codecName)
            codec.configure(config.format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val actualName = runCatching { codec.name }.getOrDefault(codecName)
            EncoderStartAttempt(
                handle = codec,
                codecName = actualName
            )
        } catch (e: Exception) {
            runCatching { codec?.release() }
            throw e
        }
    }

    fun startAudioSystemFallback(
        mime: String,
        config: AudioEncoderConfig,
        failedNames: Set<String>
    ): EncoderStartAttempt<MediaCodec> {
        val tried = failedNames.toMutableSet()
        var lastError: Exception? = null

        // Step 1: Hand over selection to Android system via createEncoderByType.
        var systemCodec: MediaCodec? = null
        try {
            systemCodec = MediaCodec.createEncoderByType(mime)
            val systemName = runCatching { systemCodec.name }.getOrDefault(mime)
            if (systemName in tried) {
                runCatching { systemCodec.release() }
                systemCodec = null
            } else {
                tried.add(systemName)
                systemCodec.configure(config.format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                systemCodec.start()
                return EncoderStartAttempt(
                    handle = systemCodec,
                    codecName = systemName
                )
            }
        } catch (e: Exception) {
            lastError = e
            runCatching { systemCodec?.release() }
        }

        // Step 2: If Android's default encoder failed or matched an already-failed hardware codec,
        // continue trying remaining compatible alternative encoders reported by the system.
        val alternatives = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                info.isEncoder &&
                    info.name !in tried &&
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
        }.getOrDefault(emptyList())

        for (info in alternatives) {
            tried.add(info.name)
            try {
                return startAudioEncoderByName(info.name, mime, config)
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("No compatible audio encoder available for $mime.")
    }

    fun startLockedAudioEncoder(
        locked: LockedEncoderSelection,
        config: AudioEncoderConfig
    ): EncoderStartAttempt<MediaCodec> {
        if (locked.origin == ExportEncoderOrigin.SYSTEM_FALLBACK && locked.codecName == locked.mime) {
            var codec: MediaCodec? = null
            return try {
                codec = MediaCodec.createEncoderByType(locked.mime)
                codec.configure(config.format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                val actualName = runCatching { codec.name }.getOrDefault(locked.mime)
                EncoderStartAttempt(
                    handle = codec,
                    codecName = actualName
                )
            } catch (e: Exception) {
                runCatching { codec?.release() }
                throw e
            }
        }
        return startAudioEncoderByName(locked.codecName, locked.mime, config)
    }
}
