package com.triango.mualiy.larp.arm.core.env

import android.content.Context
import com.triango.mualiy.larp.arm.core.arm32.Arm32Engine
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.core.shell.ShellResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Verdict of the real 32-bit execution test. */
enum class Native32Status {
    /** A 32-bit ARM ELF ran natively: the kernel still has AArch32 support. */
    Working,

    /**
     * The kernel refused the ELF (no AArch32 EL0 — Oryon and friends), but the
     * bundled Triango engine executed the very same binary.  arm32 code runs,
     * just translated instead of natively.
     */
    Bridged,

    /** Neither the kernel nor the engine could run it. */
    Unsupported,

    /** The file could not be staged or executed (root, SELinux, I/O). */
    Unknown,
}

data class Native32Result(
    val status: Native32Status = Native32Status.Unknown,
    val detail: String = "",
    val declaredAbi32: String = "",
    val kernelCompat: Boolean = false,
    /** What the Triango engine printed when it ran the same ELF. */
    val engineDetail: String = "",
) {
    val label: String
        get() = when (status) {
            Native32Status.Working -> "32-bit çalışıyor"
            Native32Status.Bridged -> "32-bit köprüde"
            Native32Status.Unsupported -> "32-bit yok"
            Native32Status.Unknown -> "32-bit belirsiz"
        }

    /** True when arm32 binaries can run at all, natively or translated. */
    val usable: Boolean
        get() = status == Native32Status.Working || status == Native32Status.Bridged

    /** True when an emulation engine is doing the work. */
    val emulated: Boolean get() = status == Native32Status.Bridged
}

/**
 * Proves whether this device can execute 32-bit ARM ELF binaries.
 *
 * Property values are not trustworthy on modern flagships: Samsung's 64-bit
 * only builds still expose a stale `abilist32`, while some devices that do not
 * advertise it keep `CONFIG_COMPAT` and happily run arm32 code.  The only
 * reliable answer comes from actually running a tiny static ARM ELF, which is
 * shipped in `assets/triango_probe32` (126 bytes, `write(1, …)` + `exit(0)`).
 */
class Native32Probe(
    private val context: Context,
    private val shell: RootShell,
) {

    suspend fun probe(declaredAbi32: String): Native32Result = withContext(Dispatchers.IO) {
        val staged = ensureStaged()
        if (staged == null) {
            return@withContext Native32Result(
                status = Native32Status.Unknown,
                detail = "32-bit probu hazırlanamadı (varlık okunamadı)",
                declaredAbi32 = declaredAbi32,
            )
        }

        val target = "/data/local/tmp/triango_probe32"
        val push = shell.exec(
            "mkdir -p /data/local/tmp && cp ${Shell.quote(staged.absolutePath)} $target && " +
                "chmod 0755 $target",
        )
        if (!push.ok) {
            return@withContext Native32Result(
                status = Native32Status.Unknown,
                detail = "Probe kopyalanamadı: ${push.firstError()}",
                declaredAbi32 = declaredAbi32,
                kernelCompat = kernelCompat(),
            )
        }

        val run = shell.exec(target, timeoutMs = 10_000)
        val ran = run.stdout.contains("triango32") && run.ok
        shell.exec("rm -f $target")

        // The kernel route is only half the answer: on an Oryon SoC the ELF is
        // refused, yet the bundled engine executes the identical file.  Probe
        // the engine regardless so the UI can say which path is in use.
        val engine = Arm32Engine.probe(context)
        val engineDetail = if (engine.ok) {
            "motor: \"${engine.output}\" (çıkış ${engine.exitCode})"
        } else {
            "motor: ${engine.output}"
        }

        val result = when {
            ran -> Native32Result(
                status = Native32Status.Working,
                detail = "ARM32 ELF çekirdekte çalıştı (AArch32 etkin)",
                declaredAbi32 = declaredAbi32,
                kernelCompat = true,
                engineDetail = engineDetail,
            )

            engine.ok -> Native32Result(
                status = Native32Status.Bridged,
                detail = "Çekirdek ARM32'yi reddetti; Triango motoru aynı ELF'i çalıştırdı",
                declaredAbi32 = declaredAbi32,
                kernelCompat = kernelCompat(),
                engineDetail = engineDetail,
            )

            looksLikeExecRejection(run) -> Native32Result(
                status = Native32Status.Unsupported,
                detail = "Çekirdek reddetti ve motor çalıştıramadı: ${run.firstError()}",
                declaredAbi32 = declaredAbi32,
                kernelCompat = kernelCompat(),
                engineDetail = engineDetail,
            )

            else -> Native32Result(
                status = Native32Status.Unknown,
                detail = "Probe çıktısı okunamadı (${run.exitCode})",
                declaredAbi32 = declaredAbi32,
                kernelCompat = kernelCompat(),
                engineDetail = engineDetail,
            )
        }
        result
    }

    private fun looksLikeExecRejection(run: ShellResult): Boolean {
        val text = (run.stderr + " " + run.stdout).lowercase()
        return listOf(
            "exec format error",
            "cannot execute",
            "permission denied",
            "no such file or directory",
            "not executable",
        ).any { it in text }
    }

    private suspend fun kernelCompat(): Boolean {
        val config = shell.exec("zcat /proc/config.gz 2>/dev/null | grep -E '^CONFIG_COMPAT='").stdout
        if (config.isNotBlank()) return config.contains("=y")
        val archs = shell.exec("cat /proc/sys/kernel/arch 2>/dev/null").stdout.trim()
        return archs.contains("arm") && !archs.contains("aarch64")
    }

    private fun ensureStaged(): File? = runCatching {
        val out = File(context.filesDir, "probe/triango_probe32")
        out.parentFile?.mkdirs()
        context.assets.open("triango_probe32").use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        out.setExecutable(true, false)
        out
    }.getOrNull()
}
