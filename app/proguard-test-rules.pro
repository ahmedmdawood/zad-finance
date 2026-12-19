# Rules for the instrumented test APK when it is minified together with the
# release build (testBuildType = release). The test libraries reference a few
# annotation-only classes that never ship inside the APK, so R8 only needs to be
# told they are absent rather than failing the build over them.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.lang.model.element.**
-dontwarn javax.lang.model.**
-dontwarn com.google.common.**
-dontwarn com.google.auto.value.**
-keep class androidx.tracing.** { *; }
