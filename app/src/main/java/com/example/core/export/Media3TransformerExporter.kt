package com.example.core.export

import android.content.Context
import android.media.MediaCodecInfo
import android.media.metrics.LogSessionId
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.core.model.CanvasExportBackground
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Outcome returned by [Media3TransformerExporter].
 */
internal sealed interface Media3ExportOutcome {
    data class Success(val usedAudioTrack: Boolean) : Media3ExportOutcome
    data class Fallback(val reason: String) : Media3ExportOutcome
}

/**
 * Primary native hardware-accelerated video export engine powered by **Android Jetpack Media3 Transformer**.
 *
 * - Routes video frames directly from `MediaCodec` Decoder -> OpenGL ES Surface -> Hardware `MediaCodec`
 *   H.264 encoder without copying frames through CPU memory.
 * - Uses [DefaultDecoderFactory.Builder.setEnableDecoderFallback] so unsupported or unusual input
 *   video/audio codecs (e.g., FLAC audio or legacy video streams) automatically decode in software
 *   and bridge directly into the hardware H.264/AAC encoder.
 * - Preserves independent Hardware-First encoder selection for video and audio with Android system
 *   fallback and post-start selection locking.
 */
internal object Media3TransformerExporter {

    private const val PROGRESS_POLL_INTERVAL_MS = 120L

    /**
     * Checks whether [project] can be exported directly through the native Media3 Transformer
     * OpenGL ES pipeline without losing any custom overlays, masks, keyframes, or speed curves.
     */
    fun findEligibleVideoLayer(project: EditorProject): EditorLayer? {
        val visibleVisuals = project.layers.filter { !it.isHidden && it.type != LayerType.AUDIO }
        if (visibleVisuals.size != 1) return null
        val videoLayer = visibleVisuals.first()
        if (videoLayer.type != LayerType.VIDEO || videoLayer.mediaUri.isNullOrBlank()) return null

        // Preserve exact timeline bounds for zero-shift output
        if (videoLayer.startTimeUs > 60_000L) return null
        if (abs(videoLayer.endTimeUs - project.endingPointUs) > 200_000L) return null

        // Defer custom compositing features to FastGlVideoExporter / ProjectFrameRenderer
        if (videoLayer.mask.hasActiveMasks()) return null
        if (videoLayer.eraserMask.strokes.isNotEmpty()) return null
        if (videoLayer.shadowEffects.shadow.enabled) return null
        if (videoLayer.unifiedEffect?.isActive == true) return null
        if (videoLayer.depthEffect?.isActive == true) return null
        if (videoLayer.embossEffect?.isActive == true) return null

        // Defer animated keyframes & speed ramps to preserve exact curve interpolation
        val track = project.keyframeTracks[videoLayer.id]
        if (track != null && track.keyframes.isNotEmpty()) return null
        val hasSpeedEdit = videoLayer.speedCurve.isTimeRemap ||
            abs(videoLayer.speedCurve.durationFactor - 1f) > 0.01f ||
            videoLayer.speedCurve.points.any { abs(it.speed - 1f) > 0.01f }
        if (hasSpeedEdit) return null

        // Media3 Presentation uses solid black letterboxing/fitting; custom image/blur/color backgrounds
        // stay on FastGlVideoExporter so they match the preview exactly.
        val resolvedBg = project.canvasBackground.resolveForExport("MP4")
        if (resolvedBg != CanvasExportBackground.SOLID_BLACK &&
            resolvedBg != CanvasExportBackground.TRANSPARENT &&
            !(resolvedBg == CanvasExportBackground.SOLID_COLOR && (project.canvasBackground.colorArgb.toInt() and 0x00FFFFFF) == 0)
        ) {
            return null
        }

        // Preserve exact visual parity for layer opacity / Z-depth translation offsets
        val t = videoLayer.baseTransform
        if (abs(t.positionX) > 1f || abs(t.positionY) > 1f || abs(t.positionZ) > 1f || t.opacity < 0.995f) {
            return null
        }

        // Spatial blur/sharpen kernels remain on the legacy shader/canvas path
        if (abs(videoLayer.filter.blur) > 0.01f || abs(videoLayer.filter.sharpen) > 0.01f) {
            return null
        }

        return videoLayer
    }

