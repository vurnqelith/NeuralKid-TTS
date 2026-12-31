package com.neuralkid.tts.data

/**
 * The 7 distinct offline voices:
 * - Slots 1–2: Irish English (Connor & Emily)
 * - Slots 3–6: International English (Adam, Rachel, Mark, Clyde)
 * - Slot 7: Existing 7th voice (Leo) kept 100% untouched in model, ID, and audio pipeline.
 *
 * Every slot 1–6 maps to a genuinely distinct underlying voice model or speaker ID
 * (no duplicate aliases).
 */
object BuiltInPresets {

    const val DEFAULT_VOICE_ID = "connor_irish_storyteller"
    const val PROTECTED_ORIGINAL_VOICE_ID = "leo_4yo_boy"

    val ALL: List<VoiceProfile> = listOf(
        // 1. Connor — Irish Storyteller (en-IE Male: VCTK p245, Dublin Irish male, sid=97)
        VoiceProfile(
            id = "connor_irish_storyteller",
            name = "Connor",
            subtitle = "Irish Storyteller · en-IE Male",
            description = "Warm, melodic Irish English male voice (Dublin VCTK p245) with natural lilt and engaging cadence.",
            pitchSemitones = 0.0f,
            formantShiftPct = 0.0f,
            speechRate = 1.00f,
            prosodyScale = 1.12f,
            clarityPct = 58.0f,
            warmthPct = 58.0f,
            speakerId = 97,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "vctk_ie",
            localeTag = "en-IE",
            accentColorHex = 0xFF047857,
            isBuiltIn = true,
            samplePhrase = "Good evening! Pull up a chair by the fire... and I'll tell you a grand story from the green hills of Ireland."
        ),
        // 2. Emily — Irish Melodic (en-IE Female: en_GB-jenny_dioco-medium, Irish/UK female dataset)
        VoiceProfile(
            id = "emily_irish_melodic",
            name = "Emily",
            subtitle = "Irish Melodic · en-IE Female",
            description = "Expressive, musical Irish English female voice with clear, friendly articulation.",
            pitchSemitones = 0.5f,
            formantShiftPct = 2.0f,
            speechRate = 1.00f,
            prosodyScale = 1.10f,
            clarityPct = 65.0f,
            warmthPct = 45.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "base_voice",
            localeTag = "en-IE",
            accentColorHex = 0xFF0F766E,
            isBuiltIn = true,
            samplePhrase = "Hello there! It's a lovely bright morning, and I'm ready to read anything aloud for you, completely offline."
        ),
        // 3. Adam — Deep Baritone (en-US Male: en_US-ryan-medium-int8, -8% base pitch = -1.44 st)
        VoiceProfile(
            id = "adam_deep_baritone",
            name = "Adam",
            subtitle = "Deep Baritone · en-US Male",
            description = "Deep, authoritative American male voice (-8% base pitch) with rich, resonant baritone tone.",
            pitchSemitones = -1.44f,
            formantShiftPct = -3.0f,
            speechRate = 1.00f,
            prosodyScale = 1.08f,
            clarityPct = 55.0f,
            warmthPct = 65.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "us_ryan",
            localeTag = "en-US",
            accentColorHex = 0xFF1D4ED8,
            isBuiltIn = true,
            samplePhrase = "Welcome to tonight's briefing. Here is everything you need to know, delivered clearly and directly."
        ),
        // 4. Rachel — Studio Clear (en-US Female: en_US-lessac-medium-int8)
        VoiceProfile(
            id = "rachel_studio_clear",
            name = "Rachel",
            subtitle = "Studio Clear · en-US Female",
            description = "Smooth, balanced, natural American female voice with clean studio clarity.",
            pitchSemitones = 0.0f,
            formantShiftPct = 0.0f,
            speechRate = 1.00f,
            prosodyScale = 1.05f,
            clarityPct = 68.0f,
            warmthPct = 38.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "us_lessac",
            localeTag = "en-US",
            accentColorHex = 0xFFBE185D,
            isBuiltIn = true,
            samplePhrase = "Clear, balanced audio makes long articles, notes, and messages effortless to follow anywhere."
        ),
        // 5. Mark — Casual Podcaster (en-US Male: en_US-joe-medium-int8)
        VoiceProfile(
            id = "mark_casual_podcaster",
            name = "Mark",
            subtitle = "Casual Podcaster · en-US Male",
            description = "Relaxed, conversational everyday American male voice with natural human rhythm.",
            pitchSemitones = 0.0f,
            formantShiftPct = 0.0f,
            speechRate = 1.00f,
            prosodyScale = 1.04f,
            clarityPct = 52.0f,
            warmthPct = 52.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "us_joe",
            localeTag = "en-US",
            accentColorHex = 0xFFD97706,
            isBuiltIn = true,
            samplePhrase = "Hey everyone, welcome back! Let's jump right into today's topic and keep things simple and relaxed."
        ),
        // 6. Clyde — Cinematic Bass (en-GB Deep Male: en_GB-northern_english_male-medium-int8, -12% base pitch = -2.21 st)
        VoiceProfile(
            id = "clyde_cinematic_bass",
            name = "Clyde",
            subtitle = "Cinematic Bass · en-GB Deep Male",
            description = "Heavy, dramatic low-register voice (-12% base pitch) with deliberate cinematic pacing.",
            pitchSemitones = -2.21f,
            formantShiftPct = -6.0f,
            speechRate = 0.94f,
            prosodyScale = 1.15f,
            clarityPct = 50.0f,
            warmthPct = 78.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "gb_northern",
            localeTag = "en-GB",
            accentColorHex = 0xFF475569,
            isBuiltIn = true,
            samplePhrase = "Beyond the quiet horizon... a new chapter begins, written in shadow, steel, and memory."
        ),
        // 7. EXISTING 7TH VOICE — COMPLETELY UNTOUCHED (exact ID, model, name, subtitle, description, and DSP params)
        VoiceProfile(
            id = "leo_4yo_boy",
            name = "Leo",
            subtitle = "4yo Baby Boy · Clear & Cheerful",
            description = "Upbeat little-boy timbre with richer 240 Hz chest resonance.",
            pitchSemitones = 3.0f,
            formantShiftPct = 19.0f,
            speechRate = 1.03f,
            prosodyScale = 1.15f,
            clarityPct = 68.0f,
            warmthPct = 75.0f,
            speakerId = 0,
            modelSource = VoiceModelSource.BASE_ASSET,
            bundledModelDirName = "base_voice",
            localeTag = "en-GB",
            accentColorHex = 0xFF0284C7,
            isBuiltIn = true,
            isProtectedOriginal = true,
            samplePhrase = "Hey buddy! My blue rocket ship is all fueled up and zooming straight to the moon!"
        )
    )

    fun findById(id: String): VoiceProfile? = ALL.firstOrNull { it.id == id }
}
