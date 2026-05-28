package app.reader.feature.reader.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
        Slider(
            value = brightness.coerceIn(0.05f, 1f),
            onValueChange = onBrightnessChange,
            enabled = brightnessOverrideEnabled,
            valueRange = 0.05f..1f,
            colors = SliderDefaults.colors(
                thumbColor = contentColor,
                activeTrackColor = contentColor,
                inactiveTrackColor = contentColor.copy(alpha = 0.28f),
                disabledThumbColor = contentColor.copy(alpha = 0.5f),
                disabledActiveTrackColor = contentColor.copy(alpha = 0.22f),
                disabledInactiveTrackColor = contentColor.copy(alpha = 0.12f),
            ),
        )
    }
}