    /**
     * Checks whether audio can be encoded directly inside the same single-pass Media3 Transformer
     * job (zero extra muxing/audio pass) or should be mixed separately by [StreamingStereoAudioMixer].
     */
    fun canHandleAudioInline(
        videoLayer: EditorLayer,
        hasExternalAudioLayers: Boolean,
        videoLayerHasAudioTrack: Boolean
    ): Boolean {
        if (!videoLayerHasAudioTrack) return false
        if (hasExternalAudioLayers) return false
        if (videoLayer.audio.isMuted || videoLayer.audio.volume <= 0.001f) return false
        if (abs(videoLayer.audio.volume - 1f) > 0.02f) return false
        if (videoLayer.audio.fadeInSec > 0.01f || videoLayer.audio.fadeOutSec > 0.01f) return false
        return true
    }

    @OptIn(UnstableApi::class)
    suspend fun exportVideo(
        context: Context,
        videoLayer: EditorLayer,
        handleAudioInline: Boolean,
        removeAudio: Boolean,
        outputFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        bitrateBps: Int,
        totalFrames: Int,
        progressWeight: Float,
        specSummary: String,
        codecAudit: InputCodecAudit,
        onProgress: (ExportProgressUpdate) -> Unit
    ): Media3ExportOutcome {
        val uriStr = videoLayer.mediaUri ?: return Media3ExportOutcome.Fallback("Missing source URI")
        val uri = Uri.parse(uriStr)

        if (outputFile.exists()) {
            outputFile.delete()
        }

        val bridgeHint = when {
            codecAudit.hasSoftwareDecodeFallback -> "SW->HW Bridge · "
            else -> "Media3 GPU · "
        }

        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var progressRunnable: Runnable? = null
                var finished = false

                fun stopPolling() {
                    progressRunnable?.let { handler.removeCallbacks(it) }
                    progressRunnable = null
                }

                // Independent hardware-first selection tracker for VIDEO and AUDIO inside Media3
                val videoEncoderSelector = HardwareFirstMedia3EncoderSelector()

                val videoEncoderSettings = VideoEncoderSettings.Builder()
                    .setBitrate(bitrateBps)
                    .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                    .setiFrameIntervalSeconds(LockedVideoFormatConfig.KEYFRAME_INTERVAL_SEC.toFloat())
                    .build()

                val baseEncoderFactory = DefaultEncoderFactory.Builder(context)
                    .setVideoEncoderSelector(videoEncoderSelector)
                    .setRequestedVideoEncoderSettings(videoEncoderSettings)
                    .setEnableFallback(true)
                    .build()

                val lockingEncoderFactory = IndependentLockingMedia3EncoderFactory(
                    delegate = baseEncoderFactory,
                    videoSelector = videoEncoderSelector
                )

                // Smart decoder fallback: automatically falls back to software decoder
                // if hardware decoder fails or does not exist (e.g., FLAC / uncommon codecs).
                val decoderFactory = DefaultDecoderFactory.Builder(context)
                    .setEnableDecoderFallback(true)
                    .build()

                val assetLoaderFactory = DefaultAssetLoaderFactory(
                    context,
                    decoderFactory,
                    Clock.DEFAULT,
                    /* logSessionId= */ null
                )

                val videoEffects = buildVideoEffects(
                    videoLayer = videoLayer,
                    outW = outW,
                    outH = outH,
                    fps = fps
                )

                val mediaItem = MediaItem.fromUri(uri)
                val editedItem = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(emptyList<AudioProcessor>(), videoEffects))
                    .setRemoveAudio(removeAudio || !handleAudioInline)
                    .build()

                val composition = Composition.Builder(EditedMediaItemSequence(editedItem))
                    .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                    .build()

