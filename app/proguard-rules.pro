# ProGuard / R8 rules for Books & Manhwa Platform (Phase 1 baseline).
# Keep Kotlinx Serialization generated serializers cleanly when shrinking is enabled in Phase 7.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
