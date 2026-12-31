package com.neuralkid.tts.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuralkid.tts.data.VoiceParameterRanges
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoicePersonas
import com.neuralkid.tts.data.VoiceProfile
import com.neuralkid.tts.ui.components.PrecisionParameterControl
import com.neuralkid.tts.ui.components.VoicePersonaDropdownRow
import com.neuralkid.tts.ui.components.WaveformVisualizer
import java.util.Locale
import kotlin.math.abs

private val SAMPLE_PROMPTS = listOf(
    "Story" to "Once upon a time, under a silver moon... a curious little owl discovered a secret garden.",
    "Daily" to "Good morning! Remember to grab your umbrella, because there's a gentle breeze outside.",
    "Crisp" to "Peter Piper picked a peck of crisp apples, speaking every syllable bright and clear."
)

data class LabMoodPreset(
    val id: String,
    val label: String,
    val pitchDelta: Float,
    val formantDelta: Float,
    val rateMultiplier: Float,
    val prosodyScale: Float,
    val clarityPct: Float,
    val warmthPct: Float
)

val LAB_MOOD_PRESETS = listOf(
    LabMoodPreset("book_clear", "Book Clear", 0.0f, 0.0f, 0.96f, 1.15f, 52.0f, 22.0f),
    LabMoodPreset("soft_bedtime", "Soft Bedtime", -0.6f, -2.0f, 0.88f, 1.32f, 28.0f, 52.0f),
    LabMoodPreset("bright_crisp", "Bright Crisp", 0.5f, 3.0f, 1.03f, 1.05f, 80.0f, 14.0f),
    LabMoodPreset("deep_warm", "Deep Warm", -1.4f, -6.0f, 0.92f, 1.18f, 36.0f, 68.0f)
)

