package com.neuralkid.tts.data

/**
 * The 7 carefully tuned offline voice presets powered by the bundled
 * British/Irish-compatible Piper VITS base model + native C++17 DSP engine.
 */
object BuiltInPresets {

    const val DEFAULT_VOICE_ID = "emily_irish_natural"

    val ALL: List<VoiceProfile> = listOf(
        VoiceProfile(
            id = "emily_irish_natural",
            name = "Emily",
            subtitle = "Irish Natural",
            description = "Natural, warm, crisp Irish-style lilt with balanced breath pauses.",
            pitchSemitones = 0.5f,
            formantShiftPct = 2.0f,
            speechRate = 1.00f,
            prosodyScale = 1.10f,
            clarityPct = 65.0f,
            warmthPct = 45.0f,
            accentColorHex = 0xFF0F766E,
            isBuiltIn = true,
            samplePhrase = "Hello there! It's a lovely morning, and I'm ready to read anything aloud for you, completely offline."
        ),
        VoiceProfile(
            id = "lily_3yo_sweet",
            name = "Lily",
            subtitle = "3yo Baby Girl · Sweet & Bright",
            description = "Cheerful toddler timbre with lifted vocal tract and gentle warmth.",
            pitchSemitones = 5.5f,
            formantShiftPct = 28.0f,
            speechRate = 1.04f,
            prosodyScale = 1.20f,
            clarityPct = 70.0f,
            warmthPct = 55.0f,
            accentColorHex = 0xFFDB2777,
            isBuiltIn = true,
            samplePhrase = "Hi! Look at the shiny red balloon floating right up into the blue sky! Isn't it so pretty?"
        ),
        VoiceProfile(
            id = "chloe_35yo_playful",
            name = "Chloe",
            subtitle = "3.5yo Baby Girl · Playful & Clear",
            description = "Energetic, expressive cadence with crisp diction and bright sparkle.",
            pitchSemitones = 4.8f,
            formantShiftPct = 25.0f,
            speechRate = 1.08f,
            prosodyScale = 1.25f,
            clarityPct = 75.0f,
            warmthPct = 40.0f,
            accentColorHex = 0xFFE11D48,
            isBuiltIn = true,
            samplePhrase = "Oh wow, let's play a fun game! Guess how many colorful butterflies I spotted in the garden."
        ),
        VoiceProfile(
            id = "maya_4yo_curious",
            name = "Maya",
            subtitle = "4yo Little Girl · Curious & Soft",
            description = "Soft, cozy, wonder-filled tone with extra low-mid warmth and air.",
            pitchSemitones = 4.2f,
            formantShiftPct = 22.0f,
            speechRate = 0.98f,
            prosodyScale = 1.15f,
            clarityPct = 60.0f,
            warmthPct = 70.0f,
            accentColorHex = 0xFF7C3AED,
            isBuiltIn = true,
            samplePhrase = "Wait a second, why do the twinkling stars come out only after the sleepy sun goes down?"
        ),
        VoiceProfile(
            id = "zoe_45yo_crisp",
            name = "Zoe",
            subtitle = "4.5yo Little Girl · Crystal Crisp",
            description = "Maximum articulation clarity for fast reading, labels, and learning.",
            pitchSemitones = 3.8f,
            formantShiftPct = 20.0f,
            speechRate = 1.02f,
            prosodyScale = 1.10f,
            clarityPct = 90.0f,
            warmthPct = 35.0f,
            accentColorHex = 0xFF2563EB,
            isBuiltIn = true,
            samplePhrase = "Crystal clear speech makes every single word easy to follow, even on busy little mornings."
        ),
        VoiceProfile(
            id = "ella_5yo_storyteller",
            name = "Ella",
            subtitle = "5yo Young Girl · Storyteller",
            description = "Smooth bedtime-story pacing with expressive clause pauses.",
            pitchSemitones = 3.2f,
            formantShiftPct = 18.0f,
            speechRate = 1.00f,
            prosodyScale = 1.18f,
            clarityPct = 72.0f,
            warmthPct = 50.0f,
            accentColorHex = 0xFFD97706,
            isBuiltIn = true,
            samplePhrase = "Once upon a time, inside a cozy green meadow, a tiny hedgehog discovered a golden key."
        ),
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
            accentColorHex = 0xFF0284C7,
            isBuiltIn = true,
            samplePhrase = "Hey buddy! My blue rocket ship is all fueled up and zooming straight to the moon!"
        )
    )

    fun findById(id: String): VoiceProfile? = ALL.firstOrNull { it.id == id }
}
