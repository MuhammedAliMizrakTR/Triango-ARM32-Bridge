package com.triango.mualiy.larp.arm.core.env

import com.triango.mualiy.larp.arm.core.job.JobFailure
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Creates the on-device skeleton of the 32-bit Android 13 root filesystem.
 *
 * What this **does**:
 *  - creates the directory layout under [TriangoSettings.environmentRoot],
 *  - bind-mounts `proc`, `sys`, `dev` from the host so the chroot has working
 *    pseudo filesystems (idempotent: an already-mounted path is skipped),
 *  - verifies that `tar` exists and that the rootfs is writable,
 *  - writes a `.triango-env` marker with the creation timestamp.
 *
 * What this **does not** do: it does not download or modify a system image and
 * it never writes outside the Triango root.  The Android 13 system payload
 * (`system/`, `data/app`, …) is supplied by the user's own rootfs package; the
 * bootstrap only guarantees that the surrounding structure and the mounts are
 * correct, which is what `pm`/`am` need to run inside the chroot.
 */
class RuntimeBootstrapper(
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    val steps: List<String> = listOf(
        "Kök dizin oluşturuluyor",
        "Alt dizinler hazırlanıyor",
        "Sanal dosya sistemleri bağlanıyor",
        "Araçlar denetleniyor",
        "Ortam imzalanıyor",
    )

    suspend fun prepare(session: JobRunner.Session) = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val root = settings.environmentRoot

        session.step(0, root)
        val mk = shell.exec("mkdir -p ${Shell.quote(root)} && chmod 0755 ${Shell.quote(root)}")
        if (!mk.ok) throw JobFailure("Kök dizin oluşturulamadı: ${mk.firstError()}")

        session.step(1)
        val dirs = listOf(
            "system", "data/data", "data/app", "data/local/tmp", "dev", "proc", "sys",
            "tmp/transfer", "backups", "log",
        )
        val mkDirs = shell.exec(
            dirs.joinToString(" && ") { "mkdir -p ${Shell.quote("$root/$it")}" } +
                " && chmod 0755 ${Shell.quote("$root/tmp")} ${Shell.quote("$root/log")} && " +
                "chmod 0700 ${Shell.quote("$root/backups")}",
        )
        if (!mkDirs.ok) throw JobFailure("Alt dizinler oluşturulamadı: ${mkDirs.firstError()}")
        session.log("Dizinler: ${dirs.joinToString(", ")}")

        session.step(2)
        val mounts = listOf("proc" to "/proc", "sysfs" to "/sys", "devtmpfs" to "/dev")
        mounts.forEach { (fstype, target) ->
            val path = "$root$target"
            val mounted = shell.exec("mountpoint -q ${Shell.quote(path)}").ok
            if (mounted) {
                session.log("$path zaten bağlı")
            } else {
                val r = shell.exec(
                    "mount -t $fstype ${Shell.quote(fstype)} ${Shell.quote(path)} || " +
                        "mount --bind ${Shell.quote(target)} ${Shell.quote(path)}",
                )
                if (r.ok) session.log("$path bağlandı ($fstype)")
                else session.log("$path bağlanamadı: ${r.firstError()}")
            }
        }

        session.step(3)
        val tar = shell.exec("command -v tar || toybox --list | grep -qx tar").stdout
        if (tar.isBlank()) {
            session.log("Uyarı: tar bulunamadı; yedekleme çalışmayabilir")
        } else {
            session.log("tar: ${tar.trim().lineSequence().first()}")
        }
        val api = shell.exec(settings.envCommand("getprop ro.build.version.sdk")).stdout.trim()
        session.log("Ortam API: ${api.ifBlank { "bilinmiyor" }}")
        if (api.isNotBlank() && api != "33") {
            session.log("Not: hedef Android 13 (API 33), ortam API $api bildiriyor")
        }

        session.step(4)
        val marker = "$root/.triango-env"
        val stamp = System.currentTimeMillis()
        val write = shell.exec(
            "printf 'createdAt=%s\\napi=%s\\nlayout=neutral\\n' $stamp ${Shell.quote(api)} > ${Shell.quote(marker)} && " +
                "chmod 0644 ${Shell.quote(marker)}",
        )
        if (!write.ok) throw JobFailure("Ortam imzalanamadı: ${write.firstError()}")
        session.log("Ortam hazır: $marker")
    }

    /** Unmounts the bind mounts created by [prepare] (used on uninstall). */
    suspend fun teardown(): Boolean = withContext(Dispatchers.IO) {
        val root = settingsProvider().environmentRoot
        val r = shell.exec(
            listOf("/dev", "/proc", "/sys").joinToString(" ; ") {
                "umount ${Shell.quote("$root$it")} 2>/dev/null"
            },
        )
        r.ok
    }
}
