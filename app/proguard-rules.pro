# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in $ANDROID_HOME/tools/proguard/proguard-android.txt

# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# JNI contract: JNI looks these names up directly and constructs NativeFrame.
-keep class cl.frabarz.hacam.camera.RustBridge { *; }
-keep class cl.frabarz.hacam.camera.NativeFrame { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
