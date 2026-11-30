# Preserve JNI entrypoints and callback classes invoked from native code
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.luxlunae.glk.controller.GLKController { *; }
-keep class com.luxlunae.glk.controller.GLKEvent { *; }
-keep class com.luxlunae.glk.model.GLKModel { *; }
-keep class com.luxlunae.glk.model.GLKDate { *; }
-keep class com.luxlunae.glk.model.GLKTime { *; }
-keep class com.luxlunae.glk.model.TADSBannerInfo { *; }
