# Keep Xposed module entry point
-keep class io.github.marukon.fuckcolorosphotopicker.hook.** { *; }

# Keep ConfigManager.isSelfHooked for self-hook activation check
-keep class io.github.marukon.fuckcolorosphotopicker.data.ConfigManager {
    public static boolean isSelfHooked();
    *;
}

# Keep kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.marukon.fuckcolorosphotopicker.data.**$$serializer { *; }
-keepclassmembers class io.github.marukon.fuckcolorosphotopicker.data.** {
    *** Companion;
}
