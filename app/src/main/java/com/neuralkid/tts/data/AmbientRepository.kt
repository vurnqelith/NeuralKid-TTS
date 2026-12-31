package com.neuralkid.tts.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

private val Context.ambientDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "neuralkid_ambient_prefs"
)

/**
 * Offline persistence & safe local importer for ambient background audio tracks
 * (MP3, WAV, M4A, AAC, OGG, FLAC). Copies selected files safely into
 * `context.filesDir/ambient_tracks/` so tracks remain available across restarts.
 */
class AmbientRepository(private val context: Context) {

    companion object {
        private const val TRACKS_DIR_NAME = "ambient_tracks"
        private const val MAX_AUDIO_SIZE_BYTES = 250L * 1024L * 1024L // 250 MB safety cap
        private const val COPY_BUFFER_SIZE = 16 * 1024
        private val SUPPORTED_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "ogg", "oga", "flac", "opus", "webm")
        private val INVALID_NAME_CHARS = Regex("[^a-zA-Z0-9._-]")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val TRACKS_JSON = stringPreferencesKey("ambient_tracks_json")
        val SETTINGS_JSON = stringPreferencesKey("ambient_settings_json")
    }

    val tracksFlow: Flow<List<AmbientTrack>> = context.ambientDataStore.data.map { prefs ->
        decodeTracks(prefs[Keys.TRACKS_JSON])
    }

    val settingsFlow: Flow<AmbientSettings> = context.ambientDataStore.data.map { prefs ->
        decodeSettings(prefs[Keys.SETTINGS_JSON])
    }

    suspend fun getTracks(): List<AmbientTrack> = tracksFlow.first()

    suspend fun getSettings(): AmbientSettings = settingsFlow.first()

    fun resolveTrackFile(track: AmbientTrack): File =
        File(File(context.filesDir, TRACKS_DIR_NAME), track.storedFileName)

    suspend fun updateSettings(transform: (AmbientSettings) -> AmbientSettings) {
        context.ambientDataStore.edit { prefs ->
            val updated = sanitizeSettings(transform(decodeSettings(prefs[Keys.SETTINGS_JSON])))
            prefs[Keys.SETTINGS_JSON] = json.encodeToString(updated)
        }
    }

    /**
     * Imports a user-selected audio file safely into app internal storage, validates that it is
     * readable audio, extracts duration, and adds it to the persisted library.
     */
    suspend fun importAudioFile(uri: Uri): Result<AmbientTrack> = withContext(Dispatchers.IO) {
        val tracksDir = File(context.filesDir, TRACKS_DIR_NAME).apply { mkdirs() }
        val trackId = "amb_${UUID.randomUUID().toString().take(8)}"
        var destFile: File? = null

        try {
            val rawName = resolveDisplayName(uri)
            val ext = rawName.substringAfterLast('.', "")
                .lowercase(Locale.ROOT)
                .ifBlank { inferExtensionFromMime(context.contentResolver.getType(uri)) }

            if (ext.isNotBlank() && ext !in SUPPORTED_EXTENSIONS) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported audio format '.$ext'. Please choose MP3, WAV, M4A, AAC, OGG, or FLAC.")
                )
            }

            val safeExt = ext.ifBlank { "mp3" }
            val safeBase = rawName.substringBeforeLast('.')
                .replace(INVALID_NAME_CHARS, "_")
                .take(48)
                .ifBlank { "ambient_audio" }
            val storedFileName = "${trackId}_${safeBase}.$safeExt"
            destFile = File(tracksDir, storedFileName)

            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open the selected audio file."))

            var totalBytes = 0L
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        totalBytes += read
                        if (totalBytes > MAX_AUDIO_SIZE_BYTES) {
                            throw IllegalArgumentException("Audio file exceeds the 250 MB safety limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }

            if (totalBytes < 256L) {
                throw IllegalArgumentException("Selected audio file appears empty or corrupted.")
            }

            val retriever = MediaMetadataRetriever()
            val durationMs: Long
            val metaTitle: String?
            try {
                retriever.setDataSource(destFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                if (hasAudio != null && hasAudio.equals("no", ignoreCase = true)) {
                    throw IllegalArgumentException("Selected file does not contain an audio stream.")
                }
                metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw IllegalArgumentException("Could not decode audio file. Please pick a valid MP3, WAV, M4A, OGG, or FLAC file.", e)
            } finally {
                runCatching { retriever.release() }
            }

            val cleanDisplayName = metaTitle ?: rawName.substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
                .ifBlank { "Background Audio" }

            val track = AmbientTrack(
                id = trackId,
                displayName = cleanDisplayName,
                storedFileName = storedFileName,
                extension = safeExt.uppercase(Locale.ROOT),
                sizeBytes = totalBytes,
                durationMs = durationMs
            )

            context.ambientDataStore.edit { prefs ->
                val list = decodeTracks(prefs[Keys.TRACKS_JSON]).toMutableList()
                list.add(0, track)
                prefs[Keys.TRACKS_JSON] = json.encodeToString(list)
                val settings = decodeSettings(prefs[Keys.SETTINGS_JSON])
                prefs[Keys.SETTINGS_JSON] = json.encodeToString(
                    sanitizeSettings(settings.copy(selectedTrackId = track.id))
                )
            }

            Result.success(track)
        } catch (e: Exception) {
            destFile?.let { if (it.exists()) it.delete() }
            Result.failure(e)
        }
    }

    suspend fun deleteTrack(trackId: String) {
        var removed: AmbientTrack? = null
        context.ambientDataStore.edit { prefs ->
            val list = decodeTracks(prefs[Keys.TRACKS_JSON]).toMutableList()
            val idx = list.indexOfFirst { it.id == trackId }
            if (idx >= 0) {
                removed = list.removeAt(idx)
                prefs[Keys.TRACKS_JSON] = json.encodeToString(list)
            }
            val currentSettings = decodeSettings(prefs[Keys.SETTINGS_JSON])
            if (currentSettings.selectedTrackId == trackId) {
                val nextId = list.firstOrNull()?.id
                prefs[Keys.SETTINGS_JSON] = json.encodeToString(
                    currentSettings.copy(selectedTrackId = nextId)
                )
            }
        }
        removed?.let {
            val file = resolveTrackFile(it)
            if (file.exists()) file.delete()
        }
    }

    private fun sanitizeSettings(s: AmbientSettings): AmbientSettings = s.copy(
        volumePct = s.volumePct.coerceIn(AmbientParameterRanges.VOLUME_MIN, AmbientParameterRanges.VOLUME_MAX),
        speed = s.speed.coerceIn(AmbientParameterRanges.SPEED_MIN, AmbientParameterRanges.SPEED_MAX),
        pitch = s.pitch.coerceIn(AmbientParameterRanges.PITCH_MIN, AmbientParameterRanges.PITCH_MAX),
        duckLevelPct = s.duckLevelPct.coerceIn(AmbientParameterRanges.DUCK_MIN, AmbientParameterRanges.DUCK_MAX)
    )

    private fun decodeTracks(raw: String?): List<AmbientTrack> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AmbientTrack>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeSettings(raw: String?): AmbientSettings {
        if (raw.isNullOrBlank()) return AmbientSettings()
        return runCatching { sanitizeSettings(json.decodeFromString<AmbientSettings>(raw)) }
            .getOrDefault(AmbientSettings())
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "ambient_audio.mp3"
    }

    private fun inferExtensionFromMime(mime: String?): String = when (mime?.lowercase(Locale.ROOT)) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> "m4a"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/opus" -> "opus"
        "audio/webm" -> "webm"
        else -> ""
    }
}
