@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput

import com.nuvio.tv.ui.theme.CinemaGlyphs

import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.keepLtr

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames

/**
 * Settings value rows are popup pickers, not sliders: tapping a row opens
 * a list dialog with preset stops (5-unit gaps for most ranges) plus fixed
 * -1 / +1 fine-tune buttons inside the dialog. Tapping a preset picks that
 * exact value; -1/+1 nudge the current value by one unit (e.g. preset 5
 * becomes 6), and picking a preset afterwards lands on the preset itself
 * (never 11 or 1). Ranges keep their [minValue]..[maxValue] bounds.
 */
@Composable
internal fun SliderSettingsItem(
    title: String,
    value: Int,
    valueText: String,
    minValue: Int,
    maxValue: Int,
    step: Int,
    onValueChange: (Int) -> Unit,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    showStepper: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = title,
        subtitle = subtitle,
        value = valueText,
        onClick = { showDialog = true },
        onFocused = onFocused,
        enabled = enabled,
        modifier = modifier
    )
    if (showDialog) {
        val presets = valuePresets(minValue, maxValue, step)
        val suffix = valueSuffix(valueText)
        PopupValuePickerDialog(
            title = title,
            presets = presets,
            labels = presets.map { formatPresetValue(it, suffix) },
            selectedValue = value.coerceIn(minValue, maxValue),
            formatSelected = { formatPresetValue(it, suffix) },
            stepUp = { current -> (current + 1).takeIf { it <= maxValue } },
            stepDown = { current -> (current - 1).takeIf { it >= minValue } },
            onAdjust = { newValue -> if (newValue != value) onValueChange(newValue) },
            onPresetSelected = { newValue ->
                if (newValue != value) onValueChange(newValue)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
internal fun SliderSettingsItem(
    title: String,
    values: List<Int>,
    selected: Int,
    valueText: String,
    onValueChange: (Int) -> Unit,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    optionLabels: List<String> = emptyList()
) {
    require(values.isNotEmpty()) { "SliderSettingsItem.values must not be empty" }

    var showDialog by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = title,
        subtitle = subtitle,
        value = valueText,
        onClick = { showDialog = true },
        onFocused = onFocused,
        enabled = enabled,
        modifier = modifier
    )
    if (showDialog) {
        val labels = values.mapIndexed { index, entry ->
            optionLabels.getOrElse(index) { entry.toString() }
        }
        PopupValuePickerDialog(
            title = title,
            presets = values,
            labels = labels,
            selectedValue = selected,
            formatSelected = { pending ->
                labels.getOrElse(values.indexOf(pending)) { pending.toString() }
            },
            // Enumerated lists have no unit steps: -1/+1 walk the list.
            stepUp = { current -> values.getOrNull(values.indexOf(current) + 1) },
            stepDown = { current ->
                val index = values.indexOf(current)
                if (index > 0) values[index - 1] else null
            },
            onAdjust = { newValue -> if (newValue != selected) onValueChange(newValue) },
            onPresetSelected = { newValue ->
                if (newValue != selected) onValueChange(newValue)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

/** Preset stops for a range: 5-unit gaps (or the site's larger step), every
 *  unit on tiny ranges, always including both bounds. */
private fun valuePresets(minValue: Int, maxValue: Int, step: Int): List<Int> {
    if (maxValue <= minValue) return listOf(minValue)
    val gap = when {
        maxValue - minValue <= 15 -> 1
        step <= 5 -> 5
        else -> step
    }
    val presets = mutableListOf<Int>()
    var current = minValue
    while (current < maxValue) {
        presets += current
        current += gap
    }
    presets += maxValue
    return presets.distinct()
}

/** Unit suffix ("s", "%", " MB"...) recovered from the row's value text so
 *  popup labels match the row formatting. Long/localized texts give up and
 *  fall back to plain numbers. */
private fun valueSuffix(valueText: String): String {
    val suffix = valueText.filter { !it.isDigit() && it != '.' && it != ',' && it != '-' }.trim()
    if (suffix.isBlank() || suffix.length > 6) return ""
    return if (valueText.contains(" $suffix")) " $suffix" else suffix
}

private fun formatPresetValue(value: Int, suffix: String): String =
    if (suffix.isEmpty()) value.toString() else "$value$suffix"

@Composable
private fun PopupValuePickerDialog(
    title: String,
    presets: List<Int>,
    labels: List<String>,
    selectedValue: Int,
    formatSelected: (Int) -> String,
    stepUp: (Int) -> Int?,
    stepDown: (Int) -> Int?,
    onAdjust: (Int) -> Unit,
    onPresetSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var pending by remember { mutableIntStateOf(selectedValue) }
    val focusRequester = remember { FocusRequester() }
    val focusedIndex = presets.indexOf(selectedValue).let { index ->
        if (index >= 0) {
            index
        } else {
            val above = presets.indexOfFirst { it > selectedValue }
            if (above >= 0) above else presets.lastIndex
        }
    }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = focusedIndex)

    LaunchedEffect(focusedIndex) {
        focusRequester.requestFocusAfterFrames()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        width = 420.dp,
        suppressFirstKeyUp = false
    ) {
        // Fixed -1 / +1 fine-tune: nudges the pending value by one unit
        // (or one list entry) and applies it live, dialog stays open.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            PopupAdjustButton(
                label = "-1",
                enabled = stepDown(pending) != null
            ) {
                stepDown(pending)?.let { next ->
                    pending = next
                    onAdjust(next)
                }
            }
            Text(
                text = formatSelected(pending),
                modifier = Modifier.weight(1f),
                color = NuvioTheme.colors.Primary,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            PopupAdjustButton(
                label = "+1",
                enabled = stepUp(pending) != null
            ) {
                stepUp(pending)?.let { next ->
                    pending = next
                    onAdjust(next)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
        ) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
            ) {
                itemsIndexed(
                    items = presets,
                    key = { index, preset -> "$index-$preset" }
                ) { index, preset ->
                    val isSelected = preset == pending
                    Card(
                        onClick = { onPresetSelected(preset) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == focusedIndex) Modifier.focusRequester(focusRequester) else Modifier)
                            .semantics {
                                role = Role.RadioButton
                                this.selected = isSelected
                            },
                        colors = CardDefaults.colors(
                            containerColor = if (isSelected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                        scale = CardDefaults.scale(focusedScale = 1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(NuvioTheme.spacing.lg),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = labels.getOrElse(index) { preset.toString() },
                                modifier = Modifier.weight(1f),
                                color = if (isSelected) NuvioTheme.colors.Primary else NuvioTheme.colors.TextPrimary,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                                Icon(
                                    imageVector = CinemaGlyphs.Tick,
                                    contentDescription = null,
                                    tint = NuvioTheme.colors.Primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopupAdjustButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (focused) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard, shape)
            .border(1.dp, if (focused) NuvioTheme.colors.FocusRing else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary.copy(alpha = 0.4f),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun ColorSettingsItem(
    title: String,
    currentColor: Color,
    showTransparent: Boolean = false,
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }
    val contentAlpha = if (enabled) 1f else 0.4f

    SettingsRowCard(
        focused = isFocused,
        onClick = { if (enabled) onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused()
                }
            },
        colors = settingsRowColors(),
        border = settingsRowBorder(contentAlpha = if (enabled) 1f else 0.3f),
        shape = CardDefaults.shape(shape = settingsRowShape()),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (com.nuvio.tv.ui.theme.LocalCinemaStyle.current) CinemaRowHeight else 62.dp)
                .padding(horizontal = SettingsRowContentInset, vertical = NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = if (com.nuvio.tv.ui.theme.LocalCinemaStyle.current) cinemaRowTextStyle() else MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextPrimary.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))

            if (showTransparent || currentColor.alpha == 0f) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Gray)
                        .border(NuvioTheme.spacing.xxs, NuvioTheme.colors.Border, CircleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(brush = Brush.linearGradient(colors = listOf(Color.White, Color.Gray, Color.White)))
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(currentColor)
                        .border(NuvioTheme.spacing.xxs, NuvioTheme.colors.Border, CircleShape)
                )
            }
        }
    }
}
