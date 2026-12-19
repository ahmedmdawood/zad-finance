# ===== ZAD release rules (R8 / ProGuard) =====
#
# ZAD looks up several things by name at runtime: Room's generated database
# implementation, the 12 home-screen widget providers, the AlarmManager and SMS
# broadcast receivers, and the secrets/gifts state objects. R8 must not rename or
# remove them, or the app installs and then crashes on the first widget update.
#
# Nothing here changes behaviour. It only tells R8 what the Android framework and
# Room expect to find under its original name.

# ---------- Room ----------
# The generated *_Impl class is instantiated reflectively by Room.databaseBuilder().
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.ahmed.zad.ZadDatabase_Impl { *; }
-keepclassmembers class com.ahmed.zad.ZadDatabase_Impl { *; }
# Entities and DAOs: Room reads their annotations and column metadata by name.
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers @androidx.room.Entity class * { <init>(); *; }
# Room ships its own consumer rules; these cover the pieces it resolves reflectively.
-keepclassmembers class * extends androidx.room.RoomDatabase { public <init>(); }
-dontwarn androidx.room.paging.**

# ---------- Home-screen widgets (12 providers + the keypad key receiver) ----------
# The launcher instantiates these from the manifest and calls the AppWidget callbacks.
-keep class com.ahmed.zad.ZadWidgetProvider { *; }
-keep class * extends com.ahmed.zad.ZadWidgetProvider { *; }
-keep class com.ahmed.zad.WidgetKeyReceiver { *; }
-keep class com.ahmed.zad.WidgetPreset { *; }
-keepclassmembers class * extends android.appwidget.AppWidgetProvider {
    public void onUpdate(android.content.Context, android.appwidget.AppWidgetManager, int[]);
    public void onDeleted(android.content.Context, int[]);
    public void onEnabled(android.content.Context);
    public void onDisabled(android.content.Context);
    public void onReceive(android.content.Context, android.content.Intent);
}

# ---------- Broadcast receivers, services and activities started by the system ----------
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.app.Service { *; }
-keep class com.ahmed.zad.ZadAlarmReceiver { *; }
-keep class com.ahmed.zad.SmsReceiver { *; }
-keep class com.ahmed.zad.MainActivity { *; }
-keep class com.ahmed.zad.QuickExpenseActivity { *; }

# ---------- Secrets (50) and gifts (4) ----------
# Their progress counters are read and written through these data classes; the
# text and order of the list itself is compile-time data, so it is safe to shrink
# the strings, but the state objects must keep their fields.
-keep class com.ahmed.zad.ZadSecret { *; }
-keep class com.ahmed.zad.AppLifeStats { *; }
-keepclassmembers enum * { *; }
-keep class com.ahmed.zad.SecretGroup { *; }
-keep class com.ahmed.zad.SecretKind { *; }

# ---------- Kotlin standard library ----------
# The release device tests run with an instrumented APK that is minified against
# this app's mapping, so any stdlib member the tests call but the app never uses
# is missing at runtime (kotlin.LazyKt was the first one). Keeping the stdlib
# unshrunk costs a few hundred KB and keeps the shipped build testable on a real
# device. It is third-party code, so nothing of ZAD's own logic is exposed.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }

# ---------- androidx.tracing ----------
# Called by the instrumentation runner that drives the release device tests.
-keep class androidx.tracing.** { *; }

# ---------- Kotlin / Android defaults ----------
-keepattributes Signature,InnerClasses,EnclosingMethod,AnnotationDefault,*Annotation*
-keepclassmembers class kotlin.Metadata { public <methods>; }
-dontwarn kotlinx.coroutines.**
-dontwarn org.jetbrains.annotations.**

# Keep line numbers so a stack trace from a real device still points at the code.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Annotation-only types that are referenced but never packaged (some come in
# through the test libraries when the instrumented APK is minified too).
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.lang.model.element.**
-dontwarn javax.lang.model.**
-dontwarn com.google.common.**
-dontwarn com.google.auto.value.**
