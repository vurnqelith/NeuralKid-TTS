package com.neuralkid.tts.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Reusable precision DSP & audio parameter control featuring:
 * - Clear parameter label, description, and unit
 * - Smooth Material 3 Slider
 * - Clickable numeric OutlinedTextField synced two-way with the slider
 *   with live range validation feedback (and safe clamping on Done / focus loss)
 */
@Composable
fun PrecisionParameterControl(
    label: String,
    subtitle: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    decimalPlaces: Int = 1,
    showPlusSign: Boolean = false,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }

    fun formatValue(v: Float): String {
        val rounded = if (decimalPlaces == 0) {
            v.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.${decimalPlaces}f", v)
        }
        return if (showPlusSign && v > 0f && !rounded.startsWith("+") && !rounded.startsWith("-")) {
            "+$rounded"
        } else {
            rounded
        }
    }

    var textValue by remember { mutableStateOf(formatValue(value)) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val rangeHint = remember(valueRange, unit, decimalPlaces, showPlusSign) {
        "Valid range: ${formatValue(valueRange.start)}$unit to ${formatValue(valueRange.endInclusive)}$unit"
    }

    // Keep text synchronized with external slider changes whenever field isn't actively edited
    LaunchedEffect(value, isFocused) {
        if (!isFocused) {
            textValue = formatValue(value)
            validationError = null
        }
    }

    fun validateInput(raw: String): String? {
        val trimmed = raw.trim().replace(',', '.')
        if (trimmed.isEmpty() || trimmed == "-" || trimmed == "+" || trimmed == "." || trimmed == "-." || trimmed == "+.") {
            return rangeHint
        }
        val parsed = trimmed.removePrefix("+").toFloatOrNull()
        if (parsed == null || !parsed.isFinite()) {
            return "Enter a valid number ($rangeHint)"
        }
        if (parsed < valueRange.start || parsed > valueRange.endInclusive) {
            return "Out of range — $rangeHint (clamps on Done)"
        }
        return null
    }

    fun commitText() {
        val sanitized = textValue.trim().replace(',', '.').removePrefix("+")
        val parsed = sanitized.toFloatOrNull()
        val finalVal = if (parsed != null && parsed.isFinite()) {
            parsed.coerceIn(valueRange.start, valueRange.endInclusive)
        } else {
            value
        }
        onValueChange(finalVal)
        textValue = formatValue(finalVal)
        validationError = null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            OutlinedTextField(
                value = textValue,
                enabled = enabled,
                isError = validationError != null,
                onValueChange = { incoming ->
                    val normalized = incoming.replace(',', '.')
                    // Allow digits, decimal dot, leading minus/plus while editing
                    if (normalized.length <= 8 && normalized.matches(Regex("^[+-]?\\d*\\.?\\d*$"))) {
                        textValue = normalized
                        validationError = validateInput(normalized)
                        val liveParsed = normalized.trim().removePrefix("+").toFloatOrNull()
                        if (liveParsed != null && liveParsed.isFinite() && liveParsed in valueRange) {
                            onValueChange(liveParsed)
                        }
                    }
                },
                modifier = Modifier
                    .width(118.dp)
                    .onFocusChanged { focusState ->
                        val wasFocused = isFocused
                        isFocused = focusState.isFocused
                        if (wasFocused && !focusState.isFocused) {
                            commitText()
                        }
                    },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End
                ),
                suffix = if (unit.isNotEmpty()) {
                    {
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (validationError != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (valueRange.start < 0f) KeyboardType.Text else KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        commitText()
                        focusManager.clearFocus()
                    }
                )
            )
        }

        if (validationError != null) {
            Text(
                text = validationError.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = { v ->
                onValueChange(v)
                textValue = formatValue(v)
                validationError = null
            },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${formatValue(valueRange.start)}$unit",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${formatValue(valueRange.endInclusive)}$unit",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
