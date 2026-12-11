# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.colabnative.**$$serializer { *; }
-keepclassmembers class dev.colabnative.** {
    *** Companion;
}
# AppAuth
-keep class net.openid.appauth.** { *; }
