package com.example.features.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.core.service.WorkspaceFocusLayout
import com.example.core.service.WorkspaceFocusService
import com.example.ui.theme.LocalS5Palette

/**
 * Universal zero-chrome container for EVERY option panel.
 * Styled with the unified Deep Navy Neumorphic glass surface.
 * Minus (—) bar completely removed — panels close cleanly via the floating [ ✕  ✓ ]
 * controls on the left of the focused layer row or the system Back button.
 */
@Composable
fun WorkspacePanelFrame(
    @Suppress("UNUSED_PARAMETER") focusService: WorkspaceFocusService,
    @Suppress("UNUSED_PARAMETER") layout: WorkspaceFocusLayout,
    @Suppress("UNUSED_PARAMETER") onCollapseClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalS5Palette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF151F35), palette.bgTop, Color(0xFF0C1324))
                )
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(1.dp)
                .zIndex(14f)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            palette.glassHighlight,
                            palette.accentBlue.copy(alpha = 0.28f),
                            palette.glassHighlight,
                            Color.Transparent
                        )
                    )
                )
        )
    }
}
