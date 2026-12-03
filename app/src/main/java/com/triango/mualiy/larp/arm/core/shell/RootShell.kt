package com.triango.mualiy.larp.arm.core.shell

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Result of one shell invocation. */
data class ShellResult(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
) {
    val ok: Boolean get() = exitCode == 0 && !timedOut

    fun stdoutLines(): List<String> = stdout.lineSequence().filter { it.isNotBlank() }.toList()

    fun firstError(): String = when {
        timedOut -> "komut zaman aşımına uğradı"
        stderr.isNotBlank() -> stderr.lineSequence().first { it.isNotBlank() }.trim()
        stdout.isNotBlank() -> stdout.lineSequence().last { it.isNotBlank() }.trim()
        else -> "çıkış kodu $exitCode"
    }

    override fun toString(): String = buildString {
        append("$ ")
        append(command)
        append("\n[exit=").append(exitCode).append(if (timedOut) ", timeout" else "").append("]\n")
        if (stdout.isNotBlank()) append(stdout.trimEnd()).append('\n')
        if (stderr.isNotBlank()) append("stderr: ").append(stderr.trimEnd()).append('\n')
    }
}

/**
 * The single choke point for privileged execution.
 *
 * The neutral design never touches `/system`, never loads a kernel object and
 * never patches properties; it only runs ordinary Android shell tools
 * (`pm`, `am`, `cmd`, `dumpsys`, `tar`, `cp`) as root, either directly on the
 * host or inside the Triango 32-bit Android 13 environment.
 *
 * Every command is written by the app from a fixed template — no raw user input
 * is ever concatenated into a shell string without [Shell.quote].
 */
class RootShell(
    private val suBinary: String = "su",
) {

    suspend fun exec(
        command: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        asRoot: Boolean = true,
    ): ShellResult = withContext(Dispatchers.IO) {
        val full = if (asRoot) "$suBinary -c ${Shell.quote(command)}" else "sh -c ${Shell.quote(command)}"
        runProcess(full, command, timeoutMs)
    }

    /** Runs a script that was written to [scriptFile] (used for multi-step jobs). */
    suspend fun execScript(scriptFile: File, timeoutMs: Long = LONG_TIMEOUT_MS): ShellResult =
        withContext(Dispatchers.IO) {
            val cmd = "sh ${Shell.quote(scriptFile.absolutePath)}"
            runProcess("$suBinary -c ${Shell.quote(cmd)}", cmd, timeoutMs)
        }

    suspend fun canRunRoot(): Boolean = exec("id -u", timeoutMs = 8_000).let { r ->
        r.ok && r.stdout.trim() == "0"
    }

    private fun runProcess(spawn: String, display: String, timeoutMs: Long): ShellResult {
        return try {
            val process = ProcessBuilder("/system/bin/sh", "-c", spawn)
                .redirectErrorStream(false)
                .start()
            process.outputStream.close()
            val out = StringBuilder()
            val err = StringBuilder()
            val outReader = Thread { process.inputStream.bufferedReader().forEachLine { out.appendLine(it) } }
            val errReader = Thread { process.errorStream.bufferedReader().forEachLine { err.appendLine(it) } }
            outReader.start()
            errReader.start()
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            }
            outReader.join(2_000)
            errReader.join(2_000)
            ShellResult(
                command = display,
                exitCode = if (finished) process.exitValue() else -1,
                stdout = out.toString(),
                stderr = err.toString(),
                timedOut = !finished,
            )
        } catch (t: Throwable) {
            ShellResult(display, -1, "", t.message ?: t::class.java.simpleName)
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 25_000L
        const val LONG_TIMEOUT_MS = 15 * 60_000L
    }
}

object Shell {

    /** POSIX single-quote escaping. */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Quotes only when needed so logs stay readable. */
    fun softQuote(value: String): String =
        if (value.isNotEmpty() && value.all { it.isLetterOrDigit() || it in "-_./:=@," }) value
        else quote(value)

    fun humanBytes(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
    }

    fun shortPackage(pkg: String): String = pkg.substringAfterLast('.')
}
