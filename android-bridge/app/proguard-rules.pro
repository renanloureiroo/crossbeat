# Crossbeat Bridge release rules.
# Wire-generated protocol messages.
-keep class dev.crossbeat.protocol.v1.** { *; }
# Samsung Health Data SDK: parcelables, Gson models and reflective lookups inside the AAR.
-keep class com.samsung.android.sdk.health.** { *; }
-keep interface com.samsung.android.sdk.health.** { *; }
-dontwarn com.samsung.android.sdk.health.**
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
