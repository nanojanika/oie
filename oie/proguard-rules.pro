-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ee.nano.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class ee.nano.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ee.nano.**$$serializer { *; }

-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault, EnclosingMethod
-keep interface ee.nano.data.remote.*ApiService { *; }
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response

-keep @androidx.room3.Entity class ee.nano.domain.model.** { *; }
-keep class * extends androidx.room3.RoomDatabase { <init>(); }
