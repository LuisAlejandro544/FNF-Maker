# Archivo: android/app/proguard-rules.pro
# Reglas de ProGuard/R8 para FunkyAnvil Mobile (conserva puente JNI, actividades, modelos y FileProvider en Release).
-keep class com.beatforge.studio.MainActivity { *; }
-keep class com.beatforge.studio.CrashReportActivity { *; }
-keep class com.beatforge.studio.SafFileBridge { *; }
-keep class com.beatforge.studio.NativeEngineBridge { *; }
-keep class com.beatforge.studio.ai.** { *; }
-keep class com.beatforge.studio.update.** { *; }
-keep class com.beatforge.studio.audio.** { *; }
-keep class com.beatforge.studio.gfx.** { *; }
-keep class com.beatforge.studio.models.** { *; }
-keep class androidx.core.content.FileProvider { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
