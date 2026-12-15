# Release build is shrunk with R8 (isMinifyEnabled = true).
# Firebase, Glance, Health Connect and AndroidX ship their own rules; these cover what they don't.

# Credential Manager finds its Play-services provider by reflection
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# Widget buttons: Glance creates the callback classes by name
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# WorkManager creates workers by class name
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }

# Keep line numbers in crash reports in Play Console, but hide the original file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
