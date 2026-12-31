package com.neuralkid.tts.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuralkid.tts.data.VoiceModelSource
import com.neuralkid.tts.data.VoiceProfile
import com.neuralkid.tts.ui.MainViewModel
import java.util.Locale

@Composable
fun ImportVoiceScreen(
    allVoices: List<VoiceProfile>,
    defaultVoiceId: String,
    importState: MainViewModel.ImportUiState,
    onImportZip: (Uri) -> Unit,
    onImportIndividual: (onnxUri: Uri, tokensUri: Uri, lexiconUri: Uri?, displayName: String?) -> Unit,
    onSetDefault: (VoiceProfile) -> Unit,
    onPreviewVoice: (VoiceProfile) -> Unit,
    onDeleteVoice: (VoiceProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var selectedOnnxUri by remember { mutableStateOf<Uri?>(null) }
    var selectedTokensUri by remember { mutableStateOf<Uri?>(null) }
    var selectedLexiconUri by remember { mutableStateOf<Uri?>(null) }
    var customDisplayName by remember { mutableStateOf("") }

    fun displayFileName(uri: Uri?): String? {
        if (uri == null) return null
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportZip(uri)
    }

    val onnxPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) selectedOnnxUri = uri
    }

    val tokensPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) selectedTokensUri = uri
    }

    val lexiconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) selectedLexiconUri = uri
    }

    val importedModels = allVoices.filter { it.modelSource == VoiceModelSource.IMPORTED_CUSTOM }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Option 1: ZIP Archive Import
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Import .ZIP Voice Package",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Recommended. Select a .zip containing your Sherpa-ONNX VITS model (.onnx), tokens.txt, and optional espeak-ng-data/ folder or lexicon.txt. Archives are validated safely offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    enabled = importState !is MainViewModel.ImportUiState.Importing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose .ZIP Package")
                }
            }
        }

        // Option 2: Individual .onnx + tokens.txt Import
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.TextSnippet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Import Individual Files",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Pick an .onnx voice file and matching tokens.txt (plus optional lexicon.txt for non-espeak VITS models).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = customDisplayName,
                    onValueChange = { customDisplayName = it },
                    label = { Text("Display Name (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                FilePickerRow(
                    label = "Model File (.onnx) *",
                    selectedName = displayFileName(selectedOnnxUri),
                    onPick = { onnxPicker.launch(arrayOf("*/*")) }
                )

                FilePickerRow(
                    label = "Tokens File (tokens.txt) *",
                    selectedName = displayFileName(selectedTokensUri),
                    onPick = { tokensPicker.launch(arrayOf("text/plain", "*/*")) }
                )

                FilePickerRow(
                    label = "Lexicon (optional lexicon.txt)",
                    selectedName = displayFileName(selectedLexiconUri),
                    onPick = { lexiconPicker.launch(arrayOf("text/plain", "*/*")) }
                )

                Button(
                    onClick = {
                        val onnx = selectedOnnxUri
                        val tokens = selectedTokensUri
                        if (onnx != null && tokens != null) {
                            onImportIndividual(
                                onnx,
                                tokens,
                                selectedLexiconUri,
                                customDisplayName.trim().ifEmpty { null }
                            )
                            selectedOnnxUri = null
                            selectedTokensUri = null
                            selectedLexiconUri = null
                            customDisplayName = ""
                        }
                    },
                    enabled = selectedOnnxUri != null && selectedTokensUri != null &&
                        importState !is MainViewModel.ImportUiState.Importing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Validate & Import Voice")
                }
            }
        }

        // Import status feedback card
        when (importState) {
            is MainViewModel.ImportUiState.Importing -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(importState.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is MainViewModel.ImportUiState.Success -> {
                val res = importState.result
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFF6EE7B7)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF047857))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Imported '${res.voiceProfile.name}'",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF065F46)
                            )
                        }
                        val sizeMb = String.format(Locale.US, "%.1f", res.sizeBytes / (1024.0 * 1024.0))
                        Text(
                            text = "Model: ${res.modelFileName} ($sizeMb MB) · espeak-ng-data: ${if (res.hasEspeakData) "Yes" else "No"} · lexicon: ${if (res.hasLexicon) "Yes" else "No"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF064E3B)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSetDefault(res.voiceProfile) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Set as Default")
                            }
                            OutlinedButton(
                                onClick = { onPreviewVoice(res.voiceProfile) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Preview")
                            }
                        }
                    }
                }
            }
            is MainViewModel.ImportUiState.Error -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFEF2F2),
                    border = BorderStroke(1.dp, Color(0xFFFCA5A5)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color(0xFFB91C1C))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = importState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF7F1D1D)
                        )
                    }
                }
            }
            MainViewModel.ImportUiState.Idle -> Unit
        }

        // Imported models list
        if (importedModels.isNotEmpty()) {
            Text(
                text = "Installed Custom Models (${importedModels.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            importedModels.forEach { profile ->
                val isDefault = profile.id == defaultVoiceId
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        if (isDefault) 2.dp else 1.dp,
                        if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = profile.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isDefault) {
                            OutlinedButton(
                                onClick = { onSetDefault(profile) },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Use")
                            }
                        }
                        IconButton(onClick = { onDeleteVoice(profile) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${profile.name}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun FilePickerRow(
    label: String,
    selectedName: String?,
    onPick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = selectedName ?: "Not selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selectedName != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onPick,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(if (selectedName != null) "Change" else "Browse")
            }
        }
    }
}
