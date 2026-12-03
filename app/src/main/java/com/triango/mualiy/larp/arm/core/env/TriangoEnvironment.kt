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
    /** True once the Android 13 userland (`system/bin/linker`, `build.prop`) is in place. */
    val runtimeInstalled: Boolean = false,
    val environmentApiLevel: Int = 0,
    val environmentAbi: String = "",
    val hostAbiList: String = "",
    val declaredAbi32: String = "",
    val native32: Native32Result = Native32Result(),
    val chrootEnabled: Boolean = false,
    val busybox: Boolean = false,
    val tarAvailable: Boolean = false,
    val loopMount: Boolean = false,
    val freeBytes: Long = -1,
    val notes: List<String> = emptyList(),
) {
    /** Root + a usable Android 13 userland inside the Triango root. */
    val ready: Boolean get() = rootAccess && rootfsPresent && runtimeInstalled

    /**
     * arm32 binaries can run: either natively (kernel AArch32) or through the
     * bundled Triango engine (translation).
     */
    val canRun32Bit: Boolean get() = native32.usable

    /** True when the kernel needs the engine to run arm32 code. */
    val needsBridge: Boolean get() = native32.emulated
}

class EnvironmentProbe(
    private val shell: RootShell,
    private val settings: TriangoSettings,
    private val native32Probe: Native32Probe,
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
        val declared32 = shell.exec("getprop ro.product.cpu.abilist32").stdout.trim()

        // The userland is "installed" only when a 32-bit linker and build.prop
        // exist inside the root; an empty directory tree is not a runtime.
        val linker = shell.exec(
            "test -e ${Shell.quote("$rootfs/system/bin/linker")} && echo linker; " +
                "test -e ${Shell.quote("$rootfs/system/bin/linker64")} && echo linker64; " +
                "test -e ${Shell.quote("$rootfs/system/build.prop")} && echo prop",
        ).stdout
        val runtimeInstalled = linker.contains("linker") && linker.contains("prop")

        val envApi = if (runtimeInstalled) {
            shell.exec("grep -m1 'ro.build.version.sdk=' ${Shell.quote("$rootfs/system/build.prop")}")
                .stdout.substringAfter('=', "").trim().toIntOrNull() ?: 0
        } else {
            0
        }
        val envAbi = if (runtimeInstalled) {
            shell.exec("grep -m1 'ro.product.cpu.abi=' ${Shell.quote("$rootfs/system/build.prop")}")
                .stdout.substringAfter('=', "").trim()
        } else {
            ""
        }

        val native32 = native32Probe.probe(declared32)
        val tar = shell.exec("command -v tar || toybox --list | grep -qx tar && echo toybox-tar").stdout.trim()
        val busybox = shell.exec("command -v busybox").stdout.isNotBlank()
        val loop = shell.exec("test -e /dev/block/loop0 && echo loop || echo noloop").stdout.contains("loop")
        val free = shell.exec("df -k ${Shell.quote(rootfs)} 2>/dev/null | tail -n 1")
            .stdout.trim().split(Regex("\\s+")).getOrNull(3)?.toLongOrNull()?.times(1024) ?: -1

        val notes = buildList {
            if (!rootfsOk) add("Triango kök dizini ($rootfs) bulunamadı; kurulum gerekli.")
            else if (!runtimeInstalled) add("Android 13 32-bit userland henüz kurulmadı.")
            if (runtimeInstalled && envApi > 0) {
                add("Ortam hazır: Android $envApi · armeabi-v7a kullanıcı alanı.")
            }
            if (runtimeInstalled && envApi != 0 && envApi != 33) {
                add("Ortam API $envApi bildiriyor, hedef Android 13 (API 33).")
            }
            if (native32.status == Native32Status.Bridged) {
                add(
                    "Çekirdek 32-bit kodu yürütemiyor; Triango motoru aynı ARM32 ELF'i çevirerek " +
                        "çalıştırdı (${native32.engineDetail}).",
                )
            }
            if (native32.status == Native32Status.Unsupported) {
                add(
                    "Ne çekirdek ne de Triango motoru ARM32 ELF çalıştıramadı: ${native32.detail}",
                )
            }
            if (native32.status == Native32Status.Unknown) {
                add("32-bit testi tamamlanamadı: ${native32.detail}")
            }
        }

        return EnvironmentSnapshot(
            rootAccess = true,
            rootManager = manager,
            rootfsPath = rootfs,
            rootfsPresent = rootfsOk,
            runtimeInstalled = runtimeInstalled,
            environmentApiLevel = envApi,
            environmentAbi = envAbi,
            hostAbiList = hostAbi,
            declaredAbi32 = declared32,
            native32 = native32,
            chrootEnabled = settings.useChroot,
            busybox = busybox,
            tarAvailable = tar.isNotBlank(),
            loopMount = loop,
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
