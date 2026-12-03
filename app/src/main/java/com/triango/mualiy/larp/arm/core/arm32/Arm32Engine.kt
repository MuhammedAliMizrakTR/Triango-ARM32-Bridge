package com.triango.mualiy.larp.arm.core.arm32

import android.content.Context
import java.io.File

/**
 * JNI bridge to `libtriango32.so` (nativebridge/engine).
 *
 * This is the part of Triango that makes arm32 code run on a CPU that cannot
 * execute it: the ELF is loaded into a low-4 GB guest arena and executed by an
 * ARM/Thumb interpreter (plus an AArch64 JIT backend), with Linux syscalls
 * emulated in userspace.
 *
 * It runs **inside the app process** — no root, no kernel module, no
 * `/data/local/tmp` staging — so it also works where `execve()` of an EM_ARM
 * ELF is refused by the kernel.
 */
object Arm32Engine {

    private var loaded = false
    private var loadError: String? = null

    /** Loads the library once; returns null on success or the failure reason. */
    @Synchronized
    fun ensureLoaded(): String? {
        if (loaded) return null
        loadError?.let { return it }
        return runCatching {
            System.loadLibrary("triango32")
            loaded = true
            null
        }.getOrElse { t ->
            loadError = "${t.javaClass.simpleName}: ${t.message}"
            loadError
        }
    }

    val isAvailable: Boolean get() = ensureLoaded() == null

    /** Human-readable engine description for the diagnostics screen. */
    fun info(): String {
        val err = ensureLoaded()
        return if (err != null) "motor yüklenemedi ($err)" else nativeInfo()
    }

    /**
     * Executes the bundled 126-byte ARM32 ELF and returns what it printed.
     *
     * The same file is also `exec`'d as root by [com.triango.mualiy.larp.arm.core.env.Native32Probe];
     * comparing the two results is what distinguishes "the kernel can do it"
     * from "Triango can do it".
     */
    fun probe(context: Context): Arm32RunResult {
        val err = ensureLoaded()
        if (err != null) return Arm32RunResult(false, "motor yüklenemedi: $err", -1)
        val file = stageProbe(context) ?: return Arm32RunResult(false, "probe yazılamadı", -1)
        val raw = runCatching { nativeProbe(file.absolutePath) }
            .getOrElse { return Arm32RunResult(false, "JNI hatası: ${it.message}", -1) }
        val parts = raw.split('|')
        return if (parts.firstOrNull() == "OK") {
            Arm32RunResult(true, parts.getOrElse(2) { "triango32" }.trim(), 0)
        } else {
            Arm32RunResult(false, raw.removePrefix("FAIL|"), -1)
        }
    }

    /** Runs any arm32 static ELF; returns its exit code (or -1). */
    fun run(path: String, args: List<String> = emptyList()): Int {
        if (ensureLoaded() != null) return -1
        return runCatching { nativeRun(path, args.toTypedArray(), null) }.getOrDefault(-1)
    }

    private fun stageProbe(context: Context): File? = runCatching {
        val out = File(context.filesDir, "probe/triango_probe32")
        out.parentFile?.mkdirs()
        context.assets.open("triango_probe32").use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        out.setReadable(true, true)
        out
    }.getOrNull()

    // --------------------------------------------------------------- native

    private external fun nativeProbe(path: String): String
    private external fun nativeRun(path: String, args: Array<String>, sink: String?): Int
    private external fun nativeInfo(): String
}

/** Result of an emulated execution. */
data class Arm32RunResult(
    val ok: Boolean,
    val output: String,
    val exitCode: Int,
)
