# Archivo: android/app/proguard-rules.pro
# Reglas de ProGuard/R8 para FunkyAnvil Mobile.
# Conserva únicamente los puntos de entrada exigidos por Android (Manifest/FileProvider)
# y la pasarela JNI (`NativeEngineBridge`), permitiendo a R8 podar y optimizar el resto
# de clases Kotlin/Compose/OkHttp sin recortar nada de `libpulse_android.so`.
-keep class com.funkyanvil.mobile.MainActivity { *; }
-keep class com.funkyanvil.mobile.CrashReportActivity { *; }
-keep class com.funkyanvil.mobile.NativeEngineBridge {
    <methods>;
}
-keep class androidx.core.content.FileProvider { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
