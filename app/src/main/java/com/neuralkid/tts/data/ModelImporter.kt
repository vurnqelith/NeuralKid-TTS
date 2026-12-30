package com.neuralkid.tts.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Validates and safely imports offline Sherpa-ONNX VITS voice packages (.zip)
 * or individual (.onnx + tokens.txt) files into `context.filesDir/custom_voices/<voice_id>/`.
 *
 * Includes strict Zip-Slip path traversal defense and decompression size limits.
 */
class ModelImporter(private val context: Context) {

    data class ImportResult(
        val voiceProfile: VoiceProfile,
        val modelFileName: String,
        val hasEspeakData: Boolean,
        val hasLexicon: Boolean,
        val sizeBytes: Long
    )

    class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

    companion object {
        private const val MAX_ZIP_ENTRIES = 6000
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 550L * 1024L * 1024L // 550 MB
        private const val COPY_BUFFER_SIZE = 16 * 1024
        private val INVALID_ID_CHARS = Regex("[^a-zA-Z0-9_-]")
    }

    /**
     * Imports a `.zip` voice package into internal storage.
     */
    suspend fun importZip(
        zipUri: Uri,
        displayName: String? = null
    ): Result<ImportResult> = withContext(Dispatchers.IO) {
        val voiceId = "custom_${UUID.randomUUID().toString().take(8)}"
        val targetDir = File(context.filesDir, "custom_voices/$voiceId")

        try {
            if (!targetDir.mkdirs()) {
                throw ImportException("Could not create storage directory for voice model.")
            }

            val inputStream = context.contentResolver.openInputStream(zipUri)
                ?: throw ImportException("Unable to open the selected ZIP file.")

            var entryCount = 0
            var totalBytes = 0L
            val targetCanonical = targetDir.canonicalFile
            val canonicalPrefix = targetCanonical.path + File.separator

            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw ImportException("ZIP archive contains too many files (limit: $MAX_ZIP_ENTRIES).")
                    }

                    val outFile = File(targetDir, entry.name)
                    val outCanonical = outFile.canonicalFile
                    if (!outCanonical.path.startsWith(canonicalPrefix) && outCanonical != targetCanonical) {
                        throw ImportException("Rejected unsafe path inside ZIP archive: ${entry.name}")
                    }

                    if (entry.isDirectory) {
                        outCanonical.mkdirs()
                    } else {
                        outCanonical.parentFile?.mkdirs()
                        FileOutputStream(outCanonical).use { fos ->
                            var read: Int
                            while (zis.read(buffer).also { read = it } != -1) {
                                totalBytes += read
                                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                    throw ImportException("Extracted model exceeds 550 MB safety limit.")
                                }
                                fos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            // If archive wrapped everything inside a single subdirectory, locate that root cleanly
            val modelRoot = resolveModelRoot(targetDir)
            if (modelRoot != targetDir) {
                flattenDirectory(modelRoot, targetDir)
            }

            val validated = validateModelDirectory(targetDir, voiceId, displayName ?: resolveDisplayName(zipUri))
            Result.success(validated)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            Result.failure(if (e is ImportException) e else ImportException(e.message ?: "Failed to import ZIP voice package.", e))
        }
    }

    /**
     * Imports individual files selected by the user (must include at least one `.onnx` and `tokens.txt`).
     */
    suspend fun importIndividualFiles(
        onnxUri: Uri,
        tokensUri: Uri,
        lexiconUri: Uri? = null,
        displayName: String? = null
    ): Result<ImportResult> = withContext(Dispatchers.IO) {
        val voiceId = "custom_${UUID.randomUUID().toString().take(8)}"
        val targetDir = File(context.filesDir, "custom_voices/$voiceId")

        try {
            if (!targetDir.mkdirs()) {
                throw ImportException("Could not create storage directory for voice model.")
            }

            val rawOnnxName = resolveDisplayName(onnxUri)
            val safeOnnxName = sanitizeFileName(
                if (rawOnnxName.lowercase().endsWith(".onnx")) rawOnnxName else "$rawOnnxName.onnx"
            )
            copyUriToFile(onnxUri, File(targetDir, safeOnnxName))
            copyUriToFile(tokensUri, File(targetDir, "tokens.txt"))
            if (lexiconUri != null) {
                copyUriToFile(lexiconUri, File(targetDir, "lexicon.txt"))
            }

            val prettyName = displayName?.takeIf { it.isNotBlank() }
                ?: rawOnnxName.removeSuffix(".onnx").replace('_', ' ').replace('-', ' ')
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }

            val validated = validateModelDirectory(targetDir, voiceId, prettyName)
            Result.success(validated)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            Result.failure(if (e is ImportException) e else ImportException(e.message ?: "Failed to import ONNX voice files.", e))
        }
    }

