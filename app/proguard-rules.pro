# SQLCipher JNI
-keep class net.zetetic.database.** { *; }

# Release builds drop android.util.Log v/d/i/w calls (defence in depth: BleLog is already disabled in release).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}
