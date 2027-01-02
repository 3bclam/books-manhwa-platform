# ProGuard / R8 rules for Books & Manhwa Platform.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

# Google ML Kit On-Device Translation
-keep class com.google.mlkit.nl.translate.** { * }
-dontwarn com.google.mlkit.nl.translate.**
-keep class com.google.mlkit.common.** { * }
-dontwarn com.google.mlkit.common.**
-keep class org.tensorflow.lite.** { * }
-dontwarn org.tensorflow.lite.**