    private fun validateModelDirectory(
        dir: File,
        voiceId: String,
        displayName: String
    ): ImportResult {
        val onnxFiles = dir.listFiles { f -> f.isFile && f.extension.equals("onnx", ignoreCase = true) }
            .orEmpty()
        if (onnxFiles.isEmpty()) {
            throw ImportException("No .onnx model file found. Make sure the package contains a valid VITS ONNX model.")
        }

        val modelFile = onnxFiles.maxByOrNull { it.length() }!!
        if (modelFile.length() < 1024L) {
            throw ImportException("The .onnx model file appears empty or corrupted.")
        }

        val tokensFile = File(dir, "tokens.txt")
        if (!tokensFile.exists() || tokensFile.length() == 0L) {
            throw ImportException("Missing tokens.txt. Sherpa-ONNX requires tokens.txt alongside the .onnx model.")
        }

        val espeakDir = File(dir, "espeak-ng-data")
        val hasEspeak = espeakDir.exists() && espeakDir.isDirectory && (espeakDir.list()?.isNotEmpty() == true)
        val hasLexicon = File(dir, "lexicon.txt").let { it.exists() && it.length() > 0L }

        val totalSize = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

        val cleanName = displayName
            .removeSuffix(".zip")
            .removeSuffix(".onnx")
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifEmpty { "Custom Voice" }

        val profile = VoiceProfile(
            id = voiceId,
            name = cleanName,
            subtitle = if (hasEspeak) "Imported Piper/VITS Model" else "Imported Custom ONNX",
            description = "Offline model (${modelFile.name}, ${formatMb(totalSize)} MB)",
            pitchSemitones = 0.0f,
            formantShiftPct = 0.0f,
            speechRate = 1.00f,
            prosodyScale = 1.05f,
            clarityPct = 35.0f,
            warmthPct = 20.0f,
            modelSource = VoiceModelSource.IMPORTED_CUSTOM,
            customModelDirName = voiceId,
            accentColorHex = 0xFF4F46E5,
            isBuiltIn = false,
            isCustomModel = true,
            samplePhrase = "Hello! Your custom offline voice model is loaded and ready to speak."
        )

        return ImportResult(
            voiceProfile = profile,
            modelFileName = modelFile.name,
            hasEspeakData = hasEspeak,
            hasLexicon = hasLexicon,
            sizeBytes = totalSize
        )
    }

    private fun resolveModelRoot(rootDir: File): File {
        var current = rootDir
        repeat(3) {
            val hasOnnxHere = current.listFiles { f -> f.isFile && f.extension.equals("onnx", ignoreCase = true) }
                ?.isNotEmpty() == true
            if (hasOnnxHere) return current

            val subDirs = current.listFiles { f -> f.isDirectory && !f.name.startsWith("__MACOSX") }.orEmpty()
            val filesHere = current.listFiles { f -> f.isFile && !f.name.startsWith(".") }.orEmpty()
            if (subDirs.size == 1 && filesHere.isEmpty()) {
                current = subDirs.first()
            } else {
                return current
            }
        }
        return current
    }

    private fun flattenDirectory(source: File, destination: File) {
        val children = source.listFiles().orEmpty()
        for (child in children) {
            val target = File(destination, child.name)
            if (child.canonicalFile == target.canonicalFile) continue
            if (!child.renameTo(target)) {
                child.copyRecursively(target, overwrite = true)
                child.deleteRecursively()
            }
        }
        var parent = source
        while (parent != destination && parent.exists()) {
            val next = parent.parentFile ?: break
            if (parent.list().isNullOrEmpty()) {
                parent.delete()
            }
            parent = next
        }
    }

    private fun copyUriToFile(uri: Uri, destination: File) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw ImportException("Unable to read selected file.")
        var copied = 0L
        stream.use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    copied += read
                    if (copied > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        throw ImportException("File exceeds 550 MB safety limit.")
                    }
                    output.write(buffer, 0, read)
                }
            }
        }
        if (copied == 0L) {
            throw ImportException("Selected file is empty: ${destination.name}")
        }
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
        return uri.lastPathSegment?.substringAfterLast('/') ?: "custom_voice"
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringBeforeLast('.')
        val ext = raw.substringAfterLast('.', "")
        val safeBase = base.replace(INVALID_ID_CHARS, "_").take(64).ifEmpty { "model" }
        return if (ext.isNotEmpty()) "$safeBase.$ext" else safeBase
    }

    private fun formatMb(bytes: Long): String = "%.1f".format(bytes / (1024.0 * 1024.0))
}
