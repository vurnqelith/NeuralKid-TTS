package com.neuralkid.tts

import android.app.Application
import com.neuralkid.tts.audio.AmbientAudioManager
import com.neuralkid.tts.audio.PcmPreviewPlayer
import com.neuralkid.tts.data.AmbientRepository
import com.neuralkid.tts.data.ModelImporter
import com.neuralkid.tts.data.VoiceRepository
import com.neuralkid.tts.engine.SherpaTtsEngineManager

/**
 * Application-scoped dependency container shared between the Compose UI,
 * the system-wide `NeuralTtsService`, and `AmbientAudioService`.
 */
class NeuralKidApp : Application() {

    lateinit var voiceRepository: VoiceRepository
        private set

    lateinit var ambientRepository: AmbientRepository
        private set

    lateinit var ambientAudioManager: AmbientAudioManager
        private set

    lateinit var engineManager: SherpaTtsEngineManager
        private set

    lateinit var modelImporter: ModelImporter
        private set

    lateinit var previewPlayer: PcmPreviewPlayer
        private set

    override fun onCreate() {
        super.onCreate()
        voiceRepository = VoiceRepository(this)
        ambientRepository = AmbientRepository(this)
        ambientAudioManager = AmbientAudioManager(this, ambientRepository)
        engineManager = SherpaTtsEngineManager(this)
        modelImporter = ModelImporter(this)
        previewPlayer = PcmPreviewPlayer(engineManager, ambientAudioManager)
    }
}
