# ThemeLab ProGuard rules

# Shizuku: ThemeLab reaches its private process launcher by name, so the library must keep its names.
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
