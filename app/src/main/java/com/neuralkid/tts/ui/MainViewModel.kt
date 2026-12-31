package com.neuralkid.tts.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.neuralkid.tts.NeuralKidApp
import com.neuralkid.tts.data.AmbientParameterRanges
import com.neuralkid.tts.data.AmbientSettings
import com.neuralkid.tts.data.AmbientTrack
import com.neuralkid.tts.data.BuiltInPresets
import com.neuralkid.tts.data.ModelImporter
import com.neuralkid.tts.data.VoiceParameterRanges
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoicePersonas
import com.neuralkid.tts.data.VoiceProfile
import com.neuralkid.tts.ui.screens.LabMoodPreset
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
 * Shared UI state & actions across Voices, Precision Voice Lab, Ambience, and Import Voice tabs.
 *
 * Switching any of the 10 Voices × 7 Personas (70 combinations) never resets user-typed text.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NeuralKidApp
    private val repository = app.voiceRepository
    private val ambientRepository = app.ambientRepository
    private val ambientManager = app.ambientAudioManager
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

    // Background Ambience flows
    val ambientTracks: StateFlow<List<AmbientTrack>> = ambientRepository.tracksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ambientSettings: StateFlow<AmbientSettings> = ambientRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AmbientSettings())

    val ambientIsPlaying: StateFlow<Boolean> = ambientManager.isPlaying
    val ambientPositionMs: StateFlow<Long> = ambientManager.positionMs
    val ambientDurationMs: StateFlow<Long> = ambientManager.durationMs
    val ambientSleepRemainingSec: StateFlow<Int> = ambientManager.sleepRemainingSec
    val ambientSleepTotalMin: StateFlow<Int> = ambientManager.sleepTotalMin

    private val _ambientImporting = MutableStateFlow(false)
    val ambientImporting: StateFlow<Boolean> = _ambientImporting.asStateFlow()

    private val _ambientLocalError = MutableStateFlow<String?>(null)
    val ambientLastError: StateFlow<String?> = _ambientLocalError.asStateFlow()

    private val _baseModelInstalled = MutableStateFlow(engineManager.isBaseModelInstalled())
    val baseModelInstalled: StateFlow<Boolean> = _baseModelInstalled.asStateFlow()

    // Shared Voice & Persona Studio state (persists text across all combinations!)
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

    private val _labCompareOriginal = MutableStateFlow(false)
    val labCompareOriginal: StateFlow<Boolean> = _labCompareOriginal.asStateFlow()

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
        viewModelScope.launch {
            ambientManager.lastError.collect { err ->
                if (!err.isNullOrBlank()) {
                    _ambientLocalError.value = err
                }
            }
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
        val activeProfile = if (_labCompareOriginal.value) _labBaseVoice.value else _labDraft.value
        val text = _labText.value.trim().ifEmpty { activeProfile.samplePhrase }
        previewPlayer.speakPreview(
            text = text,
            profile = activeProfile,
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
        _labCompareOriginal.value = false
        if (_labText.value.isBlank()) {
            _labText.value = profile.samplePhrase
        }
    }

    fun setLabCompareOriginal(compareOriginal: Boolean) {
        _labCompareOriginal.value = compareOriginal
    }

    fun applyLabMood(mood: LabMoodPreset) {
        val base = _labBaseVoice.value
        _labCompareOriginal.value = false
        _labDraft.value = base.copy(
            pitchSemitones = (base.pitchSemitones + mood.pitchDelta)
                .coerceIn(VoiceParameterRanges.PITCH_MIN, VoiceParameterRanges.PITCH_MAX),
            formantShiftPct = (base.formantShiftPct + mood.formantDelta)
                .coerceIn(VoiceParameterRanges.FORMANT_MIN, VoiceParameterRanges.FORMANT_MAX),
            speechRate = (base.speechRate * mood.rateMultiplier)
                .coerceIn(VoiceParameterRanges.RATE_MIN, VoiceParameterRanges.RATE_MAX),
            prosodyScale = mood.prosodyScale
                .coerceIn(VoiceParameterRanges.PROSODY_MIN, VoiceParameterRanges.PROSODY_MAX),
            clarityPct = mood.clarityPct
                .coerceIn(VoiceParameterRanges.CLARITY_MIN, VoiceParameterRanges.CLARITY_MAX),
            warmthPct = mood.warmthPct
                .coerceIn(VoiceParameterRanges.WARMTH_MIN, VoiceParameterRanges.WARMTH_MAX)
        )
        _snackbarEvents.tryEmit("Applied '${mood.label}' mood to Voice Lab draft")
    }

    fun updateLabText(newText: String) {
        _labText.value = newText
    }

    fun updateLabPitch(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(pitchSemitones = value.coerceIn(VoiceParameterRanges.PITCH_MIN, VoiceParameterRanges.PITCH_MAX))
        }
    }

    fun updateLabFormant(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(formantShiftPct = value.coerceIn(VoiceParameterRanges.FORMANT_MIN, VoiceParameterRanges.FORMANT_MAX))
        }
    }

    fun updateLabRate(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(speechRate = value.coerceIn(VoiceParameterRanges.RATE_MIN, VoiceParameterRanges.RATE_MAX))
        }
    }

    fun updateLabProsody(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(prosodyScale = value.coerceIn(VoiceParameterRanges.PROSODY_MIN, VoiceParameterRanges.PROSODY_MAX))
        }
    }

    fun updateLabClarity(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(clarityPct = value.coerceIn(VoiceParameterRanges.CLARITY_MIN, VoiceParameterRanges.CLARITY_MAX))
        }
    }

    fun updateLabWarmth(value: Float) {
        _labCompareOriginal.value = false
        _labDraft.update {
            it.copy(warmthPct = value.coerceIn(VoiceParameterRanges.WARMTH_MIN, VoiceParameterRanges.WARMTH_MAX))
        }
    }

    fun resetLabToBase() {
        _labCompareOriginal.value = false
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

    // -------------------------------------------------------------------------
    // Background Reading Ambience controls
    // -------------------------------------------------------------------------

    fun importAmbientAudio(uri: Uri) {
        viewModelScope.launch {
            _ambientImporting.value = true
            _ambientLocalError.value = null
            ambientRepository.importAudioFile(uri).fold(
                onSuccess = { track ->
                    _snackbarEvents.tryEmit("Added '${track.displayName}' to background ambience")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to import audio file."
                    _ambientLocalError.value = msg
                    _snackbarEvents.tryEmit(msg)
                }
            )
            _ambientImporting.value = false
        }
    }

    fun selectAmbientTrack(track: AmbientTrack) {
        viewModelScope.launch {
            ambientRepository.updateSettings { it.copy(selectedTrackId = track.id) }
            ambientManager.playTrack(track) { err ->
                _ambientLocalError.value = err
                _snackbarEvents.tryEmit(err)
            }
        }
    }

    fun toggleAmbientPlay() {
        val tracks = ambientTracks.value
        val selected = tracks.firstOrNull { it.id == ambientSettings.value.selectedTrackId }
            ?: tracks.firstOrNull()
        ambientManager.togglePlayPause(selected) { err ->
            _ambientLocalError.value = err
            _snackbarEvents.tryEmit(err)
        }
    }

    fun stopAmbient() {
        ambientManager.stop()
    }

    fun seekAmbient(positionMs: Long) {
        ambientManager.seekTo(positionMs)
    }

    fun updateAmbientVolume(volumePct: Float) {
        viewModelScope.launch {
            ambientRepository.updateSettings {
                it.copy(volumePct = volumePct.coerceIn(AmbientParameterRanges.VOLUME_MIN, AmbientParameterRanges.VOLUME_MAX))
            }
        }
    }

    fun updateAmbientSpeed(speed: Float) {
        viewModelScope.launch {
            ambientRepository.updateSettings {
                it.copy(speed = speed.coerceIn(AmbientParameterRanges.SPEED_MIN, AmbientParameterRanges.SPEED_MAX))
            }
        }
    }

    fun updateAmbientPitch(pitch: Float) {
        viewModelScope.launch {
            ambientRepository.updateSettings {
                it.copy(pitch = pitch.coerceIn(AmbientParameterRanges.PITCH_MIN, AmbientParameterRanges.PITCH_MAX))
            }
        }
    }

    fun setAmbientLoop(enabled: Boolean) {
        viewModelScope.launch {
            ambientRepository.updateSettings { it.copy(loopEnabled = enabled) }
        }
    }

    fun setAmbientAutoDuck(enabled: Boolean) {
        viewModelScope.launch {
            ambientRepository.updateSettings { it.copy(autoDuckEnabled = enabled) }
        }
    }

    fun updateAmbientDuckLevel(duckPct: Float) {
        viewModelScope.launch {
            ambientRepository.updateSettings {
                it.copy(duckLevelPct = duckPct.coerceIn(AmbientParameterRanges.DUCK_MIN, AmbientParameterRanges.DUCK_MAX))
            }
        }
    }

    fun setAmbientPlayInBackground(enabled: Boolean) {
        viewModelScope.launch {
            ambientRepository.updateSettings { it.copy(playInBackground = enabled) }
        }
    }

    fun startAmbientSleepTimer(minutes: Int) {
        val safe = minutes.coerceIn(AmbientParameterRanges.SLEEP_MIN_MINUTES, AmbientParameterRanges.SLEEP_MAX_MINUTES)
        ambientManager.startSleepTimer(safe)
        _snackbarEvents.tryEmit("Sleep timer set for $safe min")
    }

    fun cancelAmbientSleepTimer() {
        ambientManager.cancelSleepTimer()
    }

    fun deleteAmbientTrack(track: AmbientTrack) {
        viewModelScope.launch {
            ambientManager.onTrackDeleted(track.id)
            ambientRepository.deleteTrack(track.id)
            _snackbarEvents.tryEmit("Deleted '${track.displayName}'")
        }
    }

    fun dismissAmbientError() {
        _ambientLocalError.value = null
    }

    override fun onCleared() {
        previewPlayer.stop()
        super.onCleared()
    }
}
