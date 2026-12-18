# Conservative R8 rules: keep every app class and its members because activities,
# JavaScript bridge methods and reflection-free callbacks are reached by name from
# the manifest or WebView; shrink unused library code around them instead.
-keep class com.everythingmoe.app.** { *; }
-keep class com.wireguard.** { *; }
-keep class com.arthenica.** { *; }
-keep class androidx.media3.** { *; }
# Archive readers: 7z and rar look up enum tables and codecs by name, so R8 must not
# rename or strip their classes.
-keep class org.tukaani.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class com.github.junrar.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,LineNumberTable,SourceFile
-dontwarn **
