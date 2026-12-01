-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.tvaroh.terminal.** {
    *** Companion;
}
-keepclasseswithmembers class com.tvaroh.terminal.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# jsoup: optional dependencies that are not present on Android
-dontwarn org.jspecify.annotations.**
-dontwarn com.google.re2j.**
-keeppackagenames org.jsoup.nodes

# Glance creates ActionCallbacks reflectively via their no-arg constructor.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }
# WorkManager creates workers reflectively (also covered by its consumer rules; kept explicit).
-keep class com.tvaroh.terminal.work.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
