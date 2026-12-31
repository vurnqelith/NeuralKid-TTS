package com.neuralkid.tts.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.neuralkid.tts.NeuralKidApp
import com.neuralkid.tts.data.BuiltInPresets
import com.neuralkid.tts.data.ModelImporter
import com.neuralkid.tts.data.VoiceParameterRanges
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoicePersonas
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
 *
 * Switching any of the 7 Voices × 7 Personas (49 combinations) never resets user-typed text.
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

    val defaultPersonaId: StateFlow<String> = repository.defaultPersonaIdFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VoicePersona.DEFAULT_ID)

    val isPlaying: StateFlow<Boolean> = previewPlayer.isPlaying
    val playingVoiceId: StateFlow<String?> = previewPlayer.playingVoiceId
    val amplitudeLevel: StateFlow<Float> = previewPlayer.amplitudeLevel

    private val _baseModelInstalled = MutableStateFlow(engineManager.isBaseModelInstalled())
    val baseModelInstalled: StateFlow<Boolean> = _baseModelInstalled.asStateFlow()

    // Shared Voice & Persona Studio state (persists text across all 49 combinations!)
    private val _selectedVoice = MutableStateFlow(BuiltInPresets.ALL.first())
    val selectedVoice: StateFlow<VoiceProfile> = _selectedVoice.asStateFlow()

    private val _selectedPersona = MutableStateFlow(VoicePersonas.DEFAULT)
    val selectedPersona: StateFlow<VoicePersona> = _selectedPersona.asStateFlow()

    private val _previewText = MutableStateFlow(BuiltInPresets.ALL.first().samplePhrase)
    val previewText: StateFlow<String> = _previewText.asStateFlow()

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
            val initialVoice = repository.getDefaultVoice()
            val initialPersona = repository.getDefaultPersona()
            _selectedVoice.value = initialVoice
            _selectedPersona.value = initialPersona
            _previewText.value = initialVoice.samplePhrase
            _labBaseVoice.value = initialVoice
            _labDraft.value = initialVoice
            _labText.value = initialVoice.samplePhrase
        }
    }

    fun refreshModelStatus() {
        _baseModelInstalled.value = engineManager.isBaseModelInstalled()
    }

    /** Selects a voice in the Voice + Persona dropdown WITHOUT resetting the user's text. */
    fun selectVoice(profile: VoiceProfile) {
        _selectedVoice.value = profile
    }

    /** Selects a persona in the dropdown AND syncs it as the system-wide default persona. */
    fun selectPersona(persona: VoicePersona) {
        _selectedPersona.value = persona
        viewModelScope.launch {
            repository.setDefaultPersona(persona.id)
        }
    }

    fun updatePreviewText(text: String) {
        _previewText.value = text
    }

    fun setDefaultVoice(profile: VoiceProfile) {
        _selectedVoice.value = profile
        viewModelScope.launch {
            repository.setDefaultVoice(profile.id)
            _snackbarEvents.tryEmit(
                "System default set to ${profile.name} · ${_selectedPersona.value.name}"
            )
        }
    }

    /** Speaks the active Voice + Persona combination using the persistent preview text box. */
    fun previewSelectedCombo() {
        val voice = _selectedVoice.value
        val persona = _selectedPersona.value
        val tag = "studio_preview_active"
        if (previewPlayer.isPlaying.value && previewPlayer.playingVoiceId.value == tag) {
            previewPlayer.stop()
            return
        }
        val text = _previewText.value.trim().ifEmpty { voice.samplePhrase }
        previewPlayer.speakPreview(
            text = text,
            profile = voice,
            persona = persona,
            playingTag = tag,
            onError = { err -> _snackbarEvents.tryEmit(err) }
        )
    }

    /** Speaks a single voice card preview with the currently selected Persona. */
    fun previewVoice(profile: VoiceProfile, text: String = _previewText.value.trim().ifEmpty { profile.samplePhrase }) {
        if (previewPlayer.isPlaying.value && previewPlayer.playingVoiceId.value == profile.id) {
            previewPlayer.stop()
            return
        }
        previewPlayer.speakPreview(
            text = text,
            profile = profile,
            persona = _selectedPersona.value,
            playingTag = profile.id,
            onError = { err -> _snackbarEvents.tryEmit(err) }
        )
    }

    fun previewLabDraft() {
        val tag = "lab_preview_active"
        if (previewPlayer.isPlaying.value && previewPlayer.playingVoiceId.value == tag) {
            previewPlayer.stop()
            return
        }
        val draft = _labDraft.value
        val text = _labText.value.trim().ifEmpty { draft.samplePhrase }
        previewPlayer.speakPreview(
            text = text,
            profile = draft,
            persona = _selectedPersona.value,
            playingTag = tag,
            onError = { err -> _snackbarEvents.tryEmit(err) }
        )
    }

    fun stopPlayback() {
        previewPlayer.stop()
    }

    /** Loads a voice into Voice Lab while preserving the user's current typed text. */
    fun loadVoiceIntoLab(profile: VoiceProfile) {
        _selectedVoice.value = profile
        _labBaseVoice.value = profile
        _labDraft.value = profile
        if (_labText.value.isBlank()) {
            _labText.value = profile.samplePhrase
        }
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
                _selectedVoice.value = saved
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
            if (_selectedVoice.value.id == profile.id) {
                _selectedVoice.value = repository.getDefaultVoice()
            }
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
