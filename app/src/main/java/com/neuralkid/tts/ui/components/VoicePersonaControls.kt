package com.neuralkid.tts.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoiceProfile

/**
 * Side-by-side Voice & Persona / Tone dropdown selector matching Material 3 styling.
 * Supports all 7 Voices × 7 Personas (49+ combinations with custom voices) without
 * resetting the user's typed text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePersonaDropdownRow(
    voices: List<VoiceProfile>,
    selectedVoice: VoiceProfile,
    personas: List<VoicePersona>,
    selectedPersona: VoicePersona,
    onVoiceSelected: (VoiceProfile) -> Unit,
    onPersonaSelected: (VoicePersona) -> Unit,
    modifier: Modifier = Modifier
) {
    var voiceExpanded by remember { mutableStateOf(false) }
    var personaExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Voice Dropdown (7 distinct voices + custom)
        ExposedDropdownMenuBox(
            expanded = voiceExpanded,
            onExpandedChange = { voiceExpanded = it },
            modifier = Modifier.weight(1f)
        ) {
            OutlinedTextField(
                value = selectedVoice.name,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text("Voice", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    val tag = if (selectedVoice.isProtectedOriginal) {
                        "${selectedVoice.localeTag} · Original"
                    } else {
                        selectedVoice.localeTag
                    }
                    Text(
                        text = tag,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = voiceExpanded) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = voiceExpanded,
                onDismissRequest = { voiceExpanded = false }
            ) {
                voices.forEachIndexed { index, voice ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}. ${voice.name}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (voice.id == selectedVoice.id) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = if (voice.isProtectedOriginal) "ORIGINAL" else voice.localeTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = voice.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        onClick = {
                            voiceExpanded = false
                            onVoiceSelected(voice)
                        }
                    )
                }
            }
        }

        // Persona / Tone Dropdown (All 7 Personas available for every voice)
        ExposedDropdownMenuBox(
            expanded = personaExpanded,
            onExpandedChange = { personaExpanded = it },
            modifier = Modifier.weight(1f)
        ) {
            OutlinedTextField(
                value = selectedPersona.name,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text("Persona / Tone", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    Text(
                        text = selectedPersona.shortSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = personaExpanded) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = personaExpanded,
                onDismissRequest = { personaExpanded = false }
            ) {
                personas.forEachIndexed { index, persona ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = "${index + 1}. ${persona.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (persona.id == selectedPersona.id) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = persona.shortSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        onClick = {
                            personaExpanded = false
                            onPersonaSelected(persona)
                        }
                    )
                }
            }
        }
    }
}
