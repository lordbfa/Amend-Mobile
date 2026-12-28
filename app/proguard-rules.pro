# libsecp256k1 JNI bindings
-keep class fr.acinq.secp256k1.** { *; }
-dontwarn fr.acinq.secp256k1.**
# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Release builds keep nothing in the system log (logcat can be read over USB or by
# bug-report tools): every android.util.Log call is removed by R8.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static java.lang.String getStackTraceString(java.lang.Throwable);
}

# Built-in Tor (tor-android): JNI and the control-port library are called by name
-keep class org.torproject.jni.TorService { *; }
-keep class org.torproject.jni.TorService$* { *; }
-keep class net.freehaven.tor.control.** { *; }
-dontwarn net.freehaven.tor.control.**

# libsignal (Signal Protocol): its native library finds Java classes, constructors and methods
# by name (stores, records, exceptions it throws). R8 must not rename or remove any of them.
-keep class org.signal.libsignal.** { *; }
-keep interface org.signal.libsignal.** { *; }
-dontwarn org.signal.libsignal.**
# our stores, called by libsignal's native code through its store interfaces
-keep class app.amend.messenger.core.ratchet.** { *; }

# AGP 9 runs R8 in "strict full mode": a -keep rule no longer keeps a class's no-arg constructor
# by itself. Room (inside WorkManager) creates its generated database with reflection, so without
# this amend 4.14.0 closed on start: NoSuchMethodException WorkDatabase_Impl.<init>.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * implements androidx.startup.Initializer { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }

# Credential Manager finds its Play services provider (Android 13 and older) by class name
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
