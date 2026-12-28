package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import kotlin.math.abs

/**
 * Shared named size stops for every size setting (font, bars, posters).
 * 100% is "Original" — the size everything ships at — so the current
 * selection everywhere (except posters, which keep their own preset
 * names) is Original until the user changes it.
 */
internal data class NamedSizeStop(val percent: Int, val labelRes: Int)

internal val NamedSizeWidthStops: List<NamedSizeStop> = listOf(
    NamedSizeStop(70, R.string.size_tiny),
    NamedSizeStop(80, R.string.size_extra_small),
    NamedSizeStop(90, R.string.size_small),
    NamedSizeStop(100, R.string.size_original),
    NamedSizeStop(115, R.string.size_medium),
    NamedSizeStop(130, R.string.size_large),
    NamedSizeStop(150, R.string.size_extra_large),
    NamedSizeStop(175, R.string.size_xx_large),
    NamedSizeStop(200, R.string.size_xxx_large)
)

/** Heights stop lower (175%) and step tighter so bars never grow too tall. */
internal val NamedSizeHeightStops: List<NamedSizeStop> = listOf(
    NamedSizeStop(70, R.string.size_tiny),
    NamedSizeStop(80, R.string.size_extra_small),
    NamedSizeStop(90, R.string.size_small),
    NamedSizeStop(100, R.string.size_original),
    NamedSizeStop(115, R.string.size_medium),
    NamedSizeStop(130, R.string.size_large),
    NamedSizeStop(145, R.string.size_extra_large),
    NamedSizeStop(160, R.string.size_xx_large),
    NamedSizeStop(175, R.string.size_xxx_large)
)

internal fun nearestNamedSizeStop(percent: Int, stops: List<NamedSizeStop>): NamedSizeStop =
    stops.minByOrNull { abs(percent - it.percent) }
        ?: stops.firstOrNull { it.percent == 100 }
        ?: stops.last()

/**
 * A settings row that opens the named-size picker (Tiny ... XXX Large).
 * The row value shows the nearest stop name plus its percent, and the
 * dialog lists every stop with its percent trailing.
 */
@Composable
internal fun NamedSizeSettingsRow(
    title: String,
    subtitle: String? = null,
    percent: Int,
    stops: List<NamedSizeStop>,
    onSelectPercent: (Int) -> Unit,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    val selected = nearestNamedSizeStop(percent, stops)
    SettingsActionRow(
        title = title,
        subtitle = subtitle,
        value = "${stringResource(selected.labelRes)} · ${selected.percent}%",
        onClick = { showDialog = true },
        enabled = enabled
    )
    if (showDialog) {
        val options = mutableListOf<SettingsPickerOption<Int>>()
        for (stop in stops) {
            options += SettingsPickerOption(
                stop.percent,
                stringResource(stop.labelRes),
                trailing = "${stop.percent}%"
            )
        }
        SettingsSingleChoiceDialog(
            title = title,
            options = options,
            selectedValue = selected.percent,
            onOptionSelected = { chosen ->
                onSelectPercent(chosen)
                showDialog = false
            },
            onDismiss = { showDialog = false },
            width = 400.dp,
            maxHeight = 340.dp
        )
    }
}
