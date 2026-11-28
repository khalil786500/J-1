# JARVIS AI Assistant - ProGuard / R8 Rules

# Keep Moshi generated adapters & DTOs
-keep class com.jarvis.assistant.data.remote.** { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Keep Retrofit service interfaces
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keepclassmembers,allowshrinking,allowobfuscation interface com.jarvis.assistant.data.remote.GeminiApiService {
    <methods>;
}
