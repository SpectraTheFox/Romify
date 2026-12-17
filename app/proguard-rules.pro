# kotlinx.serialization: keep generated serializers for our models
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class dev.spectrathefox.romify.** {
    *** Companion;
}
-keepclasseswithmembers class dev.spectrathefox.romify.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.spectrathefox.romify.**$$serializer { *; }

# Retrofit service interfaces
-keep,allowobfuscation interface dev.spectrathefox.romify.data.api.RommApi
-keepattributes Signature, Exceptions
