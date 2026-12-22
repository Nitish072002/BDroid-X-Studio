# Chaquopy: a minimal ProGuard configuration.
# See https://chaquo.com/chaquopy/doc/current/android.html#proguard.

-keep class com.chaquo.python.** { *; }
-keep class com.chaquo.python.runtime.** { *; }

# Shizuku
-keep class com.example.bd2modmanager.service.ShizukuFileService { *; }

# Gson: preserve generic signatures for TypeToken
-keepattributes Signature
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Keep data model classes used with Gson serialization
-keep class com.example.bd2modmanager.data.model.** { *; }
-keep class com.example.bd2modmanager.IFileService** { *; }
-keep class com.example.bd2modmanager.IExportReader** { *; }
-keep class com.example.bd2modmanager.ICacheSink** { *; }
-keep class com.example.bd2modmanager.ITransferWorker** { *; }