                val transformer = Transformer.Builder(context)
                    .setAssetLoaderFactory(assetLoaderFactory)
                    .setEncoderFactory(lockingEncoderFactory)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (finished) return
                            finished = true
                            stopPolling()
                            if (outputFile.exists() && outputFile.length() > 0L) {
                                if (continuation.isActive) {
                                    continuation.resume(
                                        Media3ExportOutcome.Success(usedAudioTrack = handleAudioInline && !removeAudio)
                                    )
                                }
                            } else {
                                outputFile.delete()
                                if (continuation.isActive) {
                                    continuation.resume(
                                        Media3ExportOutcome.Fallback("Media3 produced empty output file.")
                                    )
                                }
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (finished) return
                            finished = true
                            stopPolling()
                            outputFile.delete()
                            if (continuation.isActive) {
                                continuation.resume(
                                    Media3ExportOutcome.Fallback(
                                        exportException.message ?: "Media3 error ${exportException.errorCode}"
                                    )
                                )
                            }
                        }
                    })
                    .build()

                continuation.invokeOnCancellation {
                    finished = true
                    stopPolling()
                    handler.post {
                        runCatching { transformer.cancel() }
                        outputFile.delete()
                    }
                }

                try {
                    onProgress(
                        ExportProgressUpdate(
                            progress = 0.04f,
                            stageLabel = if (codecAudit.hasSoftwareDecodeFallback) {
                                "Bridging codec to hardware encoder..."
                            } else {
                                "Exporting with GPU engine..."
                            },
                            detailLabel = "$bridgeHint$specSummary",
                            currentFrame = 0,
                            totalFrames = totalFrames
                        )
                    )

                    transformer.start(composition, outputFile.absolutePath)

                    val progressHolder = ProgressHolder()
                    progressRunnable = object : Runnable {
                        override fun run() {
                            if (finished || !continuation.isActive) return
                            val state = transformer.getProgress(progressHolder)
                            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                                val raw = (progressHolder.progress / 100f).coerceIn(0f, 1f)
                                val mapped = (0.04f + raw * (progressWeight - 0.04f)).coerceIn(0.04f, progressWeight)
                                onProgress(
                                    ExportProgressUpdate(
                                        progress = mapped,
                                        stageLabel = if (codecAudit.hasSoftwareDecodeFallback) {
                                            "Bridging codec to hardware encoder..."
                                        } else {
                                            "Exporting with GPU engine..."
                                        },
                                        detailLabel = "${(raw * 100f).roundToInt()}% · $bridgeHint$specSummary",
                                        currentFrame = (raw * totalFrames).roundToInt(),
                                        totalFrames = totalFrames
                                    )
                                )
                            }
                            handler.postDelayed(this, PROGRESS_POLL_INTERVAL_MS)
                        }
                    }
                    handler.postDelayed(progressRunnable!!, PROGRESS_POLL_INTERVAL_MS)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    finished = true
                    stopPolling()
                    outputFile.delete()
                    if (continuation.isActive) {
                        continuation.resume(
                            Media3ExportOutcome.Fallback(e.message ?: "Media3 failed to start.")
                        )
                    }
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildVideoEffects(
        videoLayer: EditorLayer,
        outW: Int,
        outH: Int,
        fps: Int
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        // Frame rate lock (25 FPS) directly inside the GL pipeline
        effects.add(FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat()))

        // Base scale / flip / rotation in OpenGL ES
        val t = videoLayer.baseTransform
        val scaleX = t.scaleX * (if (t.flipX) -1f else 1f)
        val scaleY = t.scaleY * (if (t.flipY) -1f else 1f)
        if (abs(scaleX - 1f) > 0.005f || abs(scaleY - 1f) > 0.005f || abs(t.rotationDeg) > 0.2f) {
            effects.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(scaleX, scaleY)
                    .setRotationDegrees(-t.rotationDeg)
                    .build()
            )
        }

        // Color filter shaders executed directly on GPU (OpenGL ES)
        appendColorFilterEffects(videoLayer.filter, effects)

        // Fit output dimensions cleanly to locked canvas resolution
        effects.add(
            Presentation.createForWidthAndHeight(
                outW,
                outH,
                Presentation.LAYOUT_SCALE_TO_FIT
            )
        )

        return effects
    }

    @OptIn(UnstableApi::class)
    private fun appendColorFilterEffects(filter: FilterSettings, out: MutableList<Effect>) {
        if (abs(filter.brightness) >= 0.005f) {
            out.add(Brightness((filter.brightness * 0.47f).coerceIn(-1f, 1f)))
        }
        if (abs(filter.contrast - 1f) >= 0.005f) {
            // Media3 Contrast takes [-1, 1] where 0 is neutral
            out.add(Contrast((filter.contrast - 1f).coerceIn(-1f, 1f)))
        }
        if (abs(filter.warmth) >= 0.005f || abs(filter.coolness) >= 0.005f) {
            val warm = filter.warmth * 0.12f - filter.coolness * 0.10f
            val cool = filter.coolness * 0.12f - filter.warmth * 0.06f
            out.add(
                RgbAdjustment.Builder()
                    .setRedScale((1f + warm).coerceIn(0.2f, 2.0f))
                    .setBlueScale((1f + cool).coerceIn(0.2f, 2.0f))
                    .build()
            )
        }
        if (filter.blackAndWhite) {
            out.add(HslAdjustment.Builder().adjustSaturation(-100f).build())
        } else if (abs(filter.saturation - 1f) >= 0.005f) {
            val satDelta = ((filter.saturation - 1f) * 100f).coerceIn(-100f, 100f)
            out.add(HslAdjustment.Builder().adjustSaturation(satDelta).build())
        }
    }

    /**
     * Hardware-first Media3 [EncoderSelector] that prioritizes vendor hardware encoders using
     * [ExportEncoderPolicy], keeps Android system fallback encoders available if hardware fails,
     * and locks to the started encoder once selected so discovery stops.
     */
    @OptIn(UnstableApi::class)
    private class HardwareFirstMedia3EncoderSelector : EncoderSelector {
        @Volatile
        private var lockedCodecName: String? = null

        fun lockTo(codecName: String) {
            if (lockedCodecName == null && codecName.isNotBlank()) {
                lockedCodecName = codecName
            }
        }

        override fun selectEncoderInfos(mimeType: String): ImmutableList<MediaCodecInfo> {
            val all = EncoderUtil.getSupportedEncoders(mimeType)
            val locked = lockedCodecName
            if (locked != null) {
                val exact = all.filter { it.name == locked }
                if (exact.isNotEmpty()) {
                    return ImmutableList.copyOf(exact)
                }
            }
            val hardware = all
                .filter { ExportEncoderPolicy.isStrictHardwareCodec(it) }
                .sortedBy { ExportEncoderPolicy.vendorPriority(it.name) }
            val fallback = all.filter { !ExportEncoderPolicy.isStrictHardwareCodec(it) }
            return ImmutableList.copyOf(hardware + fallback)
        }
    }

    /**
     * Wraps Media3's [DefaultEncoderFactory] to lock the selected VIDEO and AUDIO encoder names
     * independently once each successfully starts.
     */
    @OptIn(UnstableApi::class)
    private class IndependentLockingMedia3EncoderFactory(
        private val delegate: DefaultEncoderFactory,
        private val videoSelector: HardwareFirstMedia3EncoderSelector
    ) : Codec.EncoderFactory {

        @Volatile
        private var lockedAudioCodecName: String? = null

        override fun createForAudioEncoding(
            format: androidx.media3.common.Format,
            logSessionId: LogSessionId?
        ): Codec {
            val codec = delegate.createForAudioEncoding(format, logSessionId)
            if (lockedAudioCodecName == null) {
                lockedAudioCodecName = codec.name
            }
            return codec
        }

        override fun createForVideoEncoding(
            format: androidx.media3.common.Format,
            logSessionId: LogSessionId?
        ): Codec {
            val codec = delegate.createForVideoEncoding(format, logSessionId)
            videoSelector.lockTo(codec.name)
            return codec
        }

        override fun audioNeedsEncoding(): Boolean = delegate.audioNeedsEncoding()

        override fun videoNeedsEncoding(): Boolean = delegate.videoNeedsEncoding()
    }
}
