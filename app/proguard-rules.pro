# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class app.spotted.** {
    *** Companion;
}
-keepclasseswithmembers class app.spotted.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.spotted.**$$serializer { *; }
# Seeker Connect / Mobile Wallet Adapter
-keep class com.solana.** { *; }
-keep class com.solanamobile.** { *; }
-keep class com.funkatronics.** { *; }
-dontwarn org.slf4j.**
-dontwarn com.google.errorprone.annotations.**
# WorkManager's Room database is created reflectively.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.WorkDatabase_Impl { <init>(); }
