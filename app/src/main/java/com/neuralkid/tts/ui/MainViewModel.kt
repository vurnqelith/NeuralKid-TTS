package com.neuralkid.tts.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.neuralkid.tts.NeuralKidApp
import com.neuralkid.tts.data.BuiltInPresets
import com.neuralkid.tts.data.ModelImporter
import com.neuralkid.tts.data.VoiceParameterRanges
import com.neuralkid.tts.data.VoiceProfile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Shared UI state & actions across Voices, Precision Voice Lab, and Import Voice tabs.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NeuralKidApp
    private val repository = app.voiceRepository
    private val previewPlayer = app.previewPlayer
    private val modelImporter = app.modelImporter
    private val engineManager = app.engineManager

    val allVoices: StateFlow<List<VoiceProfile>> = repository.allVoicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BuiltInPresets.ALL)

    val defaultVoiceId: StateFlow<String> = repository.defaultVoiceIdFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BuiltInPresets.DEFAULT_VOICE_ID)

    val isPlaying: StateFlow<Boolean> = previewPlayer.isPlaying
    val playingVoiceId: StateFlow<String?> = previewPlayer.playingVoiceId
    val amplitudeLevel: StateFlow<Float> = previewPlayer.amplitudeLevel

    private val _baseModelInstalled = MutableStateFlow(engineManager.isBaseModelInstalled())
    val baseModelInstalled: StateFlow<Boolean> = _baseModelInstalled.asStateFlow()

    // Precision Voice Lab draft state
    private val _labBaseVoice = MutableStateFlow(BuiltInPresets.ALL.first())
    val labBaseVoice: StateFlow<VoiceProfile> = _labBaseVoice.asStateFlow()

    private val _labDraft = MutableStateFlow(BuiltInPresets.ALL.first())
    val labDraft: StateFlow<VoiceProfile> = _labDraft.asStateFlow()

    private val _labText = MutableStateFlow(BuiltInPresets.ALL.first().samplePhrase)
    val labText: StateFlow<String> = _labText.asStateFlow()

    // Import tab state
    sealed class ImportUiState {
        data object Idle : ImportUiState()
        data class Importing(val message: String) : ImportUiState()
        data class Success(val result: ModelImporter.ImportResult) : ImportUiState()
        data class Error(val message: String) : ImportUiState()
    }

    private val _importState = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            val initial = repository.getDefaultVoice()
            _labBaseVoice.value = initial
            _labDraft.value = initial
            _labText.value = initial.samplePhrase
        }
    }

    fun refreshModelStatus() {
        _baseModelInstalled.value = engineManager.isBaseModelInstalled()
    }

    fun setDefaultVoice(profile: VoiceProfile) {
        viewModelScope.launch {
            repository.setDefaultVoice(profile.id)
            _snackbarEvents.tryEmit("Default system voice set to ${profile.name}")
        }
    }

    fun previewVoice(profile: VoiceProfile, text: String = profile.samplePhrase) {
        if (previewPlayer.isPlaying.value && previewPlayer.playingVoiceId.value == profile.id) {
            previewPlayer.stop()
            return
        }
        previewPlayer.speakPreview(
            text = text,
            profile = profile,
            onError = { err -> _snackbarEvents.tryEmit(err) }
        )
    }

    fun previewLabDraft() {
        val draft = _labDraft.value.copy(id = "lab_preview_active")
        if (previewPlayer.isPlaying.value && previewPlayer.playingVoiceId.value == "lab_preview_active") {
            previewPlayer.stop()
            return
        }
        val text = _labText.value.trim().ifEmpty { draft.samplePhrase }
        previewPlayer.speakPreview(
            text = text,
            profile = draft,
            onError = { err -> _snackbarEvents.tryEmit(err) }
        )
    }

    fun stopPlayback() {
        previewPlayer.stop()
    }

    fun loadVoiceIntoLab(profile: VoiceProfile) {
        _labBaseVoice.value = profile
        _labDraft.value = profile
        _labText.value = profile.samplePhrase
    }

    fun updateLabText(newText: String) {
        _labText.value = newText
    }

    fun updateLabPitch(value: Float) {
        _labDraft.update {
            it.copy(pitchSemitones = value.coerceIn(VoiceParameterRanges.PITCH_MIN, VoiceParameterRanges.PITCH_MAX))
        }
    }

    fun updateLabFormant(value: Float) {
        _labDraft.update {
            it.copy(formantShiftPct = value.coerceIn(VoiceParameterRanges.FORMANT_MIN, VoiceParameterRanges.FORMANT_MAX))
        }
    }

    fun updateLabRate(value: Float) {
        _labDraft.update {
            it.copy(speechRate = value.coerceIn(VoiceParameterRanges.RATE_MIN, VoiceParameterRanges.RATE_MAX))
        }
    }

    fun updateLabProsody(value: Float) {
        _labDraft.update {
            it.copy(prosodyScale = value.coerceIn(VoiceParameterRanges.PROSODY_MIN, VoiceParameterRanges.PROSODY_MAX))
        }
    }

    fun updateLabClarity(value: Float) {
        _labDraft.update {
            it.copy(clarityPct = value.coerceIn(VoiceParameterRanges.CLARITY_MIN, VoiceParameterRanges.CLARITY_MAX))
        }
    }

    fun updateLabWarmth(value: Float) {
        _labDraft.update {
            it.copy(warmthPct = value.coerceIn(VoiceParameterRanges.WARMTH_MIN, VoiceParameterRanges.WARMTH_MAX))
        }
    }

    fun resetLabToBase() {
        _labDraft.value = _labBaseVoice.value
        _snackbarEvents.tryEmit("Reset sliders to ${_labBaseVoice.value.name}")
    }

    fun saveLabAsCustomVoice(name: String, setAsDefault: Boolean) {
        viewModelScope.launch {
            val saved = repository.saveCustomPreset(name, _labDraft.value)
            if (setAsDefault) {
                repository.setDefaultVoice(saved.id)
            }
            _labBaseVoice.value = saved
            _labDraft.value = saved
            _snackbarEvents.tryEmit(
                if (setAsDefault) "Saved '${saved.name}' and set as default"
                else "Saved '${saved.name}' to your voices"
            )
        }
    }

    fun deleteCustomVoice(profile: VoiceProfile) {
        viewModelScope.launch {
            if (previewPlayer.playingVoiceId.value == profile.id) {
                previewPlayer.stop()
            }
            repository.deleteCustomVoice(profile.id)
            _snackbarEvents.tryEmit("Removed '${profile.name}'")
        }
    }

    fun importZipPackage(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState.Importing("Extracting and validating ZIP voice package…")
            modelImporter.importZip(uri).fold(
                onSuccess = { result ->
                    repository.registerImportedVoice(result.voiceProfile, setAsDefault = false)
                    _importState.value = ImportUiState.Success(result)
                    _snackbarEvents.tryEmit("Imported '${result.voiceProfile.name}' successfully!")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to import ZIP voice package."
                    _importState.value = ImportUiState.Error(msg)
                    _snackbarEvents.tryEmit(msg)
                }
            )
        }
    }

    fun importIndividualFiles(
        onnxUri: Uri,
        tokensUri: Uri,
        lexiconUri: Uri?,
        customName: String?
    ) {
        viewModelScope.launch {
            _importState.value = ImportUiState.Importing("Copying and validating ONNX voice files…")
            modelImporter.importIndividualFiles(
                onnxUri = onnxUri,
                tokensUri = tokensUri,
                lexiconUri = lexiconUri,
                displayName = customName
            ).fold(
                onSuccess = { result ->
                    repository.registerImportedVoice(result.voiceProfile, setAsDefault = false)
                    _importState.value = ImportUiState.Success(result)
                    _snackbarEvents.tryEmit("Imported '${result.voiceProfile.name}' successfully!")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to import individual voice files."
                    _importState.value = ImportUiState.Error(msg)
                    _snackbarEvents.tryEmit(msg)
                }
            )
        }
    }

    fun clearImportStatus() {
        _importState.value = ImportUiState.Idle
    }

    override fun onCleared() {
        previewPlayer.stop()
        super.onCleared()
    }
}
