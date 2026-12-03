# Crossbeat Wear release rules.
# Wire-generated protocol messages are read reflectively by Wire's runtime adapters.
-keep class dev.crossbeat.protocol.v1.** { *; }
# Components named in the manifest are kept by AGP; services bound by the system by class name too.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
