# Room entities and WorkManager workers are kept by their own consumer rules.
-keep class com.relayon.app.forward.** extends androidx.work.ListenableWorker { <init>(...); }
