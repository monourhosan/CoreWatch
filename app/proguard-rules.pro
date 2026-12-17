# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.corewatch.companion.**$$serializer { *; }
-keepclassmembers class com.corewatch.companion.** { *** Companion; }
