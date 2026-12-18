# SilkAgent ProGuard / R8 rules
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization
-keep,includedescriptorclasses class dev.silkagent.app.core.transport.**$$serializer { *; }
-keepclassmembers class dev.silkagent.app.core.transport.** {
    *** Companion;
}
-keepclasseswithmembers class dev.silkagent.app.core.transport.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
