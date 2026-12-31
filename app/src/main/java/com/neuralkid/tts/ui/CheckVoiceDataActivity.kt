package com.neuralkid.tts.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/**
 * Handles `android.speech.tts.engine.CHECK_TTS_DATA` from Android's System TTS Settings
 * so NeuralKid TTS reports offline English voice availability properly.
 */
class CheckVoiceDataActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val availableVoices = arrayListOf("eng-IRL", "eng-GBR", "eng-USA", "hin-IND")
        val unavailableVoices = arrayListOf<String>()

        val resultIntent = Intent().apply {
            putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, availableVoices)
            putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, unavailableVoices)
        }

        setResult(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS, resultIntent)
        finish()
    }
}
