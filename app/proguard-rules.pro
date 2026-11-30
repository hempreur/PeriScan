# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.periscang20.app.**$$serializer { *; }
-keepclassmembers class com.periscang20.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.periscang20.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
