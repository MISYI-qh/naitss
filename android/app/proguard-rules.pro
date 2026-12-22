# JNI memanggil metode ini lewat nama; jangan diubah atau dibuang.
-keep class com.misyi.naitss.NativeCore { *; }
-keep interface com.misyi.naitss.NativeBridge { *; }
-keep class * implements com.misyi.naitss.NativeBridge { *; }
