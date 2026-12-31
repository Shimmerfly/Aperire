# Preserve JNA and UniFFI native interface signatures for R8 release builds.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.aperire_core.** { *; }
-dontwarn java.awt.**
