# Keep line numbers so crash reports from release builds stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# The app parses JSON with the platform org.json API and builds X11 protocol packets by hand,
# so no reflection-based keep rules are needed. XZ for Java has optional references to
# classes that do not exist on Android.
-dontwarn org.tukaani.xz.**
