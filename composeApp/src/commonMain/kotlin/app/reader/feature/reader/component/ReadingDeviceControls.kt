package app.reader.feature.reader.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun ReadingDeviceControls(
    keepScreenOn: Boolean,
    brightnessOverrideEnabled: Boolean,
    brightness: Float,
    contentColor: Color,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onBrightnessOverrideEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (compact) {
        CompactReadingDeviceControls(
            keepScreenOn = keepScreenOn,
            brightnessOverrideEnabled = brightnessOverrideEnabled,
            brightness = brightness,
            contentColor = contentColor,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onBrightnessOverrideEnabledChange = onBrightnessOverrideEnabledChange,
            onBrightnessChange = onBrightnessChange,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "屏幕常亮",
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = keepScreenOn,
                onCheckedChange = onKeepScreenOnChange,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "自定义亮度",
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = brightnessOverrideEnabled,
                onCheckedChange = onBrightnessOverrideEnabledChange,
            )
        }
        BrightnessSliderRow(
            brightness = brightness,
            brightnessOverrideEnabled = brightnessOverrideEnabled,
            contentColor = contentColor,
            onBrightnessChange = onBrightnessChange,
        )
    }
}

@Composable
private fun CompactReadingDeviceControls(
    keepScreenOn: Boolean,
    brightnessOverrideEnabled: Boolean,
    brightness: Float,
    contentColor: Color,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onBrightnessOverrideEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CompactSwitch(
            label = "常亮",
            checked = keepScreenOn,
            contentColor = contentColor,
            onCheckedChange = onKeepScreenOnChange,
        )
        CompactSwitch(
            label = "亮度",
            checked = brightnessOverrideEnabled,
            contentColor = contentColor,
            onCheckedChange = onBrightnessOverrideEnabledChange,
        )
        BrightnessSliderRow(
            brightness = brightness,
            brightnessOverrideEnabled = brightnessOverrideEnabled,
            contentColor = contentColor,
            onBrightnessChange = onBrightnessChange,
            modifier = Modifier.weight(1f),
            showLabel = false,
        )
    }
}

@Composable
private fun CompactSwitch(
    label: String,
    checked: Boolean,
    contentColor: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor.copy(alpha = 0.86f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun BrightnessSliderRow(
    brightness: Float,
    brightnessOverrideEnabled: Boolean,
    contentColor: Color,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    val percent = (brightness.coerceIn(0.05f, 1f) * 100).roundToInt()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showLabel) {
            Text(
                text = "亮度",
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = if (brightnessOverrideEnabled) 0.86f else 0.46f),
            )
        }
        CompactReaderSlider(
            value = brightness.coerceIn(0.05f, 1f),
            onValueChange = onBrightnessChange,
            enabled = brightnessOverrideEnabled,
            valueRange = 0.05f..1f,
            activeColor = contentColor,
            inactiveColor = contentColor.copy(alpha = 0.28f),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelSmall,
            color = contentColor.copy(alpha = if (brightnessOverrideEnabled) 0.86f else 0.46f),
        )
    }
}
