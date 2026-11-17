# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\Android\sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}
-keep class !kz.qurity.mdm.legacy.**{ *; }
-keep class kz.qurity.mdm.legacy.sdk.UpdateError {*;}

# Glide 4.x
# Не удалять сгенерированную реализацию AppGlideModule и классы интеграции с OkHttp.
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-keep class com.bumptech.glide.GeneratedAppGlideModuleImpl { *; }
-keep class com.bumptech.glide.integration.okhttp3.** { *; }
-dontwarn com.bumptech.glide.**
-dontwarn okhttp3.**
# Glide использует рефлексию для поиска AppGlideModule по аннотации @GlideModule
-keep @com.bumptech.glide.annotation.GlideModule class * extends com.bumptech.glide.module.AppGlideModule
