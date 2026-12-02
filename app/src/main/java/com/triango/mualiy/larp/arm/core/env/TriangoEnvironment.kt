package com.triango.mualiy.larp.arm.core.env

import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.core.shell.ShellResult

/**
 * Describes *where* privileged commands run.
 *
 * Two worlds exist:
 *  - HOST:  the everyday Android system (64-bit, API 36 on the target device).
 *  - TRIANGO: the 32-bit Android 13 rootfs that this app manages.
 *
 * Nothing in this class modifies the host.  When [TriangoSettings.useChroot]
 * is on, `pm`, `am` and friends are executed with `chroot` into the Triango
 * rootfs so exactly the packages of the 32-bit environment are addressed.
 */
data class EnvironmentSnapshot(
    val rootAccess: Boolean = false,
    val rootManager: String = "—",
    val rootfsPath: String = "",
    val rootfsPresent: Boolean = false,
    val environmentApiLevel: Int = 0,
    val environmentAbi: String = "",
    val hostAbiList: String = "",
    val supports32BitRuntime: Boolean = false,
    val chrootEnabled: Boolean = false,
    val busybox: Boolean = false,
    val tarAvailable: Boolean = false,
    val freeBytes: Long = -1,
    val notes: List<String> = emptyList(),
) {
    val ready: Boolean get() = rootAccess && rootfsPresent
}

class EnvironmentProbe(
    private val shell: RootShell,
    private val settings: TriangoSettings,
) {

    /** Executes [command] in the Triango environment when chroot is enabled. */
    fun wrap(command: String): String =
        if (settings.useChroot && settings.environmentRoot.isNotBlank()) {
            buildString {
                append("chroot ").append(Shell.quote(settings.environmentRoot))
                append(" /system/bin/sh -c ").append(Shell.quote(command))
            }
        } else {
            command
        }

    /**
     * Command that addresses the host system even when chroot is enabled.
     * `su` already forks a root shell in the initial mount namespace, so no
     * `nsenter` gymnastics are needed; the helper only documents the intent at
     * call sites.
     */
    fun host(command: String): String = command

    suspend fun probe(): EnvironmentSnapshot {
        val root = shell.exec("id -u")
        val rootOk = root.ok && root.stdout.trim() == "0"
        if (!rootOk) {
            return EnvironmentSnapshot(
                rootAccess = false,
                notes = listOf("Root kabuğu açılamadı: ${root.firstError()}"),
            )
        }

        val manager = detectRootManager()
        val rootfs = settings.environmentRoot
        val rootfsOk = shell.exec("test -d ${Shell.quote(rootfs)} && echo yes").stdout.contains("yes")

        val hostAbi = shell.exec("getprop ro.product.cpu.abilist").stdout.trim()
        val supported = shell.exec("getprop ro.product.cpu.abilist32").stdout.trim()
        val envProps = if (rootfsOk) {
            shell.exec(wrap("getprop ro.build.version.sdk; getprop ro.product.cpu.abi"))
        } else {
            ShellResult("getprop", 1, "", "rootfs yok")
        }
        val envLines = envProps.stdoutLines()
        val envApi = envLines.getOrNull(0)?.toIntOrNull() ?: 0
        val envAbi = envLines.getOrNull(1).orEmpty()
        val tar = shell.exec("command -v tar || toybox --list | grep -qx tar && echo toybox-tar").stdout.trim()
        val busybox = shell.exec("command -v busybox").stdout.isNotBlank()
        val free = shell.exec("df -k ${Shell.quote(rootfs)} 2>/dev/null | tail -n 1")
            .stdout.trim().split(Regex("\\s+")).getOrNull(3)?.toLongOrNull()?.times(1024) ?: -1

        val supports32 = supported.split(',').any { it.trim().startsWith("armeabi") } ||
            hostAbi.split(',').any { it.trim().startsWith("armeabi") }

        val notes = buildList {
            if (!rootfsOk) add("Triango kök dizini ($rootfs) bulunamadı; ortam henüz kurulmamış.")
            if (envApi != 0 && envApi != 33) add("Ortam API $envApi bildiriyor, hedef Android 13 (API 33).")
            if (!supports32) add("Cihaz 32-bit ABI bildirmiyor; eski uygulamalar çalışmayabilir.")
        }

        return EnvironmentSnapshot(
            rootAccess = true,
            rootManager = manager,
            rootfsPath = rootfs,
            rootfsPresent = rootfsOk,
            environmentApiLevel = envApi,
            environmentAbi = envAbi,
            hostAbiList = hostAbi,
            supports32BitRuntime = supports32,
            chrootEnabled = settings.useChroot,
            busybox = busybox,
            tarAvailable = tar.isNotBlank(),
            freeBytes = free,
            notes = notes,
        )
    }

    private suspend fun detectRootManager(): String {
        val magisk = shell.exec("command -v magisk").stdout.isNotBlank()
        val kernelsu = shell.exec("test -d /data/adb/ksu && echo ksu").stdout.contains("ksu")
        val apatch = shell.exec("test -d /data/adb/ap && echo ap").stdout.contains("ap")
        return when {
            kernelsu -> "KernelSU"
            apatch -> "APatch"
            magisk -> "Magisk"
            else -> "Bilinmeyen (su)"
        }
    }
}
