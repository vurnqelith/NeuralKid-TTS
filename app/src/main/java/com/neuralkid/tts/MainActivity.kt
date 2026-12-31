package com.neuralkid.tts

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.neuralkid.tts.ui.MainViewModel
import com.neuralkid.tts.ui.screens.AmbientAudioScreen
import com.neuralkid.tts.ui.screens.ImportVoiceScreen
import com.neuralkid.tts.ui.screens.VoiceLabScreen
import com.neuralkid.tts.ui.screens.VoicesTabScreen
import com.neuralkid.tts.ui.theme.NeuralKidTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    VOICES("Voices", Icons.Rounded.RecordVoiceOver),
    LAB("Voice Lab", Icons.Rounded.Tune),
    AMBIENCE("Ambience", Icons.Rounded.LibraryMusic),
    IMPORT("Import", Icons.Rounded.FileUpload)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NeuralKidTheme {
                NeuralKidAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NeuralKidAppRoot(
    viewModel: MainViewModel = viewModel()
) {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val allVoices by viewModel.allVoices.collectAsStateWithLifecycle()
    val selectedVoice by viewModel.selectedVoice.collectAsStateWithLifecycle()
    val selectedPersona by viewModel.selectedPersona.collectAsStateWithLifecycle()
    val previewText by viewModel.previewText.collectAsStateWithLifecycle()
    val defaultVoiceId by viewModel.defaultVoiceId.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val playingVoiceId by viewModel.playingVoiceId.collectAsStateWithLifecycle()
    val amplitudeLevel by viewModel.amplitudeLevel.collectAsStateWithLifecycle()
    val baseModelInstalled by viewModel.baseModelInstalled.collectAsStateWithLifecycle()
    val labBaseVoice by viewModel.labBaseVoice.collectAsStateWithLifecycle()
    val labDraft by viewModel.labDraft.collectAsStateWithLifecycle()
    val labCompareOriginal by viewModel.labCompareOriginal.collectAsStateWithLifecycle()
    val labText by viewModel.labText.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()

    val ambientTracks by viewModel.ambientTracks.collectAsStateWithLifecycle()
    val ambientSettings by viewModel.ambientSettings.collectAsStateWithLifecycle()
    val ambientIsPlaying by viewModel.ambientIsPlaying.collectAsStateWithLifecycle()
    val ambientImporting by viewModel.ambientImporting.collectAsStateWithLifecycle()
    val ambientPositionMs by viewModel.ambientPositionMs.collectAsStateWithLifecycle()
    val ambientDurationMs by viewModel.ambientDurationMs.collectAsStateWithLifecycle()
    val ambientSleepRemainingSec by viewModel.ambientSleepRemainingSec.collectAsStateWithLifecycle()
    val ambientSleepTotalMin by viewModel.ambientSleepTotalMin.collectAsStateWithLifecycle()
    val ambientLastError by viewModel.ambientLastError.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshModelStatus()
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "NeuralKid TTS",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "100% Offline",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (AppTab.entries[selectedTabIndex]) {
            AppTab.VOICES -> {
                VoicesTabScreen(
                    voices = allVoices,
                    selectedVoice = selectedVoice,
                    selectedPersona = selectedPersona,
                    previewText = previewText,
                    defaultVoiceId = defaultVoiceId,
                    isPlaying = isPlaying,
                    playingVoiceId = playingVoiceId,
                    amplitudeLevel = amplitudeLevel,
                    baseModelInstalled = baseModelInstalled,
                    onSelectVoice = viewModel::selectVoice,
                    onSelectPersona = viewModel::selectPersona,
                    onPreviewTextChange = viewModel::updatePreviewText,
                    onPreviewComboToggle = viewModel::previewSelectedCombo,
                    onSetDefault = viewModel::setDefaultVoice,
                    onPreviewToggle = { viewModel.previewVoice(it) },
                    onOpenInLab = { profile ->
                        viewModel.loadVoiceIntoLab(profile)
                        selectedTabIndex = AppTab.LAB.ordinal
                    },
                    onDeleteCustomVoice = viewModel::deleteCustomVoice,
                    modifier = contentModifier
                )
            }
            AppTab.LAB -> {
                VoiceLabScreen(
                    allVoices = allVoices,
                    baseVoice = labBaseVoice,
                    selectedPersona = selectedPersona,
                    draft = labDraft,
                    compareOriginal = labCompareOriginal,
                    sampleText = labText,
                    isPlaying = isPlaying,
                    playingVoiceId = playingVoiceId,
                    amplitudeLevel = amplitudeLevel,
                    onSelectBaseVoice = viewModel::loadVoiceIntoLab,
                    onSelectPersona = viewModel::selectPersona,
                    onToggleCompareOriginal = viewModel::setLabCompareOriginal,
                    onApplyMood = viewModel::applyLabMood,
                    onTextChange = viewModel::updateLabText,
                    onPlayToggle = viewModel::previewLabDraft,
                    onPitchChange = viewModel::updateLabPitch,
                    onFormantChange = viewModel::updateLabFormant,
                    onRateChange = viewModel::updateLabRate,
                    onProsodyChange = viewModel::updateLabProsody,
                    onClarityChange = viewModel::updateLabClarity,
                    onWarmthChange = viewModel::updateLabWarmth,
                    onReset = viewModel::resetLabToBase,
                    onSaveCustomVoice = viewModel::saveLabAsCustomVoice,
                    modifier = contentModifier
                )
            }
            AppTab.AMBIENCE -> {
                AmbientAudioScreen(
                    tracks = ambientTracks,
                    settings = ambientSettings,
                    isPlaying = ambientIsPlaying,
                    isImporting = ambientImporting,
                    positionMs = ambientPositionMs,
                    durationMs = ambientDurationMs,
                    sleepRemainingSec = ambientSleepRemainingSec,
                    sleepTotalMin = ambientSleepTotalMin,
                    lastError = ambientLastError,
                    onImportAudio = viewModel::importAmbientAudio,
                    onSelectTrack = viewModel::selectAmbientTrack,
                    onTogglePlayPause = viewModel::toggleAmbientPlay,
                    onStop = viewModel::stopAmbient,
                    onSeekTo = viewModel::seekAmbient,
                    onVolumeChange = viewModel::updateAmbientVolume,
                    onSpeedChange = viewModel::updateAmbientSpeed,
                    onPitchChange = viewModel::updateAmbientPitch,
                    onLoopChange = viewModel::setAmbientLoop,
                    onAutoDuckChange = viewModel::setAmbientAutoDuck,
                    onDuckLevelChange = viewModel::updateAmbientDuckLevel,
                    onPlayInBackgroundChange = viewModel::setAmbientPlayInBackground,
                    onStartSleepTimer = viewModel::startAmbientSleepTimer,
                    onCancelSleepTimer = viewModel::cancelAmbientSleepTimer,
                    onDeleteTrack = viewModel::deleteAmbientTrack,
                    onDismissError = viewModel::dismissAmbientError,
                    modifier = contentModifier
                )
            }
            AppTab.IMPORT -> {
                ImportVoiceScreen(
                    allVoices = allVoices,
                    defaultVoiceId = defaultVoiceId,
                    importState = importState,
                    onImportZip = viewModel::importZipPackage,
                    onImportIndividual = viewModel::importIndividualFiles,
                    onSetDefault = viewModel::setDefaultVoice,
                    onPreviewVoice = { viewModel.previewVoice(it) },
                    onDeleteVoice = viewModel::deleteCustomVoice,
                    modifier = contentModifier
                )
            }
        }
    }
}
