# Conservative R8 rules: keep every app class and its members because activities,
# JavaScript bridge methods and reflection-free callbacks are reached by name from
# the manifest or WebView; shrink unused library code around them instead.
-keep class com.everythingmoe.app.** { *; }
-keep class com.wireguard.** { *; }
-keep class com.arthenica.** { *; }
-keep class androidx.media3.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,LineNumberTable,SourceFile
-dontwarn **
