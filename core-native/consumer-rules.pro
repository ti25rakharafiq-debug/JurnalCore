-keep class com.jurnalcore.nativeengine.NativeBridge { *; }
-keep class com.jurnalcore.nativeengine.NativeBlock { *; }
-keep class com.jurnalcore.nativeengine.NativeEngineException { *; }
-keep interface com.jurnalcore.nativeengine.NativeProgressListener { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
