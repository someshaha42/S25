package com.example.features.editor

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.LayerType
import com.example.core.model.formatShortTimeUs
import com.example.core.service.TimelineTrackingService
import com.example.features.editor.tools.KeyframeDiamondMarker
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5TimelineBg
import com.example.ui.theme.S5TimelineClipBorder
import com.example.ui.theme.S5TimelineHandleNotch
import com.example.ui.theme.S5TimelinePlayhead
import com.example.ui.theme.S5TimelineReorderGold
import com.example.ui.theme.S5TimelineRulerDot
import com.example.ui.theme.S5TimelineRulerText
import com.example.ui.theme.S5TimelineSelection
import com.example.ui.theme.S5TimelineSlot
import com.example.ui.theme.S5TimelineSlotBorder
import com.example.ui.theme.S5TimelineTimerCurrent
import com.example.ui.theme.S5TimelineTimerTotal
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val MIN_LAYER_DURATION_US = 250_000L
private const val LONG_PRESS_GRAB_MS = 220L
private const val KEYFRAME_DRAG_HOLD_MS = 180L
private const val MAX_TIMELINE_ZOOM = 240f

// Measured exact proportions from reference video (44px clip height : 16px gap => 36dp : 12dp)
private val RULER_HEIGHT_DP = 28.dp
private val RULER_TO_TRACKS_GAP_DP = 8.dp
private val TRACK_HEIGHT_DP = 36.dp
private val TRACK_SPACING_DP = 12.dp
private val CLIP_CORNER_RADIUS_DP = 6.dp
private val TRIM_HANDLE_WIDTH_DP = 14.dp
private val PLAYHEAD_LINE_WIDTH_DP = 1.5.dp

