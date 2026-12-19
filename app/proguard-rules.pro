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

# ---------- Classes the release device tests need ----------
# The instrumented APK is minified separately from the app, and R8 renames these
# in the app, so the test process cannot resolve them by their original names.
# The list is generated from the test APK (every androidx type it references that
# the app no longer defines), not guessed, and keeping them costs about 70 KB
# because they are small helpers rather than the big UI libraries.
-keep class androidx.annotation.CheckResult { *; }
-keep class androidx.annotation.ChecksSdkIntAtLeast { *; }
-keep class androidx.annotation.DoNotInline { *; }
-keep class androidx.annotation.GuardedBy { *; }
-keep class androidx.annotation.NonNull { *; }
-keep class androidx.annotation.Nullable { *; }
-keep class androidx.annotation.RequiresApi { *; }
-keep class androidx.annotation.RestrictTo { *; }
-keep class androidx.annotation.RestrictTo$Scope { *; }
-keep class androidx.annotation.VisibleForTesting { *; }
-keep class androidx.compose.runtime.Applier { *; }
-keep class androidx.compose.runtime.Composable { *; }
-keep class androidx.compose.runtime.ComposableInferredTarget { *; }
-keep class androidx.compose.runtime.ComposableTarget { *; }
-keep class androidx.compose.runtime.ComposablesKt { *; }
-keep class androidx.compose.runtime.CompositionLocal { *; }
-keep class androidx.compose.runtime.CompositionLocalKt { *; }
-keep class androidx.compose.runtime.MonotonicFrameClock { *; }
-keep class androidx.compose.runtime.MonotonicFrameClock$DefaultImpls { *; }
-keep class androidx.compose.runtime.RecomposeScopeImplKt { *; }
-keep class androidx.compose.runtime.ScopeUpdateScope { *; }
-keep class androidx.compose.runtime.SnapshotStateKt { *; }
-keep class androidx.compose.runtime.Stable { *; }
-keep class androidx.compose.runtime.Updater { *; }
-keep class androidx.compose.runtime.internal.ComposableLambda { *; }
-keep class androidx.compose.runtime.internal.ComposableLambdaKt { *; }
-keep class androidx.compose.runtime.internal.StabilityInferred { *; }
-keep class androidx.compose.runtime.saveable.SaveableStateRegistry { *; }
-keep class androidx.compose.runtime.saveable.SaveableStateRegistry$Entry { *; }
-keep class androidx.compose.runtime.snapshots.Snapshot { *; }
-keep class androidx.compose.runtime.snapshots.Snapshot$Companion { *; }
-keep class androidx.compose.ui.ComposedModifierKt { *; }
-keep class androidx.compose.ui.geometry.Offset { *; }
-keep class androidx.compose.ui.geometry.Offset$Companion { *; }
-keep class androidx.compose.ui.geometry.OffsetKt { *; }
-keep class androidx.compose.ui.geometry.RectKt { *; }
-keep class androidx.compose.ui.graphics.AndroidImageBitmap_androidKt { *; }
-keep class androidx.compose.ui.graphics.ImageBitmap { *; }
-keep class androidx.compose.ui.input.key.Key { *; }
-keep class androidx.compose.ui.input.key.Key$Companion { *; }
-keep class androidx.compose.ui.input.key.Key_androidKt { *; }
-keep class androidx.compose.ui.layout.AlignmentLine { *; }
-keep class androidx.compose.ui.layout.LayoutCoordinatesKt { *; }
-keep class androidx.compose.ui.layout.LayoutInfo { *; }
-keep class androidx.compose.ui.layout.LayoutModifierKt { *; }
-keep class androidx.compose.ui.platform.InfiniteAnimationPolicy { *; }
-keep class androidx.compose.ui.platform.InfiniteAnimationPolicy$DefaultImpls { *; }
-keep class androidx.compose.ui.platform.PlatformTextInputInterceptor { *; }
-keep class androidx.compose.ui.platform.PlatformTextInputMethodRequest { *; }
-keep class androidx.compose.ui.platform.PlatformTextInputSession { *; }
-keep class androidx.compose.ui.platform.ViewRootForTest { *; }
-keep class androidx.compose.ui.platform.ViewRootForTest$Companion { *; }
-keep class androidx.compose.ui.platform.WindowRecomposerFactory { *; }
-keep class androidx.compose.ui.semantics.CustomAccessibilityAction { *; }
-keep class androidx.compose.ui.semantics.SemanticsConfigurationKt { *; }
-keep class androidx.compose.ui.semantics.SemanticsOwnerKt { *; }
-keep class androidx.compose.ui.text.font.FontFamilyResolver_androidKt { *; }
-keep class androidx.compose.ui.text.input.ImeAction { *; }
-keep class androidx.compose.ui.text.input.ImeAction$Companion { *; }
-keep class androidx.compose.ui.unit.AndroidDensity_androidKt { *; }
-keep class androidx.compose.ui.unit.Constraints { *; }
-keep class androidx.compose.ui.unit.Constraints$Companion { *; }
-keep class androidx.compose.ui.unit.ConstraintsKt { *; }
-keep class androidx.compose.ui.unit.DensityKt { *; }
-keep class androidx.compose.ui.unit.Dp { *; }
-keep class androidx.compose.ui.unit.Dp$Companion { *; }
-keep class androidx.compose.ui.unit.DpRect { *; }
-keep class androidx.compose.ui.unit.IntSizeKt { *; }
-keep class androidx.compose.ui.util.MathHelpersKt { *; }
-keep class androidx.compose.ui.window.DialogWindowProvider { *; }
-keep class androidx.concurrent.futures.CallbackToFutureAdapter { *; }
-keep class androidx.concurrent.futures.CallbackToFutureAdapter$Completer { *; }
-keep class androidx.concurrent.futures.CallbackToFutureAdapter$Resolver { *; }
-keep class androidx.concurrent.futures.DirectExecutor { *; }
-keep class androidx.core.os.ConfigurationCompat { *; }
-keep class androidx.core.os.LocaleListCompat { *; }
-keep class androidx.core.view.ViewConfigurationCompat { *; }
-keep class androidx.lifecycle.ViewTreeLifecycleOwner { *; }
-keep class androidx.room.Room { *; }
-keep class androidx.room.RoomDatabase { *; }
-keep class androidx.room.RoomDatabase$PrepackagedDatabaseCallback { *; }
-keep class androidx.room.RoomOpenHelper { *; }
-keep class androidx.room.RoomOpenHelper$Delegate { *; }
-keep class androidx.room.migration.AutoMigrationSpec { *; }
-keep class androidx.room.migration.Migration { *; }
-keep class androidx.room.util.FtsTableInfo { *; }
-keep class androidx.room.util.FtsTableInfo$Companion { *; }
-keep class androidx.room.util.TableInfo { *; }
-keep class androidx.room.util.TableInfo$Companion { *; }
-keep class androidx.room.util.ViewInfo { *; }
-keep class androidx.room.util.ViewInfo$Companion { *; }
-keep class androidx.sqlite.db.SupportSQLiteOpenHelper { *; }
-keep class androidx.sqlite.db.SupportSQLiteOpenHelper$Configuration { *; }
-keep class androidx.sqlite.db.SupportSQLiteOpenHelper$Configuration$Builder { *; }
-keep class androidx.sqlite.db.SupportSQLiteOpenHelper$Configuration$Companion { *; }
-keep class androidx.sqlite.db.SupportSQLiteOpenHelper$Factory { *; }
-keep class androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory { *; }
