package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AudioSettingsState
import com.example.domain.model.EqPreset
import com.example.ui.theme.AnatolianAmber
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun EqualizerPanel(
    audioState: AudioSettingsState,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceElevated.copy(alpha = 0.92f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Hi-Fi Ekolayzır & DSP",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Gerçek donanım/DSP ses motoru",
                        style = MaterialTheme.typography.labelMedium,
                        color = SpotifyEmerald
                    )
                }
                Switch(
                    checked = audioState.eqEnabled,
                    onCheckedChange = onToggleEq,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BackgroundObsidian,
                        checkedTrackColor = SpotifyEmerald
                    ),
                    modifier = Modifier.testTag("eq_enable_switch")
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(EqPreset.entries) { preset ->
                    FilterChip(
                        selected = audioState.activePreset == preset && audioState.eqEnabled,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.displayName, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SpotifyEmerald,
                            selectedLabelColor = BackgroundObsidian,
                            containerColor = BackgroundObsidian.copy(alpha = 0.6f),
                            labelColor = Color.White
                        ),
                        border = null,
                        shape = CircleShape
                    )
                }
            }

            // 5-band Equalizer sliders
            audioState.bandLevelsMb.forEachIndexed { idx, levelMb ->
                val hz = audioState.bandFrequenciesHz.getOrElse(idx) { 1000 }
                val hzLabel = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                val dbText = "%+.1f dB".format(levelMb / 100f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = hzLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        modifier = Modifier.weight(0.22f)
                    )
                    Slider(
                        value = levelMb.toFloat(),
                        onValueChange = { onBandChange(idx, it.toInt()) },
                        valueRange = -1200f..1200f,
                        enabled = audioState.eqEnabled,
                        colors = SliderDefaults.colors(
                            thumbColor = SpotifyEmerald,
                            activeTrackColor = SpotifyEmerald,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                        ),
                        modifier = Modifier.weight(0.58f)
                    )
                    Text(
                        text = dbText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.weight(0.20f)
                    )
                }
            }

            // Bass Boost & Loudness Enhancer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Bas Gücü",
                    style = MaterialTheme.typography.labelMedium,
                    color = AnatolianAmber,
                    modifier = Modifier.weight(0.24f)
                )
                Slider(
                    value = audioState.bassBoostStrength.toFloat(),
                    onValueChange = { onBassBoostChange(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = audioState.eqEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = AnatolianAmber,
                        activeTrackColor = AnatolianAmber,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.weight(0.76f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ses Netliği",
                    style = MaterialTheme.typography.labelMedium,
                    color = SpotifyEmerald,
                    modifier = Modifier.weight(0.24f)
                )
                Slider(
                    value = audioState.loudnessGainMb.toFloat(),
                    onValueChange = { onLoudnessChange(it.toInt()) },
                    valueRange = 0f..1500f,
                    enabled = audioState.eqEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = SpotifyEmerald,
                        activeTrackColor = SpotifyEmerald,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.weight(0.76f)
                )
            }
        }
    }
}
