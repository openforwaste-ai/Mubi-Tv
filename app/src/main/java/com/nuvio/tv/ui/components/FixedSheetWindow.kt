package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.mobile.Dialog
import com.nuvio.tv.ui.theme.CinemaGlyphs

/**
 * A filter/picker window with a size that never changes: a centred panel of
 * fixed width/height (capped by the screen on small devices) on TV and phone
 * alike. Lists inside scroll within the panel instead of resizing it.
 */
@Composable
fun FixedSheetWindow(
    title: String,
    onDismiss: () -> Unit,
    containerColor: Color = Color(0xFF1C1C1F),
    showCloseButton: Boolean = true,
    searchQuery: String? = null,
    onSearchChange: ((String) -> Unit)? = null,
    searchHint: String = "",
    content: @Composable ColumnScope.() -> Unit
) {
    val configuration = LocalConfiguration.current
    val sheetWidth = minOf(600.dp, configuration.screenWidthDp.dp * 0.92f)
    val sheetHeight = minOf(680.dp, configuration.screenHeightDp.dp * 0.88f).coerceAtLeast(300.dp)
    val shape = RoundedCornerShape(24.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .width(sheetWidth)
                .height(sheetHeight)
                .clip(shape)
                .background(containerColor)
                .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    if (showCloseButton) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .tvKeyClick { onDismiss() }
                                .tvFocusOutline(CircleShape)
                                .clickable { onDismiss() }
                                .semantics { contentDescription = "Close" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                CinemaGlyphs.Close,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                if (searchQuery != null && onSearchChange != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            CinemaGlyphs.Search,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.60f),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = searchHint,
                                    color = Color.White.copy(alpha = 0.45f),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                                cursorBrush = SolidColor(Color.White)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

/**
 * One selectable row inside a [FixedSheetWindow]: the focused row inverts
 * (white row, black text + tick) so D-pad / remote position is always
 * obvious, in every build flavour.
 */
@Composable
fun SheetOptionRow(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val inverted = focused
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(if (inverted) Color.White else Color.Transparent)
            .tvKeyClick { onClick() }
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Text(
            text = label,
            color = if (inverted) Color.Black else if (selected) Color.White else Color(0xFFB8B8BC),
            fontSize = 15.sp,
            fontWeight = if (selected || inverted) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        if (selected) {
            Icon(
                imageVector = CinemaGlyphs.Tick,
                contentDescription = null,
                tint = if (inverted) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