@Composable
fun VoiceLabScreen(
    allVoices: List<VoiceProfile>,
    baseVoice: VoiceProfile,
    selectedPersona: VoicePersona,
    draft: VoiceProfile,
    compareOriginal: Boolean = false,
    sampleText: String,
    isPlaying: Boolean,
    playingVoiceId: String?,
    amplitudeLevel: Float,
    onSelectBaseVoice: (VoiceProfile) -> Unit,
    onSelectPersona: (VoicePersona) -> Unit,
    onToggleCompareOriginal: (Boolean) -> Unit = {},
    onApplyMood: (LabMoodPreset) -> Unit = {},
    onTextChange: (String) -> Unit,
    onPlayToggle: () -> Unit,
    onPitchChange: (Float) -> Unit,
    onFormantChange: (Float) -> Unit,
    onRateChange: (Float) -> Unit,
    onProsodyChange: (Float) -> Unit,
    onClarityChange: (Float) -> Unit,
    onWarmthChange: (Float) -> Unit,
    onReset: () -> Unit,
    onSaveCustomVoice: (name: String, setAsDefault: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    val isLabPlaying = isPlaying && playingVoiceId == "lab_preview_active"

    val isModified = abs(draft.pitchSemitones - baseVoice.pitchSemitones) > 0.01f ||
        abs(draft.formantShiftPct - baseVoice.formantShiftPct) > 0.1f ||
        abs(draft.speechRate - baseVoice.speechRate) > 0.005f ||
        abs(draft.prosodyScale - baseVoice.prosodyScale) > 0.005f ||
        abs(draft.clarityPct - baseVoice.clarityPct) > 0.1f ||
        abs(draft.warmthPct - baseVoice.warmthPct) > 0.1f

    val activeProfile = if (compareOriginal) baseVoice else draft
    val effectivePitch = activeProfile.pitchSemitones +
        (if (selectedPersona.isDefault) 0.0f else selectedPersona.pitchOffsetSemitones)
    val effectiveRate = activeProfile.speechRate *
        (if (selectedPersona.isDefault) 1.0f else selectedPersona.rateMultiplier)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Side-by-side Voice & Persona / Tone dropdowns
        VoicePersonaDropdownRow(
            voices = allVoices,
            selectedVoice = baseVoice,
            personas = VoicePersonas.ALL,
            selectedPersona = selectedPersona,
            onVoiceSelected = onSelectBaseVoice,
            onPersonaSelected = onSelectPersona
        )

        if (baseVoice.isProtectedOriginal) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFE0F2FE),
                border = BorderStroke(1.dp, Color(0xFF7DD3FC)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Voice 7 (${baseVoice.name}) is kept untouched in its original crystal-clear baseline. Slider tweaks stay temporary until saved as a new custom voice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF0C4A6E),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Active DSP Readout & A/B Compare Strip
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Effective Output",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "85 Hz HP · 7.6 kHz LP · RMS Expander",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = String.format(
                        Locale.US,
                        "%+.1f st pitch  ·  %.2fx speed  ·  %+.0f%% formant  ·  %.0f%% clarity  ·  %.0f%% warmth",
                        effectivePitch,
                        effectiveRate,
                        activeProfile.formantShiftPct,
                        activeProfile.clarityPct,
                        activeProfile.warmthPct
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "A/B:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FilterChip(
                        selected = !compareOriginal,
                        onClick = { onToggleCompareOriginal(false) },
                        label = { Text(if (isModified) "Tuned Draft*" else "Tuned Draft") }
                    )
                    FilterChip(
                        selected = compareOriginal,
                        onClick = { onToggleCompareOriginal(true) },
                        label = { Text("Original Base") }
                    )
                }
            }
        }

        // Live preview card with text box + waveform + Preview Voice button
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = sampleText,
                    onValueChange = onTextChange,
                    label = { Text("Live Test Phrase") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SAMPLE_PROMPTS.forEach { (label, phrase) ->
                        AssistChip(
                            onClick = { onTextChange(phrase) },
                            label = { Text(label) }
                        )
                    }
                }

                WaveformVisualizer(
                    isPlaying = isLabPlaying,
                    amplitude = amplitudeLevel
                )

                Button(
                    onClick = onPlayToggle,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (isLabPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        when {
                            isLabPlaying -> "Stop Audio Preview"
                            compareOriginal -> "Preview Original Base (${baseVoice.name} · ${selectedPersona.name})"
                            else -> "Preview Tuned (${baseVoice.name} · ${selectedPersona.name})"
                        }
                    )
                }
            }
        }

        // Quick Tuning Mood Presets
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Quick Listening Moods (applies to draft only)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LAB_MOOD_PRESETS.forEach { mood ->
                    AssistChip(
                        onClick = {
                            onToggleCompareOriginal(false)
                            onApplyMood(mood)
                        },
                        label = { Text(mood.label) }
                    )
                }
            }
        }

        // Precision parameter sliders + synced numeric inputs
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Real-Time Native C++17 DSP Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (isModified) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = "Modified",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                PrecisionParameterControl(
                    label = "Pitch Shift",
                    subtitle = "Fine pitch adjustment (paired with matched formant & short-overlap WSOLA)",
                    value = draft.pitchSemitones,
                    valueRange = VoiceParameterRanges.PITCH_MIN..VoiceParameterRanges.PITCH_MAX,
                    unit = "st",
                    decimalPlaces = 1,
                    showPlusSign = true,
                    onValueChange = onPitchChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PrecisionParameterControl(
                    label = "Formant / Vocal Tract Age",
                    subtitle = "Positive values shorten vocal tract (younger/brighter timbre)",
                    value = draft.formantShiftPct,
                    valueRange = VoiceParameterRanges.FORMANT_MIN..VoiceParameterRanges.FORMANT_MAX,
                    unit = "%",
                    decimalPlaces = 0,
                    showPlusSign = true,
                    onValueChange = onFormantChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PrecisionParameterControl(
                    label = "Speech Rate / Tempo",
                    subtitle = "Pitch-preserving WSOLA time-stretch speed",
                    value = draft.speechRate,
                    valueRange = VoiceParameterRanges.RATE_MIN..VoiceParameterRanges.RATE_MAX,
                    unit = "x",
                    decimalPlaces = 2,
                    onValueChange = onRateChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PrecisionParameterControl(
                    label = "Prosody / Breath Pause",
                    subtitle = "Clause and sentence pause scaling for natural cadence",
                    value = draft.prosodyScale,
                    valueRange = VoiceParameterRanges.PROSODY_MIN..VoiceParameterRanges.PROSODY_MAX,
                    unit = "x",
                    decimalPlaces = 2,
                    onValueChange = onProsodyChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PrecisionParameterControl(
                    label = "Crystal Clarity",
                    subtitle = "2.8 kHz presence (+0..+2.8 dB) + gentle 5.0 kHz shelf (+0..+1.8 dB)",
                    value = draft.clarityPct,
                    valueRange = VoiceParameterRanges.CLARITY_MIN..VoiceParameterRanges.CLARITY_MAX,
                    unit = "%",
                    decimalPlaces = 0,
                    onValueChange = onClarityChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PrecisionParameterControl(
                    label = "Warmth / Breathiness",
                    subtitle = "Gentle 220 Hz body (+0..+2.4 dB) + anti-boxy 400 Hz dip",
                    value = draft.warmthPct,
                    valueRange = VoiceParameterRanges.WARMTH_MIN..VoiceParameterRanges.WARMTH_MAX,
                    unit = "%",
                    decimalPlaces = 0,
                    onValueChange = onWarmthChange
                )
            }
        }

        // Save / Reset actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onReset,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reset")
            }

            Button(
                onClick = { showSaveDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.4f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save as New Voice")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showSaveDialog) {
        SaveCustomVoiceDialog(
            suggestedName = "${baseVoice.name} Custom",
            onDismiss = { showSaveDialog = false },
            onSave = { name, setAsDefault ->
                showSaveDialog = false
                onSaveCustomVoice(name, setAsDefault)
            }
        )
    }
}

@Composable
private fun SaveCustomVoiceDialog(
    suggestedName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, setAsDefault: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(suggestedName) }
    var setAsDefault by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Custom Voice Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Saves your current 6 DSP parameters as a reusable offline voice preset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Voice Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = setAsDefault,
                        onCheckedChange = { setAsDefault = it }
                    )
                    Text(
                        text = "Set as system default voice right away",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim().ifEmpty { suggestedName }, setAsDefault) }
            ) {
                Text("Save Voice")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
