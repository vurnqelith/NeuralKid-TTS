package com.neuralkid.tts.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

private val Context.voiceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "neuralkid_voice_prefs"
)

/**
 * Single source of truth for voice profiles (7 built-in + user-created presets + imported ONNX models)
 * and the active Persona / Tone speaking style.
 * Persisted via AndroidX DataStore + JSON serialization so both MainActivity and NeuralTtsService
 * observe the exact same active Voice + Persona combination immediately.
 */
class VoiceRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private object Keys {
        val DEFAULT_VOICE_ID = stringPreferencesKey("default_voice_id")
        val DEFAULT_PERSONA_ID = stringPreferencesKey("default_persona_id")
        val CUSTOM_VOICES_JSON = stringPreferencesKey("custom_voices_json")
    }

    /** Flow of custom user-saved presets and imported custom model voices. */
    val customVoicesFlow: Flow<List<VoiceProfile>> = context.voiceDataStore.data.map { prefs ->
        decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON])
    }

    /** Flow of all selectable voices: 7 built-in voices followed by custom/imported voices. */
    val allVoicesFlow: Flow<List<VoiceProfile>> = customVoicesFlow.map { custom ->
        BuiltInPresets.ALL + custom
    }

    /** Flow of the currently active default voice ID (used by NeuralTtsService). */
    val defaultVoiceIdFlow: Flow<String> = context.voiceDataStore.data.map { prefs ->
        val raw = prefs[Keys.DEFAULT_VOICE_ID]
        val custom = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON])
        val all = BuiltInPresets.ALL + custom
        if (raw != null && all.any { it.id == raw }) raw else BuiltInPresets.DEFAULT_VOICE_ID
    }

    /** Flow of the currently active default VoiceProfile. */
    val defaultVoiceFlow: Flow<VoiceProfile> = context.voiceDataStore.data.map { prefs ->
        val defaultId = prefs[Keys.DEFAULT_VOICE_ID] ?: BuiltInPresets.DEFAULT_VOICE_ID
        val custom = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON])
        val all = BuiltInPresets.ALL + custom
        all.firstOrNull { it.id == defaultId } ?: BuiltInPresets.ALL.first()
    }

    /** Flow of the currently active default persona ID (applies to every voice). */
    val defaultPersonaIdFlow: Flow<String> = context.voiceDataStore.data.map { prefs ->
        VoicePersonas.findById(prefs[Keys.DEFAULT_PERSONA_ID]).id
    }

    /** Flow of the currently active default VoicePersona. */
    val defaultPersonaFlow: Flow<VoicePersona> = context.voiceDataStore.data.map { prefs ->
        VoicePersonas.findById(prefs[Keys.DEFAULT_PERSONA_ID])
    }

    /** Reads the active default voice synchronously for background SynthesisCallback calls. */
    suspend fun getDefaultVoice(): VoiceProfile = defaultVoiceFlow.first()

    /** Reads the active default persona synchronously for background SynthesisCallback calls. */
    suspend fun getDefaultPersona(): VoicePersona = defaultPersonaFlow.first()

    /** Returns all voices (built-in + custom). */
    suspend fun getAllVoices(): List<VoiceProfile> = allVoicesFlow.first()

    /** Persists the active default voice ID immediately. */
    suspend fun setDefaultVoice(voiceId: String) {
        context.voiceDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_VOICE_ID] = voiceId
        }
    }

    /** Persists the active default persona ID immediately. */
    suspend fun setDefaultPersona(personaId: String) {
        val valid = VoicePersonas.findById(personaId)
        context.voiceDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PERSONA_ID] = valid.id
        }
    }

    /**
     * Saves a tuned parameter snapshot from Voice Lab as a new selectable custom preset.
     */
    suspend fun saveCustomPreset(
        name: String,
        sourceProfile: VoiceProfile
    ): VoiceProfile {
        val cleanName = name.trim().ifEmpty { "Custom Voice" }
        val newVoice = sourceProfile.copy(
            id = "preset_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            subtitle = if (sourceProfile.isCustomModel) {
                "Custom Model Preset"
            } else {
                "Custom Lab Preset"
            },
            description = buildPresetSummary(sourceProfile),
            isBuiltIn = false,
            isProtectedOriginal = false
        )
        addOrUpdateCustomVoice(newVoice)
        return newVoice
    }

    /**
     * Registers an imported ONNX voice model profile and optionally sets it as default.
     */
    suspend fun registerImportedVoice(
        profile: VoiceProfile,
        setAsDefault: Boolean = false
    ) {
        addOrUpdateCustomVoice(profile)
        if (setAsDefault) {
            setDefaultVoice(profile.id)
        }
    }

    /**
     * Deletes a custom preset or imported voice. If it was an imported model, also cleans up
     * its directory under `filesDir/custom_voices/<dir>/`.
     */
    suspend fun deleteCustomVoice(voiceId: String) {
        var removed: VoiceProfile? = null
        context.voiceDataStore.edit { prefs ->
            val current = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON]).toMutableList()
            val index = current.indexOfFirst { it.id == voiceId }
            if (index >= 0) {
                removed = current.removeAt(index)
                prefs[Keys.CUSTOM_VOICES_JSON] = json.encodeToString(current)
            }
            if (prefs[Keys.DEFAULT_VOICE_ID] == voiceId) {
                prefs[Keys.DEFAULT_VOICE_ID] = BuiltInPresets.DEFAULT_VOICE_ID
            }
        }

        // Delete imported model directory only if no other voice references it
        val dirName = removed?.customModelDirName
        if (removed?.modelSource == VoiceModelSource.IMPORTED_CUSTOM && !dirName.isNullOrBlank()) {
            val stillReferenced = getAllVoices().any { it.customModelDirName == dirName }
            if (!stillReferenced) {
                val modelDir = File(context.filesDir, "custom_voices/$dirName")
                if (modelDir.exists()) {
                    modelDir.deleteRecursively()
                }
            }
        }
    }

    private suspend fun addOrUpdateCustomVoice(profile: VoiceProfile) {
        context.voiceDataStore.edit { prefs ->
            val current = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON]).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == profile.id }
            if (existingIdx >= 0) {
                current[existingIdx] = profile
            } else {
                current.add(profile)
            }
            prefs[Keys.CUSTOM_VOICES_JSON] = json.encodeToString(current)
        }
    }

    private fun decodeCustomVoices(raw: String?): List<VoiceProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<VoiceProfile>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun buildPresetSummary(p: VoiceProfile): String {
        val pitchSign = if (p.pitchSemitones >= 0f) "+" else ""
        val formantSign = if (p.formantShiftPct >= 0f) "+" else ""
        return "Pitch $pitchSign${"%.1f".format(p.pitchSemitones)} st · " +
            "Formant $formantSign${"%.0f".format(p.formantShiftPct)}% · " +
            "Rate ${"%.2f".format(p.speechRate)}x · " +
            "Clarity ${"%.0f".format(p.clarityPct)}% · Warmth ${"%.0f".format(p.warmthPct)}%"
    }
}
