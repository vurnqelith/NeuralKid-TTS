# Keep Sherpa-ONNX JNI classes and native bridge
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep NeuralKid DSP JNI bridge
-keep class com.neuralkid.tts.audio.DspProcessor {
    native <methods>;
}

# Keep kotlinx.serialization metadata for voice profiles
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.neuralkid.tts.data.** {
    *** Companion;
}
