# androidx.pdf keeps its document model in a sandboxed service process.
-keep class androidx.pdf.** { *; }
-dontwarn androidx.pdf.**

# Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * implements androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**
-keep class com.pdfshelf.data.** { *; }

# WorkManager Workers
-keep class com.pdfshelf.work.PdfSyncWorker { *; }
-keep public class * extends androidx.work.Worker { *; }
-keep public class * extends androidx.work.CoroutineWorker { *; }
-keep public class * extends androidx.work.ListenableWorker { *; }
-keepclassmembers class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# DataStore
-keepclassmembers class androidx.datastore.preferences.core.** { *; }

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.coroutines.** {
    volatile <fields>;
}

# Compose & Lifecycle
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class androidx.compose.material3.** { *; }
