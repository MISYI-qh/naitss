package com.misyi.naitss

/**
 * Yang dipanggil balik oleh inti Rust (lewat JNI, berdasarkan nama metode).
 * Metode bertipe String boleh mengembalikan teks berawalan "!ERR:" untuk menandakan gagal.
 */
interface NativeBridge {
    fun observe(): String
    fun perform(action: String): String
    fun confirm(reason: String, action: String): Boolean
    fun ask(question: String): String?
    fun notify(event: String)
    fun http(request: String): String
}

object NativeCore {
    init {
        System.loadLibrary("naitss_jni")
    }

    @JvmStatic
    external fun nativeRun(config: String, task: String, bridge: NativeBridge): String

    @JvmStatic
    external fun nativeCancel()
}
