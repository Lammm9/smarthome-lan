# Keep UniFFI-generated bindings and JNA runtime classes intact — they're
# reached via reflection/JNI and will break silently if stripped.
-keep class uniffi.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
