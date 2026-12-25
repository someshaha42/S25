package com.example.core.service

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.core.model.EditorMode
import com.example.core.model.OptionPanelType

/**
 * Immutable physical layout metrics produced by [WorkspaceFocusService].
 */
data class WorkspaceFocusLayout(
    val isFocusActive: Boolean,
    val focusedLayerId: String?,
    val canvasHeightDp: Float,
    val controlBarHeightDp: Float,
    val focusedStripHeightDp: Float,
    val panelHeightDp: Float
)

/**
 * Centralized workspace layout & focus service governing ALL option panels uniformly:
 * 1. Canvas height stays 100% FIXED across Normal Edit mode and Option Panel mode (zero jump/resize).
 * 2. Focused single-layer timeline strip removes the ruler row (`48.dp` clean row with floating
 *    left timecode and floating right keyframe/curve icons).
 * 3. Dragging the top Minus (—) bar DOWN smoothly cross-fades/blends the option panel opacity
 *    out to reveal the Normal Edit screen directly underneath — without resizing the canvas.
 * 4. Releasing before halfway smoothly blends back open; releasing at halfway or further closes.
 */
@Stable
class WorkspaceFocusService {

    companion object {
        const val CONTROL_BAR_HEIGHT_DP = 48f
        // Clean single focused layer row without ruler bar: 6dp top + 36dp track + 6dp bottom
        const val FOCUSED_STRIP_HEIGHT_DP = 48f
        const val NORMAL_BOTTOM_TOOLBAR_HEIGHT_DP = 61f
        // 28dp ruler + 8dp gap + (5 * 36dp tracks) + (4 * 12dp gaps) + 8dp breathing room = 272dp
        const val NORMAL_FIVE_LAYER_VISIBLE_TIMELINE_DP = 272f
        const val NORMAL_LOWER_SECTION_HEIGHT_DP =
            CONTROL_BAR_HEIGHT_DP + NORMAL_FIVE_LAYER_VISIBLE_TIMELINE_DP + NORMAL_BOTTOM_TOOLBAR_HEIGHT_DP
        const val MIN_OPEN_PANEL_HEIGHT_DP = 120f
        const val CLOSE_DOWN_DRAG_HALF_RATIO = 0.50f
    }

    /**
     * Live blend-dismiss progress from 0f (option panel fully visible) to 1f (fully faded out).
     * Never changes canvas or panel dimensions.
     */
    var dismissProgress by mutableFloatStateOf(0f)
        private set

    var isActivelyDismissing by mutableStateOf(false)
        private set

    private var wasFocusActive: Boolean = false
    private var dragAccumulatedDownDp: Float = 0f
    private var activePanelHeightForDismissDp: Float = 280f

    fun syncMode(editorMode: EditorMode, activeOptionPanel: OptionPanelType?) {
        val isNowActive = editorMode == EditorMode.OPTION_PANEL && activeOptionPanel != null
        if (isNowActive != wasFocusActive) {
            dismissProgress = 0f
            dragAccumulatedDownDp = 0f
            isActivelyDismissing = false
        }
        wasFocusActive = isNowActive
    }

    fun computeLayout(
        workspaceHeightDp: Float,
        editorMode: EditorMode,
        activeOptionPanel: OptionPanelType?,
        selectedLayerId: String?,
        @Suppress("UNUSED_PARAMETER") normalCanvasFraction: Float
    ): WorkspaceFocusLayout {
        val safeWorkspace = workspaceHeightDp.coerceAtLeast(320f)
        // Identical fixed canvas height in BOTH Normal Edit mode and Option Panel mode.
        val fixedCanvasDp = (safeWorkspace - NORMAL_LOWER_SECTION_HEIGHT_DP)
            .coerceIn(safeWorkspace * 0.34f, safeWorkspace * 0.72f)
        val isFocusActive = editorMode == EditorMode.OPTION_PANEL && activeOptionPanel != null

        if (!isFocusActive) {
            return WorkspaceFocusLayout(
                isFocusActive = false,
                focusedLayerId = null,
                canvasHeightDp = fixedCanvasDp,
                controlBarHeightDp = CONTROL_BAR_HEIGHT_DP,
                focusedStripHeightDp = 0f,
                panelHeightDp = 0f
            )
        }

        val panelDp = (safeWorkspace - fixedCanvasDp - CONTROL_BAR_HEIGHT_DP - FOCUSED_STRIP_HEIGHT_DP)
            .coerceAtLeast(MIN_OPEN_PANEL_HEIGHT_DP)

        return WorkspaceFocusLayout(
            isFocusActive = true,
            focusedLayerId = selectedLayerId,
            canvasHeightDp = fixedCanvasDp,
            controlBarHeightDp = CONTROL_BAR_HEIGHT_DP,
            focusedStripHeightDp = FOCUSED_STRIP_HEIGHT_DP,
            panelHeightDp = panelDp
        )
    }

    fun beginDismissDrag(currentPanelHeightDp: Float) {
        isActivelyDismissing = true
        dragAccumulatedDownDp = 0f
        activePanelHeightForDismissDp = currentPanelHeightDp.coerceAtLeast(MIN_OPEN_PANEL_HEIGHT_DP)
        dismissProgress = 0f
    }

    /**
     * Tracks vertical drag on the Minus (—) bar strictly as an opacity blend (zero resizing).
     * Reaches full fade (1f) when dragged down by half of the panel height.
     */
    fun dragDismissBy(deltaYDp: Float) {
        if (!isActivelyDismissing) return
        dragAccumulatedDownDp = (dragAccumulatedDownDp + deltaYDp).coerceAtLeast(0f)
        val closeDistanceDp = (activePanelHeightForDismissDp * CLOSE_DOWN_DRAG_HALF_RATIO).coerceAtLeast(60f)
        dismissProgress = (dragAccumulatedDownDp / closeDistanceDp).coerceIn(0f, 1f)
    }

    /**
     * Returns true ONLY if the user pulled down at least halfway (or all the way down).
     * Returns false for light touches/short pulls and restores dismissProgress back to 0f.
     */
    fun endDismissDrag(): Boolean {
        isActivelyDismissing = false
        val closeDistanceDp = (activePanelHeightForDismissDp * CLOSE_DOWN_DRAG_HALF_RATIO).coerceAtLeast(60f)
        val shouldClose = dragAccumulatedDownDp >= closeDistanceDp
        dragAccumulatedDownDp = 0f
        if (!shouldClose) {
            dismissProgress = 0f
        } else {
            dismissProgress = 1f
        }
        return shouldClose
    }

    fun resetDismissState() {
        isActivelyDismissing = false
        dragAccumulatedDownDp = 0f
        dismissProgress = 0f
    }
}
