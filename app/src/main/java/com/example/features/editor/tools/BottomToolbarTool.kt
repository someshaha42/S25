package com.example.features.editor.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.PuffyIconBadge
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Shared compact Bottom Toolbar icon + label item.
 */
@Composable
fun BottomToolItem(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag(tag)
    ) {
        PuffyIconBadge(icon = icon, contentDescription = label, size = 26.dp, iconSize = 20.dp)
        Spacer(Modifier.height(1.dp))
        Text(
            text = label,
            color = palette.textPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
