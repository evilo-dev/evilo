# libwasmline.so resolves these Kotlin callbacks by name and descriptor via JNI.
-keepclassmembers class * implements crow.wasmline.internal.bridge.WasmlineHostDispatcher {
    public byte[] dispatch(java.lang.String, byte[]);
}
-keepclassmembers class crow.wasmline.internal.component.WasmlineComponentHostDispatcher {
    public byte[] dispatch(java.lang.String, java.lang.String, byte[]);
}
-keepclassmembers class crow.wasmline.JniRawImportDispatcher {
    public byte[] dispatchRaw(java.lang.String, java.lang.String, byte[]);
}
