# R8 rules: app code is shrunk and renamed. Keep only what the framework or WebView
# reaches by name: the application class, the WebView JavaScript bridges, the enum
# helpers and the bundled libraries. Component classes named in the manifest
# (activities, services, receivers, providers) are kept by the rules build.ps1 writes
# from the linked manifest (build/manifest-rules.pro).
-keep class com.everythingmoe.app.MoeApp
-keepclasseswithmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.wireguard.** { *; }
-keep class com.arthenica.** { *; }
-keep class androidx.media3.** { *; }
# The saved-files FileProvider is named in the manifest and uses static inner classes;
# R8 must keep the class and its helpers so the framework can create it.
-keep class androidx.core.content.FileProvider { *; }
-keep class androidx.core.content.FileProvider$* { *; }
# PdfBox picks its encryption handler class by name when a PDF is opened or saved.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-dontwarn org.bouncycastle.**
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
-allowaccessmodification
-dontwarn **
-optimizationpasses 5