/**
 * Multi-Layer Timeline — solid, rigid, zero-wobble physical editing controls:
 * - Zero scaling/ballooning on touch, zero shadow lift, zero elastic wobble, zero blinking guides.
 * - Split halves stay side-by-side on the EXACT same track row (grouped by trackIndex).
 * - Continuous edge auto-scroll when dragging or trimming a clip near left/right viewport edges.
 * - Grounded track-locked vertical drag (28.dp dead-zone; discrete lane snapping, never free-floating).
 * - Crisp hard stops at 00:00 (left) and endingPointUs (right) with steady white boundary line.
 * - Reference video palette (#131313 bg, #262626 slots, #FFFFFF selection/trim/playhead, #E6B83E gap line).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelineBarSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    pxPerSec: Float,
    isPlaying: Boolean,
    onScrubTo: (Long) -> Unit,
    onZoomTimeline: (Float) -> Unit,
    onToggleSelectLayer: (String) -> Unit,
    onSelectLayer: (String) -> Unit,
    onDeselectAll: () -> Unit,
    onBeginLayerDrag: () -> Unit,
    onSetLayerStart: (String, Long) -> Unit,
    onSetLayerRange: (String, Long, Long) -> Unit,
    onDropLayerOnTrackOrGap: (String, Int, Boolean, Long, Long?) -> Unit,
    onEndLayerDrag: () -> Unit,
    onPausePlayback: () -> Unit,
    onThumbnailClick: () -> Unit,
    onToggleRowHidden: (Int) -> Unit = {},
    onToggleRowLocked: (Int) -> Unit = {},
    onToggleRowMuted: (Int) -> Unit = {},
    onBeginKeyframeDrag: () -> Unit = {},
    onMoveKeyframe: (String, String, Long) -> Unit = { _, _, _ -> },
    onEndKeyframeDrag: () -> Unit = {},
    onZoomTimelineBounded: ((Float, Float, Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val textMeasurer = rememberTextMeasurer()

    val endingUs = project.endingPointUs.coerceAtLeast(1_000_000L)
    val durationSec = endingUs / 1_000_000f
    val pxPerSecPx = with(density) { pxPerSec.dp.toPx() }.coerceAtLeast(0.5f)

    val latestEndingUs by rememberUpdatedState(endingUs)
    val latestPxPerSecPx by rememberUpdatedState(pxPerSecPx)
    val latestPxPerSec by rememberUpdatedState(pxPerSec)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnScrubTo by rememberUpdatedState(onScrubTo)
    val latestCurrentTimeUs by rememberUpdatedState(currentTimeUs)
    val latestProject by rememberUpdatedState(project)
    val latestOnToggleSelectLayer by rememberUpdatedState(onToggleSelectLayer)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnBeginLayerDrag by rememberUpdatedState(onBeginLayerDrag)
    val latestOnSetLayerRange by rememberUpdatedState(onSetLayerRange)
    val latestOnDropLayerOnTrackOrGap by rememberUpdatedState(onDropLayerOnTrackOrGap)
    val latestOnEndLayerDrag by rememberUpdatedState(onEndLayerDrag)
    val latestOnPausePlayback by rememberUpdatedState(onPausePlayback)
    val latestOnBeginKeyframeDrag by rememberUpdatedState(onBeginKeyframeDrag)
    val latestOnMoveKeyframe by rememberUpdatedState(onMoveKeyframe)
    val latestOnEndKeyframeDrag by rememberUpdatedState(onEndKeyframeDrag)
    val latestOnZoomBounded by rememberUpdatedState(onZoomTimelineBounded)
    val latestOnZoom by rememberUpdatedState(onZoomTimeline)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    // Container root bounds for edge auto-scroll math
    var rootLeftPx by remember { mutableFloatStateOf(0f) }
    var rootRightPx by remember { mutableFloatStateOf(0f) }

    // Active drag/trim state (strictly deterministic, zero wobble/scaling)
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var dragCurrentStartUs by remember { mutableStateOf<Long?>(null) }
    var dragStartAnchorRootX by remember { mutableFloatStateOf(0f) }
    var dragStartScrollPx by remember { mutableFloatStateOf(0f) }
    var dragInitialStartUs by remember { mutableStateOf(0L) }
    var dragCurrentFingerRootX by remember { mutableFloatStateOf(0f) }
    var dragSnappedOffsetY by remember { mutableFloatStateOf(0f) }
    var dragInsertGapIndex by remember { mutableStateOf<Int?>(null) }

    var activeTrimLayerId by remember { mutableStateOf<String?>(null) }
    var activeTrimIsLeft by remember { mutableStateOf(false) }
    var activeTrimStartUs by remember { mutableStateOf(0L) }
    var activeTrimDurationUs by remember { mutableStateOf(0L) }
    var trimFixedEdgeUs by remember { mutableStateOf(0L) }
    var trimInitialEdgeUs by remember { mutableStateOf(0L) }
    var trimStartAnchorRootX by remember { mutableFloatStateOf(0f) }
    var trimStartScrollPx by remember { mutableFloatStateOf(0f) }
    var trimCurrentFingerRootX by remember { mutableFloatStateOf(0f) }

    var draggingKfLayerId by remember { mutableStateOf<String?>(null) }
    var draggingKfId by remember { mutableStateOf<String?>(null) }
    var draggingKfTimeUs by remember { mutableStateOf<Long?>(null) }
    var snapGuideTimeUs by remember { mutableStateOf<Long?>(null) }
    var isPinchZooming by remember { mutableStateOf(false) }
    var blockScrubUntilRelease by remember { mutableStateOf(false) }

    // Scroll -> Playhead time (only during user scrubbing when not dragging/trimming a clip)
    LaunchedEffect(hScroll) {
        snapshotFlow { hScroll.value }
            .distinctUntilChanged()
            .collect { scrollPx ->
                if (!isProgrammaticScroll &&
                    !latestIsPlaying &&
                    !blockScrubUntilRelease &&
                    !isPinchZooming &&
                    draggingLayerId == null &&
                    activeTrimLayerId == null &&
                    draggingKfId == null &&
                    hScroll.isScrollInProgress
                ) {
                    val timeUs = ((scrollPx / latestPxPerSecPx) * 1_000_000f)
                        .toLong()
                        .coerceIn(0L, latestEndingUs)
                    latestOnScrubTo(timeUs)
                }
            }
    }

    // Playback / Zoom / Project switch / External time jump -> Scroll position
    LaunchedEffect(hScroll, project.id) {
        snapshotFlow {
            Triple(latestCurrentTimeUs, latestPxPerSecPx, hScroll.maxValue)
        }
            .distinctUntilChanged()
            .collect { (timeUs, secPx, maxScroll) ->
                if (!hScroll.isScrollInProgress && draggingLayerId == null && activeTrimLayerId == null) {
                    val targetPx = ((timeUs / 1_000_000f) * secPx)
                        .roundToInt()
                        .coerceIn(0, maxScroll.coerceAtLeast(0))
                    if (abs(hScroll.value - targetPx) > 1) {
                        isProgrammaticScroll = true
                        try {
                            hScroll.scrollTo(targetPx)
                        } finally {
                            isProgrammaticScroll = false
                        }
                    }
                }
            }
    }

    // Continuous edge auto-scroll when dragging or trimming a clip near left or right edge
    val edgeZonePx = with(density) { 46.dp.toPx() }
    val snapThresholdPx = with(density) { 10.dp.toPx() }
    val maxAutoScrollPxPerSec = with(density) { 640.dp.toPx() }
    val minAutoScrollPxPerSec = with(density) { 150.dp.toPx() }

    LaunchedEffect(draggingLayerId, activeTrimLayerId) {
        val activeDragId = draggingLayerId
        val activeTrimId = activeTrimLayerId
        if (activeDragId == null && activeTrimId == null) return@LaunchedEffect

        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                val dtSec = if (lastFrameNanos == 0L) 0f else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNanos = frameNanos
                val widthPx = (rootRightPx - rootLeftPx).coerceAtLeast(1f)
                if (dtSec <= 0f || widthPx <= edgeZonePx * 2f) return@withFrameNanos

                val fingerX = if (activeDragId != null) dragCurrentFingerRootX else trimCurrentFingerRootX
                val localX = fingerX - rootLeftPx
                val scrollSpeedPxPerSec = when {
                    localX < edgeZonePx -> {
                        val t = ((edgeZonePx - localX) / edgeZonePx).coerceIn(0f, 1f)
                        -(minAutoScrollPxPerSec + (maxAutoScrollPxPerSec - minAutoScrollPxPerSec) * t)
                    }
                    localX > widthPx - edgeZonePx -> {
                        val t = ((localX - (widthPx - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                        minAutoScrollPxPerSec + (maxAutoScrollPxPerSec - minAutoScrollPxPerSec) * t
                    }
                    else -> 0f
                }

                if (scrollSpeedPxPerSec != 0f) {
                    val curScroll = hScroll.value
                    val maxScroll = hScroll.maxValue.coerceAtLeast(0)
                    val deltaPx = (scrollSpeedPxPerSec * dtSec).roundToInt()
                    val targetScroll = (curScroll + deltaPx).coerceIn(0, maxScroll)
                    if (targetScroll != curScroll) {
                        isProgrammaticScroll = true
                        try {
                            hScroll.dispatchRawDelta((targetScroll - curScroll).toFloat())
                        } finally {
                            isProgrammaticScroll = false
                        }
                        val secPx = latestPxPerSecPx.coerceAtLeast(0.5f)
                        val syncedTimeUs = ((targetScroll / secPx) * 1_000_000f)
                            .toLong()
                            .coerceIn(0L, latestEndingUs)
                        latestOnScrubTo(syncedTimeUs)

                        // Re-anchor dragged clip or trim edge seamlessly against the scrolled position
                        if (activeDragId != null) {
                            val totalDxPx = (dragCurrentFingerRootX - dragStartAnchorRootX) + (targetScroll - dragStartScrollPx)
                            val dxUs = ((totalDxPx / secPx) * 1_000_000f).toLong()
                            val nextStart = (dragInitialStartUs + dxUs).coerceAtLeast(0L)
                            dragCurrentStartUs = nextStart
                        } else if (activeTrimId != null) {
                            val totalDxPx = (trimCurrentFingerRootX - trimStartAnchorRootX) + (targetScroll - trimStartScrollPx)
                            val dxUs = ((totalDxPx / secPx) * 1_000_000f).toLong()
                            if (activeTrimIsLeft) {
                                val nextStart = (trimInitialEdgeUs + dxUs).coerceIn(0L, trimFixedEdgeUs - MIN_LAYER_DURATION_US)
                                activeTrimStartUs = nextStart
                                activeTrimDurationUs = trimFixedEdgeUs - nextStart
                            } else {
                                val minEnd = trimFixedEdgeUs + MIN_LAYER_DURATION_US
                                val nextEnd = (trimInitialEdgeUs + dxUs).coerceAtLeast(minEnd)
                                activeTrimStartUs = trimFixedEdgeUs
                                activeTrimDurationUs = nextEnd - trimFixedEdgeUs
                            }
                        }
                    }
                }
            }
        }
    }

    // Group non-overlapping clips sharing the same trackIndex onto the SAME visual row
    val trackRows = remember(project.layers) {
        groupLayersIntoRows(project.layers)
    }

    val rulerLabelStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Normal,
            fontSize = 10.sp,
            color = S5TimelineRulerText,
            fontFeatureSettings = "tnum"
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(S5TimelineBg)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                rootLeftPx = bounds.left
                rootRightPx = bounds.right
            }
            // Two-finger horizontal pinch-to-zoom around fixed center playhead
            .pointerInput(durationSec) {
                val minHorizontalSpanPx = with(density) { 18.dp.toPx() }
                awaitEachGesture {
                    var lastSpanX: Float? = null
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (draggingKfId != null || draggingLayerId != null || activeTrimLayerId != null) continue
                            if (pressed.size >= 2) {
                                if (latestIsPlaying) {
                                    latestOnPausePlayback()
                                    blockScrubUntilRelease = true
                                }
                                isPinchZooming = true
                                val dx = abs(pressed[0].position.x - pressed[1].position.x)
                                if (dx >= minHorizontalSpanPx) {
                                    val prev = lastSpanX
                                    if (prev == null) {
                                        lastSpanX = dx
                                    } else {
                                        val factor = (dx / prev).coerceIn(0.70f, 1.38f)
                                        if (abs(factor - 1f) > 0.005f) {
                                            val viewportDp = with(density) { size.width.toDp().value }.coerceAtLeast(180f)
                                            val minFitZoom = (viewportDp / durationSec.coerceAtLeast(1f)).coerceIn(0.05f, 12f)
                                            val bounded = latestOnZoomBounded
                                            if (bounded != null) {
                                                bounded(factor, minFitZoom, MAX_TIMELINE_ZOOM)
                                            } else {
                                                latestOnZoom(factor)
                                            }
                                            lastSpanX = dx
                                        }
                                    }
                                } else {
                                    lastSpanX = null
                                }
                                pressed.forEach { it.consume() }
                            } else {
                                isPinchZooming = false
                                lastSpanX = null
                                if (latestIsPlaying && !pressed.first().isConsumed) {
                                    latestOnPausePlayback()
                                    blockScrubUntilRelease = true
                                }
                            }
                        }
                    } finally {
                        isPinchZooming = false
                        blockScrubUntilRelease = false
                    }
                }
            }
    ) {
        val viewportWidth = maxWidth
        val halfViewport = viewportWidth / 2
        val timelineContentWidth = (durationSec * pxPerSec).dp
        val trackHeight = TRACK_HEIGHT_DP
        val trackSpacing = TRACK_SPACING_DP
        val rowStepDp = trackHeight + trackSpacing
        val rulerHeight = RULER_HEIGHT_DP
        val rulerToTracksGap = RULER_TO_TRACKS_GAP_DP
        val tracksInnerBottomPad = 88.dp

        val rowStepPx = with(density) { rowStepDp.toPx() }
        val trackHeightPx = with(density) { trackHeight.toPx() }
        // Generous 28.dp vertical dead-zone keeps horizontal clip drags 100% locked flat on their row
        val verticalUnlockPx = with(density) { 28.dp.toPx() }

        val totalTracksHeight = if (trackRows.isEmpty()) {
            trackHeight
        } else {
            trackHeight * trackRows.size + trackSpacing * (trackRows.size - 1)
        }

        // Scrollable Timeline Content (strictly clamped at 00:00 and endingPointUs — NO wobble!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDeselectAll() })
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(
                        state = hScroll,
                        enabled = draggingLayerId == null && activeTrimLayerId == null && !isPinchZooming,
                        overscrollEffect = null
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.Top
                ) {
                    // Seamless left spacer so 00:00 sits flush at the center playhead
                    Spacer(
                        modifier = Modifier
                            .width(halfViewport)
                            .fillMaxHeight()
                            .background(S5TimelineBg)
                    )

                    // Main Timeline Region (origin x = 0 is 00:00; right edge stops flush at endingPointUs)
                    Box(
                        modifier = Modifier
                            .width(timelineContentWidth + halfViewport)
                            .fillMaxHeight()
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Virtualized Time Ruler Row (draws ONLY visible ticks & midpoint dots)
                            val scrollPxSnapshot = hScroll.value
                            val viewportWidthPx = with(density) { viewportWidth.toPx() }
                            val rulerHeightPx = with(density) { rulerHeight.toPx() }
                            val stepSec = chooseRulerStepSeconds(pxPerSec)
                            val contentWidthPx = with(density) { timelineContentWidth.toPx() }

                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rulerHeight)
                            ) {
                                val visStartPx = (scrollPxSnapshot - viewportWidthPx).coerceAtLeast(0f)
                                val visEndPx = (scrollPxSnapshot + viewportWidthPx * 1.6f)
                                    .coerceAtMost(contentWidthPx + stepSec * pxPerSecPx)
                                val firstIdx = floor(visStartPx / (stepSec * pxPerSecPx)).toInt().coerceAtLeast(0)
                                val lastIdx = ceil(visEndPx / (stepSec * pxPerSecPx)).toInt().coerceAtLeast(firstIdx)
                                val dotRadiusPx = 1.25.dp.toPx()
                                val centerY = rulerHeightPx * 0.50f

                                for (idx in firstIdx..lastIdx) {
                                    val sec = idx.toLong() * stepSec
                                    val x = sec * pxPerSecPx
                                    if (x <= contentWidthPx + pxPerSecPx * stepSec * 0.5f) {
                                        val label = formatShortTimeUs(sec * 1_000_000L)
                                        val measured = textMeasurer.measure(
                                            text = label,
                                            style = rulerLabelStyle
                                        )
                                        drawText(
                                            textLayoutResult = measured,
                                            topLeft = Offset(
                                                x = (x - measured.size.width / 2f).coerceAtLeast(0f),
                                                y = centerY - measured.size.height / 2f
                                            )
                                        )
                                        val halfX = x + (stepSec * 0.5f) * pxPerSecPx
                                        if (halfX <= contentWidthPx + 2f) {
                                            drawCircle(
                                                color = S5TimelineRulerDot,
                                                radius = dotRadiusPx,
                                                center = Offset(halfX, centerY)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(rulerToTracksGap))

                            // Uniform 36.dp multi-clip track lanes with exact 12.dp #131313 gaps
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                val needsVerticalScroll = (totalTracksHeight + tracksInnerBottomPad) > maxHeight
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(
                                            state = vScroll,
                                            enabled = needsVerticalScroll && draggingLayerId == null && activeTrimLayerId == null && !isPinchZooming,
                                            overscrollEffect = null
                                        )
                                        .padding(bottom = tracksInnerBottomPad)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(totalTracksHeight)
                                    ) {
                                        // Steady crisp white boundary lines at exact 00:00 start & endingPointUs end
                                        if (currentTimeUs <= 10_000L) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .offset(x = (-1).dp)
                                                    .width(2.dp)
                                                    .height(totalTracksHeight)
                                                    .zIndex(1f)
                                                    .background(S5TimelinePlayhead.copy(alpha = 0.72f))
                                            )
                                        }
                                        if (currentTimeUs >= endingUs - 10_000L) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .offset(x = timelineContentWidth - 1.dp)
                                                    .width(2.dp)
                                                    .height(totalTracksHeight)
                                                    .zIndex(1f)
                                                    .background(S5TimelinePlayhead.copy(alpha = 0.72f))
                                            )
                                        }

                                        if (trackRows.isEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .width(timelineContentWidth.coerceAtLeast(180.dp))
                                                    .height(trackHeight)
                                                    .clip(RoundedCornerShape(CLIP_CORNER_RADIUS_DP))
                                                    .background(S5TimelineSlot)
                                                    .border(0.5.dp, S5TimelineSlotBorder, RoundedCornerShape(CLIP_CORNER_RADIUS_DP)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Add media clip",
                                                    color = S5TimelineRulerText,
                                                    fontFamily = InterFont,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        } else {
                                            // Recessed #262626 rounded track slots (exact video lane appearance)
                                            val slotWidthDp = timelineContentWidth.coerceAtLeast(120.dp)
                                            trackRows.indices.forEach { rIdx ->
                                                Box(
                                                    modifier = Modifier
                                                        .offset(y = rowStepDp * rIdx)
                                                        .width(slotWidthDp)
                                                        .height(trackHeight)
                                                        .clip(RoundedCornerShape(CLIP_CORNER_RADIUS_DP))
                                                        .background(S5TimelineSlot)
                                                        .border(0.5.dp, S5TimelineSlotBorder, RoundedCornerShape(CLIP_CORNER_RADIUS_DP))
                                                )
                                            }

                                            // Steady, solid warm amber-gold (#E6B83E) gap insertion bar (NO blinking!)
                                            val gapIdx = dragInsertGapIndex
                                            if (draggingLayerId != null && gapIdx != null) {
                                                val lineCenterY = when {
                                                    gapIdx <= 0 -> -(trackSpacing / 2)
                                                    gapIdx >= trackRows.size -> totalTracksHeight + (trackSpacing / 2)
                                                    else -> (rowStepDp * gapIdx) - (trackSpacing / 2)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .offset(y = lineCenterY - 1.dp)
                                                        .fillMaxWidth()
                                                        .height(2.dp)
                                                        .zIndex(14f)
                                                        .background(S5TimelineReorderGold)
                                                )
                                            }

                                            // Render every uniform-height clip strip (ZERO scaling, ZERO shadow lift, ZERO overshoot!)
                                            trackRows.forEachIndexed { rowIndex, rowClips ->
                                                rowClips.forEach { layer ->
                                                    key(layer.id) {
                                                        val keyframes = project.keyframeTracks[layer.id]?.keyframes.orEmpty()
                                                        val isSelected = layer.id == selectedLayerId
                                                        val isDraggingThis = draggingLayerId == layer.id
                                                        val isTrimmingThis = activeTrimLayerId == layer.id

                                                        // Crisp zero-overshoot row transition (NOT an underdamped spring!)
                                                        val animatedRowY by animateDpAsState(
                                                            targetValue = rowStepDp * rowIndex,
                                                            animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
                                                            label = "timeline_row_y"
                                                        )
                                                        val clipAlpha = when {
                                                            layer.isHidden -> 0.35f
                                                            layer.type == LayerType.AUDIO && layer.audio.isMuted -> 0.45f
                                                            else -> 1f
                                                        }

                                                        val effectiveStartUs = when {
                                                            isDraggingThis -> (dragCurrentStartUs ?: layer.startTimeUs).coerceAtLeast(0L)
                                                            isTrimmingThis -> activeTrimStartUs.coerceAtLeast(0L)
                                                            else -> layer.startTimeUs.coerceAtLeast(0L)
                                                        }
                                                        val effectiveDurationUs = if (isTrimmingThis) activeTrimDurationUs else layer.durationUs
                                                        val startDp = ((effectiveStartUs / 1_000_000f) * pxPerSec).dp
                                                        val widthDp = ((effectiveDurationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(18.dp)
                                                        val clipShape = RoundedCornerShape(CLIP_CORNER_RADIUS_DP)

                                                        val isAudio = layer.type == LayerType.AUDIO
                                                        val isText = layer.type == LayerType.TEXT
                                                        val isVideo = layer.type == LayerType.VIDEO
                                                        val isImage = layer.type == LayerType.PHOTO || layer.type == LayerType.PNG

                                                        val latestLayer by rememberUpdatedState(layer)
                                                        var layerCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }

                                                        val showHandles = isSelected && !layer.isLocked && !isDraggingThis && widthDp >= 34.dp
                                                        val handleVisualW = if (widthDp >= 64.dp) TRIM_HANDLE_WIDTH_DP else 10.dp
                                                        val handleTouchW = if (widthDp >= 82.dp) 22.dp else handleVisualW

                                                        val barBackgroundColor = when {
                                                            isAudio -> palette.audioClip
                                                            isText -> palette.textClip
                                                            else -> S5TimelineSlot
                                                        }

                                                        val snappedRowOffsetDp = if (isDraggingThis) {
                                                            with(density) { dragSnappedOffsetY.toDp() }
                                                        } else 0.dp

                                                        Box(
                                                            modifier = Modifier
                                                                .offset(y = animatedRowY + snappedRowOffsetDp)
                                                                .fillMaxWidth()
                                                                .height(trackHeight)
                                                                .zIndex(
                                                                    when {
                                                                        isDraggingThis -> 12f
                                                                        isTrimmingThis -> 10f
                                                                        isSelected -> 5f
                                                                        else -> 2f
                                                                    }
                                                                )
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .offset(x = startDp)
                                                                    .width(widthDp)
                                                                    .height(trackHeight)
                                                                    .clip(clipShape)
                                                                    .background(barBackgroundColor.copy(alpha = clipAlpha))
                                                                    .onGloballyPositioned { layerCoords = it }
                                                                    .drawWithContent {
                                                                        drawContent()
                                                                        if (isSelected || isDraggingThis) {
                                                                            val borderW = 2.dp.toPx()
                                                                            val half = borderW / 2f
                                                                            val cr = CLIP_CORNER_RADIUS_DP.toPx()
                                                                                .coerceAtMost(minOf(size.width, size.height) / 2f)
                                                                            drawRoundRect(
                                                                                color = S5TimelineSelection,
                                                                                topLeft = Offset(half, half),
                                                                                size = Size(
                                                                                    (size.width - borderW).coerceAtLeast(0f),
                                                                                    (size.height - borderW).coerceAtLeast(0f)
                                                                                ),
                                                                                cornerRadius = CornerRadius(cr, cr),
                                                                                style = Stroke(width = borderW)
                                                                            )
                                                                        } else {
                                                                            val cr = CLIP_CORNER_RADIUS_DP.toPx()
                                                                            drawRoundRect(
                                                                                color = S5TimelineClipBorder,
                                                                                topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                                                                                size = Size(
                                                                                    (size.width - 1.dp.toPx()).coerceAtLeast(0f),
                                                                                    (size.height - 1.dp.toPx()).coerceAtLeast(0f)
                                                                                ),
                                                                                cornerRadius = CornerRadius(cr, cr),
                                                                                style = Stroke(width = 0.8.dp.toPx())
                                                                            )
                                                                        }
                                                                    }
                                                                    // Solid, deterministic gesture controller:
                                                                    // - Quick tap -> select/deselect (NO scaling, NO wobble!)
                                                                    // - Quick swipe -> scrubs timeline normally
                                                                    // - Hold (~220ms) -> rigid horizontal slide with edge auto-scroll & exact snapping;
                                                                    //   moving vertically past 28.dp snaps discretely onto track lanes (NO floating/flying!)
                                                                    .pointerInput(layer.id) {
                                                                        awaitEachGesture {
                                                                            val down = awaitFirstDown(requireUnconsumed = false)
                                                                            if (down.isConsumed || draggingKfId != null) return@awaitEachGesture

                                                                            val slop = viewConfiguration.touchSlop
                                                                            val downLocalPos = down.position
                                                                            var movedPastSlop = false
                                                                            var releasedEarly = false

                                                                            val finishedEarly = withTimeoutOrNull(LONG_PRESS_GRAB_MS) {
                                                                                while (true) {
                                                                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                                                        ?: return@withTimeoutOrNull true
                                                                                    if (change.isConsumed) {
                                                                                        movedPastSlop = true
                                                                                        return@withTimeoutOrNull true
                                                                                    }
                                                                                    if (!change.pressed) {
                                                                                        change.consume()
                                                                                        releasedEarly = true
                                                                                        return@withTimeoutOrNull true
                                                                                    }
                                                                                    if ((change.position - downLocalPos).getDistance() > slop) {
                                                                                        movedPastSlop = true
                                                                                        return@withTimeoutOrNull true
                                                                                    }
                                                                                }
                                                                                @Suppress("UNREACHABLE_CODE")
                                                                                true
                                                                            }

                                                                            if (releasedEarly) {
                                                                                latestOnToggleSelectLayer(latestLayer.id)
                                                                                return@awaitEachGesture
                                                                            }
                                                                            if (finishedEarly != null || movedPastSlop) {
                                                                                return@awaitEachGesture
                                                                            }

                                                                            val grabbedLayer = latestLayer
                                                                            if (grabbedLayer.isLocked) return@awaitEachGesture

                                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                            latestOnSelectLayer(grabbedLayer.id)
                                                                            latestOnBeginLayerDrag()

                                                                            val rowsAtStart = groupLayersIntoRows(latestProject.layers)
                                                                            val startRowIdx = rowsAtStart.indexOfFirst { row ->
                                                                                row.any { it.id == grabbedLayer.id }
                                                                            }.coerceAtLeast(0)

                                                                            val initialStartUs = grabbedLayer.startTimeUs.coerceAtLeast(0L)
                                                                            val durationUs = grabbedLayer.durationUs
                                                                            val startRoot = layerCoords?.localToRoot(downLocalPos) ?: downLocalPos
                                                                            val startScroll = hScroll.value.toFloat()

                                                                            var pendingDropStartUs = initialStartUs
                                                                            var hoveredTargetIdx = startRowIdx
                                                                            var hoveredInsertAsNewRow = false
                                                                            var verticalUnlocked = false
                                                                            var lastReportedGap: Int? = null
                                                                            var lastSnapUs: Long? = null

                                                                            draggingLayerId = grabbedLayer.id
                                                                            dragInitialStartUs = initialStartUs
                                                                            dragCurrentStartUs = initialStartUs
                                                                            dragStartAnchorRootX = startRoot.x
                                                                            dragStartScrollPx = startScroll
                                                                            dragCurrentFingerRootX = startRoot.x
                                                                            dragSnappedOffsetY = 0f
                                                                            dragInsertGapIndex = null
                                                                            snapGuideTimeUs = null

                                                                            try {
                                                                                while (true) {
                                                                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                                    change.consume()
                                                                                    if (!change.pressed) break

                                                                                    val curRoot = layerCoords?.localToRoot(change.position) ?: change.position
                                                                                    dragCurrentFingerRootX = curRoot.x
                                                                                    val totalDxPx = (curRoot.x - startRoot.x) + (hScroll.value - startScroll)
                                                                                    val rawDyPx = curRoot.y - startRoot.y
                                                                                    val secPx = latestPxPerSecPx.coerceAtLeast(0.5f)
                                                                                    val dxUs = ((totalDxPx / secPx) * 1_000_000f).toLong()
                                                                                    val rawStartUs = (initialStartUs + dxUs).coerceAtLeast(0L)

                                                                                    // Exact magnetic snapping to 00:00, playhead, and other clip edges
                                                                                    val snapThresholdUs = ((snapThresholdPx / secPx) * 1_000_000f)
                                                                                        .toLong()
                                                                                        .coerceAtLeast(40_000L)
                                                                                    val candidates = buildList {
                                                                                        add(0L)
                                                                                        add(latestCurrentTimeUs)
                                                                                        latestProject.layers.forEach { other ->
                                                                                            if (other.id != grabbedLayer.id) {
                                                                                                add(other.startTimeUs)
                                                                                                add(other.endTimeUs)
                                                                                            }
                                                                                        }
                                                                                    }
                                                                                    val leftSnap = findNearestSnap(rawStartUs, candidates, snapThresholdUs)
                                                                                    val rightSnap = findNearestSnap(rawStartUs + durationUs, candidates, snapThresholdUs)
                                                                                    val snappedStartUs: Long
                                                                                    val guideUs: Long?
                                                                                    when {
                                                                                        rawStartUs == 0L -> {
                                                                                            snappedStartUs = 0L
                                                                                            guideUs = 0L
                                                                                        }
                                                                                        leftSnap != null && (rightSnap == null || abs(rawStartUs - leftSnap) <= abs((rawStartUs + durationUs) - rightSnap)) -> {
                                                                                            snappedStartUs = leftSnap.coerceAtLeast(0L)
                                                                                            guideUs = snappedStartUs
                                                                                        }
                                                                                        rightSnap != null -> {
                                                                                            snappedStartUs = (rightSnap - durationUs).coerceAtLeast(0L)
                                                                                            guideUs = rightSnap
                                                                                        }
                                                                                        else -> {
                                                                                            snappedStartUs = rawStartUs
                                                                                            guideUs = null
                                                                                        }
                                                                                    }

                                                                                    if (guideUs != lastSnapUs) {
                                                                                        lastSnapUs = guideUs
                                                                                        if (guideUs != null) {
                                                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                        }
                                                                                    }

                                                                                    // Grounded discrete lane-locking (NO loose airplane/kite floating!)
                                                                                    val rowsNow = groupLayersIntoRows(latestProject.layers)
                                                                                    val rowCount = rowsNow.size.coerceAtLeast(1)
                                                                                    if (!verticalUnlocked && abs(rawDyPx) >= verticalUnlockPx) {
                                                                                        verticalUnlocked = true
                                                                                    }
                                                                                    val nextSnappedOffsetY: Float
                                                                                    val newGapIdx: Int?
                                                                                    if (!verticalUnlocked) {
                                                                                        hoveredTargetIdx = startRowIdx.coerceIn(0, rowCount - 1)
                                                                                        hoveredInsertAsNewRow = false
                                                                                        newGapIdx = null
                                                                                        nextSnappedOffsetY = 0f
                                                                                    } else {
                                                                                        val centerY = startRowIdx * rowStepPx + trackHeightPx / 2f + rawDyPx
                                                                                        val targetRowFloat = (centerY - trackHeightPx / 2f) / rowStepPx
                                                                                        val nearestRow = targetRowFloat.roundToInt().coerceIn(0, rowCount - 1)
                                                                                        val frac = abs(targetRowFloat - nearestRow)
                                                                                        if (frac > 0.34f) {
                                                                                            // Inside the gap between two rows -> show steady gold insertion line,
                                                                                            // keep clip locked cleanly on nearest row slot (never floats in mid-air!)
                                                                                            val matchedGap = (centerY / rowStepPx).roundToInt().coerceIn(0, rowCount)
                                                                                            hoveredTargetIdx = matchedGap
                                                                                            hoveredInsertAsNewRow = true
                                                                                            newGapIdx = matchedGap
                                                                                            nextSnappedOffsetY = ((nearestRow - startRowIdx) * rowStepPx)
                                                                                        } else {
                                                                                            hoveredTargetIdx = nearestRow
                                                                                            hoveredInsertAsNewRow = false
                                                                                            newGapIdx = null
                                                                                            nextSnappedOffsetY = ((nearestRow - startRowIdx) * rowStepPx)
                                                                                        }
                                                                                    }

                                                                                    if (newGapIdx != lastReportedGap) {
                                                                                        lastReportedGap = newGapIdx
                                                                                        if (newGapIdx != null) {
                                                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                        }
                                                                                    }

                                                                                    snapGuideTimeUs = guideUs
                                                                                    dragInsertGapIndex = newGapIdx
                                                                                    pendingDropStartUs = snappedStartUs
                                                                                    dragCurrentStartUs = snappedStartUs
                                                                                    dragSnappedOffsetY = nextSnappedOffsetY
                                                                                }
                                                                            } finally {
                                                                                val finalDropStart = (dragCurrentStartUs ?: pendingDropStartUs).coerceAtLeast(0L)
                                                                                latestOnDropLayerOnTrackOrGap(
                                                                                    grabbedLayer.id,
                                                                                    hoveredTargetIdx,
                                                                                    hoveredInsertAsNewRow,
                                                                                    finalDropStart,
                                                                                    null
                                                                                )
                                                                                draggingLayerId = null
                                                                                dragCurrentStartUs = null
                                                                                dragSnappedOffsetY = 0f
                                                                                dragInsertGapIndex = null
                                                                                snapGuideTimeUs = null
                                                                                latestOnEndLayerDrag()
                                                                            }
                                                                        }
                                                                    }
                                                                    .testTag("timeline_layer_${layer.id}")
                                                            ) {
                                                                val contentStartPad = if (showHandles) handleVisualW + 6.dp else 8.dp
                                                                val contentEndPad = if (showHandles) handleVisualW + 6.dp else 8.dp

                                                                when {
                                                                    isAudio -> TimelineAudioClipContent(
                                                                        layer = layer,
                                                                        waveColor = palette.audioWave,
                                                                        labelColor = S5TimelineTimerCurrent,
                                                                        widthDp = widthDp,
                                                                        startPad = contentStartPad,
                                                                        endPad = contentEndPad,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    isVideo -> TimelineVideoFilmstrip(
                                                                        layer = layer,
                                                                        widthDp = widthDp,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    isImage -> TimelinePanoramicImageStrip(
                                                                        layer = layer,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    isText -> {
                                                                        val displayText = layer.textStyle?.text
                                                                            ?.takeIf { it.isNotBlank() }
                                                                            ?: layer.name
                                                                        Text(
                                                                            text = displayText,
                                                                            color = S5TimelineTimerCurrent,
                                                                            fontFamily = InterFont,
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            fontSize = 11.5.sp,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis,
                                                                            modifier = Modifier
                                                                                .align(Alignment.CenterStart)
                                                                                .padding(start = contentStartPad, end = contentEndPad)
                                                                        )
                                                                    }
                                                                }

                                                                if (layer.isLocked || layer.isHidden) {
                                                                    Row(
                                                                        modifier = Modifier
                                                                            .align(Alignment.TopEnd)
                                                                            .padding(top = 3.dp, end = contentEndPad)
                                                                            .clip(RoundedCornerShape(4.dp))
                                                                            .background(Color.Black.copy(alpha = 0.56f))
                                                                            .padding(horizontal = 3.dp, vertical = 2.dp),
                                                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        if (layer.isLocked) {
                                                                            Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(9.dp))
                                                                        }
                                                                        if (layer.isHidden) {
                                                                            Icon(Icons.Rounded.VisibilityOff, null, tint = Color.White, modifier = Modifier.size(9.dp))
                                                                        }
                                                                    }
                                                                }

                                                                if ((isSelected && widthDp >= 94.dp) || (isTrimmingThis && widthDp >= 62.dp)) {
                                                                    TimelineClipDurationBadge(
                                                                        durationUs = effectiveDurationUs,
                                                                        modifier = Modifier
                                                                            .align(Alignment.CenterEnd)
                                                                            .padding(end = if (showHandles) handleVisualW + 4.dp else 5.dp)
                                                                    )
                                                                }

                                                                // Crisp pure-white rounded trim caps with dark vertical grip notch
                                                                if (showHandles) {
                                                                    var leftHandleCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }
                                                                    var rightHandleCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }

                                                                    // Left Trim Handle
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .align(Alignment.CenterStart)
                                                                            .width(handleTouchW)
                                                                            .fillMaxHeight()
                                                                            .zIndex(8f)
                                                                            .onGloballyPositioned { leftHandleCoords = it }
                                                                            .pointerInput(layer.id) {
                                                                                awaitEachGesture {
                                                                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                                                    if (down.isConsumed || draggingKfId != null) return@awaitEachGesture
                                                                                    val curLayer = latestLayer
                                                                                    if (curLayer.isLocked) return@awaitEachGesture
                                                                                    down.consume()

                                                                                    val fixedEndUs = curLayer.endTimeUs
                                                                                    val initStartUs = curLayer.startTimeUs.coerceAtLeast(0L)
                                                                                    val startRootX = leftHandleCoords?.localToRoot(down.position)?.x ?: down.position.x
                                                                                    val startScroll = hScroll.value.toFloat()

                                                                                    activeTrimLayerId = curLayer.id
                                                                                    activeTrimIsLeft = true
                                                                                    trimFixedEdgeUs = fixedEndUs
                                                                                    trimInitialEdgeUs = initStartUs
                                                                                    trimStartAnchorRootX = startRootX
                                                                                    trimStartScrollPx = startScroll
                                                                                    trimCurrentFingerRootX = startRootX
                                                                                    activeTrimStartUs = initStartUs
                                                                                    activeTrimDurationUs = curLayer.durationUs
                                                                                    snapGuideTimeUs = initStartUs
                                                                                    latestOnBeginLayerDrag()

                                                                                    var nextStart = initStartUs
                                                                                    var lastSnapUs: Long? = null
                                                                                    try {
                                                                                        while (true) {
                                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                                            if (event.changes.count { it.pressed } >= 2) break
                                                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                                            change.consume()
                                                                                            if (!change.pressed) break

                                                                                            val curRootX = leftHandleCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                                            trimCurrentFingerRootX = curRootX
                                                                                            val secPx = latestPxPerSecPx.coerceAtLeast(0.5f)
                                                                                            val totalDxPx = (curRootX - startRootX) + (hScroll.value - startScroll)
                                                                                            val rawStart = (initStartUs + (totalDxPx / secPx) * 1_000_000f)
                                                                                                .toLong()
                                                                                                .coerceIn(0L, fixedEndUs - MIN_LAYER_DURATION_US)

                                                                                            val thresholdUs = ((snapThresholdPx / secPx) * 1_000_000f).toLong().coerceAtLeast(40_000L)
                                                                                            val candidates = buildList {
                                                                                                add(0L)
                                                                                                add(latestCurrentTimeUs)
                                                                                                latestProject.layers.forEach { other ->
                                                                                                    if (other.id != curLayer.id) {
                                                                                                        add(other.startTimeUs)
                                                                                                        add(other.endTimeUs)
                                                                                                    }
                                                                                                }
                                                                                            }
                                                                                            val snapped = findNearestSnap(rawStart, candidates, thresholdUs)
                                                                                            nextStart = if (snapped != null && snapped in 0L..(fixedEndUs - MIN_LAYER_DURATION_US)) {
                                                                                                if (snapped != lastSnapUs) {
                                                                                                    lastSnapUs = snapped
                                                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                                }
                                                                                                snapped
                                                                                            } else {
                                                                                                lastSnapUs = null
                                                                                                rawStart
                                                                                            }
                                                                                            snapGuideTimeUs = nextStart
                                                                                            activeTrimStartUs = nextStart
                                                                                            activeTrimDurationUs = fixedEndUs - nextStart
                                                                                        }
                                                                                    } finally {
                                                                                        val finalStart = activeTrimStartUs.coerceIn(0L, fixedEndUs - MIN_LAYER_DURATION_US)
                                                                                        latestOnSetLayerRange(curLayer.id, finalStart, fixedEndUs - finalStart)
                                                                                        activeTrimLayerId = null
                                                                                        snapGuideTimeUs = null
                                                                                        latestOnEndLayerDrag()
                                                                                    }
                                                                                }
                                                                            }
                                                                            .testTag("trim_left_${layer.id}"),
                                                                        contentAlignment = Alignment.CenterStart
                                                                    ) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .width(handleVisualW)
                                                                                .fillMaxHeight()
                                                                                .background(S5TimelineSelection),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Box(
                                                                                modifier = Modifier
                                                                                    .width(2.dp)
                                                                                    .height(14.dp)
                                                                                    .clip(RoundedCornerShape(1.dp))
                                                                                    .background(S5TimelineHandleNotch)
                                                                            )
                                                                        }
                                                                    }

                                                                    // Right Trim Handle
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .align(Alignment.CenterEnd)
                                                                            .width(handleTouchW)
                                                                            .fillMaxHeight()
                                                                            .zIndex(8f)
                                                                            .onGloballyPositioned { rightHandleCoords = it }
                                                                            .pointerInput(layer.id) {
                                                                                awaitEachGesture {
                                                                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                                                    if (down.isConsumed || draggingKfId != null) return@awaitEachGesture
                                                                                    val curLayer = latestLayer
                                                                                    if (curLayer.isLocked) return@awaitEachGesture
                                                                                    down.consume()

                                                                                    val fixedStartUs = curLayer.startTimeUs.coerceAtLeast(0L)
                                                                                    val initEndUs = curLayer.endTimeUs
                                                                                    val startRootX = rightHandleCoords?.localToRoot(down.position)?.x ?: down.position.x
                                                                                    val startScroll = hScroll.value.toFloat()

                                                                                    activeTrimLayerId = curLayer.id
                                                                                    activeTrimIsLeft = false
                                                                                    trimFixedEdgeUs = fixedStartUs
                                                                                    trimInitialEdgeUs = initEndUs
                                                                                    trimStartAnchorRootX = startRootX
                                                                                    trimStartScrollPx = startScroll
                                                                                    trimCurrentFingerRootX = startRootX
                                                                                    activeTrimStartUs = fixedStartUs
                                                                                    activeTrimDurationUs = curLayer.durationUs
                                                                                    snapGuideTimeUs = initEndUs
                                                                                    latestOnBeginLayerDrag()

                                                                                    var nextDur = curLayer.durationUs
                                                                                    var lastSnapUs: Long? = null
                                                                                    try {
                                                                                        while (true) {
                                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                                            if (event.changes.count { it.pressed } >= 2) break
                                                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                                            change.consume()
                                                                                            if (!change.pressed) break

                                                                                            val curRootX = rightHandleCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                                            trimCurrentFingerRootX = curRootX
                                                                                            val secPx = latestPxPerSecPx.coerceAtLeast(0.5f)
                                                                                            val totalDxPx = (curRootX - startRootX) + (hScroll.value - startScroll)
                                                                                            val minEndUs = fixedStartUs + MIN_LAYER_DURATION_US
                                                                                            val rawEnd = (initEndUs + (totalDxPx / secPx) * 1_000_000f)
                                                                                                .toLong()
                                                                                                .coerceAtLeast(minEndUs)

                                                                                            val thresholdUs = ((snapThresholdPx / secPx) * 1_000_000f).toLong().coerceAtLeast(40_000L)
                                                                                            val candidates = buildList {
                                                                                                add(latestCurrentTimeUs)
                                                                                                latestProject.layers.forEach { other ->
                                                                                                    if (other.id != curLayer.id) {
                                                                                                        add(other.startTimeUs)
                                                                                                        add(other.endTimeUs)
                                                                                                    }
                                                                                                }
                                                                                            }
                                                                                            val snapped = findNearestSnap(rawEnd, candidates, thresholdUs)
                                                                                            val finalEnd = if (snapped != null && snapped >= minEndUs) {
                                                                                                if (snapped != lastSnapUs) {
                                                                                                    lastSnapUs = snapped
                                                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                                }
                                                                                                snapped
                                                                                            } else {
                                                                                                lastSnapUs = null
                                                                                                rawEnd
                                                                                            }
                                                                                            snapGuideTimeUs = finalEnd
                                                                                            nextDur = finalEnd - fixedStartUs
                                                                                            activeTrimStartUs = fixedStartUs
                                                                                            activeTrimDurationUs = nextDur
                                                                                        }
                                                                                    } finally {
                                                                                        val finalDur = activeTrimDurationUs.coerceAtLeast(MIN_LAYER_DURATION_US)
                                                                                        latestOnSetLayerRange(curLayer.id, fixedStartUs, finalDur)
                                                                                        activeTrimLayerId = null
                                                                                        snapGuideTimeUs = null
                                                                                        latestOnEndLayerDrag()
                                                                                    }
                                                                                }
                                                                            }
                                                                            .testTag("trim_right_${layer.id}"),
                                                                        contentAlignment = Alignment.CenterEnd
                                                                    ) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .width(handleVisualW)
                                                                                .fillMaxHeight()
                                                                                .background(S5TimelineSelection),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Box(
                                                                                modifier = Modifier
                                                                                    .width(2.dp)
                                                                                    .height(14.dp)
                                                                                    .clip(RoundedCornerShape(1.dp))
                                                                                    .background(S5TimelineHandleNotch)
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }

                                                            // Keyframe vertical diamond markers
                                                            val kfTouchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(pxPerSec)
                                                            val markerHitWidth = 36.dp
                                                            keyframes.forEach { kf ->
                                                                key(kf.id) {
                                                                    val isDraggingThisKf = draggingKfId == kf.id && draggingKfLayerId == layer.id
                                                                    val displayTimestampUs = if (isDraggingThisKf && draggingKfTimeUs != null) {
                                                                        draggingKfTimeUs!!
                                                                    } else {
                                                                        kf.timestampUs
                                                                    }
                                                                    val relUs = (displayTimestampUs - effectiveStartUs).coerceIn(0L, effectiveDurationUs)
                                                                    val kfOffsetDp = ((relUs / 1_000_000f) * pxPerSec).dp
                                                                    val isActiveAtPlayhead = abs(displayTimestampUs - currentTimeUs) <= kfTouchToleranceUs
                                                                    val kfW = if (isActiveAtPlayhead) TimelineTrackingService.KEYFRAME_ACTIVE_WIDTH_DP.dp else TimelineTrackingService.KEYFRAME_INACTIVE_WIDTH_DP.dp
                                                                    val kfH = if (isActiveAtPlayhead) TimelineTrackingService.KEYFRAME_ACTIVE_HEIGHT_DP.dp else TimelineTrackingService.KEYFRAME_INACTIVE_HEIGHT_DP.dp
                                                                    val latestKf by rememberUpdatedState(kf)
                                                                    var markerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                                                    Box(
                                                                        modifier = Modifier
                                                                            .align(Alignment.CenterStart)
                                                                            .offset(x = kfOffsetDp - (markerHitWidth / 2f))
                                                                            .width(markerHitWidth)
                                                                            .height(trackHeight)
                                                                            .zIndex(if (isDraggingThisKf) 16f else if (isActiveAtPlayhead) 14f else 10f)
                                                                            .onGloballyPositioned { markerCoords = it }
                                                                            .pointerInput(layer.id, kf.id) {
                                                                                awaitEachGesture {
                                                                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                                                    val curLayer = latestLayer
                                                                                    if (down.isConsumed || curLayer.isLocked || activeTrimLayerId != null || draggingLayerId != null) {
                                                                                        return@awaitEachGesture
                                                                                    }
                                                                                    val slop = viewConfiguration.touchSlop
                                                                                    val downPos = down.position
                                                                                    var cancelledEarly = false
                                                                                    val finishedEarly = withTimeoutOrNull(KEYFRAME_DRAG_HOLD_MS) {
                                                                                        while (true) {
                                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                                                                ?: return@withTimeoutOrNull true
                                                                                            if (change.isConsumed || !change.pressed || (change.position - downPos).getDistance() > slop) {
                                                                                                cancelledEarly = true
                                                                                                return@withTimeoutOrNull true
                                                                                            }
                                                                                        }
                                                                                        @Suppress("UNREACHABLE_CODE")
                                                                                        true
                                                                                    }
                                                                                    if (finishedEarly != null || cancelledEarly) return@awaitEachGesture

                                                                                    down.consume()
                                                                                    val grabbedKf = latestKf
                                                                                    val initTimeUs = grabbedKf.timestampUs
                                                                                    val startRootX = markerCoords?.localToRoot(downPos)?.x ?: downPos.x
                                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                                    draggingKfLayerId = curLayer.id
                                                                                    draggingKfId = grabbedKf.id
                                                                                    draggingKfTimeUs = initTimeUs
                                                                                    latestOnBeginKeyframeDrag()
                                                                                    try {
                                                                                        while (true) {
                                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                                            event.changes.forEach { it.consume() }
                                                                                            if (!change.pressed) break
                                                                                            val curRootX = markerCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                                            val deltaUs = (((curRootX - startRootX) / latestPxPerSecPx) * 1_000_000f).toLong()
                                                                                            val clamped = (initTimeUs + deltaUs).coerceIn(curLayer.startTimeUs, curLayer.endTimeUs)
                                                                                            draggingKfTimeUs = clamped
                                                                                            latestOnMoveKeyframe(curLayer.id, grabbedKf.id, clamped)
                                                                                        }
                                                                                    } finally {
                                                                                        draggingKfLayerId = null
                                                                                        draggingKfId = null
                                                                                        draggingKfTimeUs = null
                                                                                        latestOnEndKeyframeDrag()
                                                                                    }
                                                                                }
                                                                            }
                                                                            .testTag("keyframe_marker_${layer.id}_${kf.id}"),
                                                                        contentAlignment = Alignment.Center
                                                                    ) {
                                                                        KeyframeDiamondMarker(
                                                                            isActive = isActiveAtPlayhead,
                                                                            modifier = Modifier.size(width = kfW, height = kfH)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Steady, solid white vertical snap guide line (NO blinking!)
                                snapGuideTimeUs?.let { guideUs ->
                                    val guideX = ((guideUs / 1_000_000f) * latestPxPerSec).dp
                                    Box(
                                        modifier = Modifier
                                            .offset(x = guideX - 0.75.dp)
                                            .width(1.5.dp)
                                            .fillMaxHeight()
                                            .zIndex(15f)
                                            .background(S5TimelinePlayhead)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fixed Top-Left Timer Readout ("00:00 / 15:09") over smooth matte #131313 gradient mask
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .height(rulerHeight)
                .zIndex(24f)
                .background(
                    Brush.horizontalGradient(
                        0.0f to S5TimelineBg,
                        0.78f to S5TimelineBg,
                        1.0f to Color.Transparent
                    )
                )
                .padding(start = 10.dp, end = 22.dp)
                .testTag("timeline_duration_readout"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val formattedTimer = buildAnnotatedString {
                withStyle(SpanStyle(color = S5TimelineTimerCurrent, fontWeight = FontWeight.SemiBold)) {
                    append(formatShortTimeUs(currentTimeUs))
                }
                withStyle(SpanStyle(color = S5TimelineTimerTotal, fontWeight = FontWeight.Normal)) {
                    append(" / ")
                    append(formatShortTimeUs(endingUs))
                }
            }
            Text(
                text = formattedTimer,
                fontFamily = JetBrainsMonoFont,
                fontSize = 10.5.sp,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }

        // Left-Rail Row Controls (Eye / Mute) aligned strictly with uniform 36.dp rows & 12.dp gaps
        val railScrollOffsetDp = with(density) { vScroll.value.toDp() }
        val railWidth = 60.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(railWidth)
                .fillMaxHeight()
                .padding(top = rulerHeight + rulerToTracksGap)
                .zIndex(20f)
                .clipToBounds()
        ) {
            trackRows.forEachIndexed { rowIndex, rowClips ->
                val trackIdx = rowClips.firstOrNull()?.trackIndex ?: return@forEachIndexed
                val isAudioOnlyRow = rowClips.all { it.type == LayerType.AUDIO }
                val hasVideoRow = rowClips.any { it.type == LayerType.VIDEO }
                val isRowHidden = rowClips.all { it.isHidden }
                val isRowMuted = rowClips.all { it.audio.isMuted }
                val rowY = (rowStepDp * rowIndex) - railScrollOffsetDp
                Row(
                    modifier = Modifier
                        .offset(y = rowY)
                        .fillMaxWidth()
                        .height(trackHeight)
                        .background(
                            Brush.horizontalGradient(
                                0.0f to S5TimelineBg.copy(alpha = 0.94f),
                                0.78f to S5TimelineBg.copy(alpha = 0.86f),
                                1.0f to Color.Transparent
                            )
                        )
                        .padding(start = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    if (!isAudioOnlyRow) {
                        Box(
                            modifier = Modifier
                                .size(width = 28.dp, height = trackHeight)
                                .clickable {
                                    latestOnPausePlayback()
                                    onToggleRowHidden(trackIdx)
                                }
                                .testTag("track_rail_eye_$trackIdx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRowHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isRowHidden) "Show track row" else "Hide track row",
                                tint = if (isRowHidden) S5TimelineRulerDot else S5TimelineTimerCurrent.copy(alpha = 0.82f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (isAudioOnlyRow || hasVideoRow) {
                        Box(
                            modifier = Modifier
                                .size(width = 28.dp, height = trackHeight)
                                .clickable {
                                    latestOnPausePlayback()
                                    onToggleRowMuted(trackIdx)
                                }
                                .testTag("track_rail_mute_$trackIdx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRowMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isRowMuted) "Unmute track row" else "Mute track row",
                                tint = if (isRowMuted) S5TimelineRulerDot else S5TimelineTimerCurrent.copy(alpha = 0.82f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // FIXED CENTER PLAYHEAD — crisp 1.5.dp solid pure white vertical line
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(PLAYHEAD_LINE_WIDTH_DP)
                .fillMaxHeight()
                .zIndex(22f)
                .background(S5TimelinePlayhead)
                .testTag("fixed_center_playhead")
        )

        // ACTIVE RED KEYFRAME PLAYHEAD OVERLAY (non-interactive)
        val overlayTouchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(pxPerSec)
        val overlayScrollOffsetDp = with(density) { vScroll.value.toDp() }
        val activeDiamondW = TimelineTrackingService.KEYFRAME_ACTIVE_WIDTH_DP.dp
        val activeDiamondH = TimelineTrackingService.KEYFRAME_ACTIVE_HEIGHT_DP.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(76.dp)
                .fillMaxHeight()
                .padding(top = rulerHeight + rulerToTracksGap)
                .zIndex(23f)
                .clipToBounds()
        ) {
            trackRows.forEachIndexed { rowIndex, rowClips ->
                val rowY = (rowStepDp * rowIndex) - overlayScrollOffsetDp
                rowClips.forEach { layer ->
                    val kfs = project.keyframeTracks[layer.id]?.keyframes.orEmpty()
                    kfs.forEach { activeKf ->
                        val isDraggingActive = draggingKfId == activeKf.id && draggingKfLayerId == layer.id
                        val activeTimestampUs = if (isDraggingActive && draggingKfTimeUs != null) draggingKfTimeUs!! else activeKf.timestampUs
                        if (abs(activeTimestampUs - currentTimeUs) <= overlayTouchToleranceUs) {
                            val activeOffsetXDp = (((activeTimestampUs - currentTimeUs) / 1_000_000f) * pxPerSec).dp
                            KeyframeDiamondMarker(
                                isActive = true,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(x = activeOffsetXDp, y = rowY + (trackHeight - activeDiamondH) / 2f)
                                    .size(width = activeDiamondW, height = activeDiamondH)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Groups clips sharing the same trackIndex onto the SAME visual row (so split clips stay side-by-side).
 * Rows are ordered top (highest trackIndex / front layer) to bottom (lowest trackIndex / back layer).
 */
private fun groupLayersIntoRows(layers: List<EditorLayer>): List<List<EditorLayer>> {
    if (layers.isEmpty()) return emptyList()
    return layers
        .groupBy { it.trackIndex }
        .entries
        .sortedByDescending { it.key }
        .map { entry -> entry.value.sortedBy { it.startTimeUs } }
}

private fun findNearestSnap(targetUs: Long, candidates: List<Long>, thresholdUs: Long): Long? {
    var best: Long? = null
    var bestDist = thresholdUs
    for (candidate in candidates) {
        val dist = abs(targetUs - candidate)
        if (dist <= bestDist) {
            bestDist = dist
            best = candidate
        }
    }
    return best
}
