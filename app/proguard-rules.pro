# SilkAgent ProGuard / R8 rules
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization (models & transport)
-keep,includedescriptorclasses class dev.silkagent.app.core.model.**$$serializer { *; }
-keepclassmembers class dev.silkagent.app.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.silkagent.app.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.silkagent.app.core.transport.**$$serializer { *; }
-keepclassmembers class dev.silkagent.app.core.transport.** {
    *** Companion;
}
-keepclasseswithmembers class dev.silkagent.app.core.transport.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Shizuku API & reflection
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# Room entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# JGit
-keep class org.eclipse.jgit.** { *; }
-dontwarn org.eclipse.jgit.**
# slf4j (JGit transitive dep; no binding shipped, NOP logger at runtime)
-dontwarn org.slf4j.impl.StaticLoggerBinder
-dontwarn org.slf4j.**
