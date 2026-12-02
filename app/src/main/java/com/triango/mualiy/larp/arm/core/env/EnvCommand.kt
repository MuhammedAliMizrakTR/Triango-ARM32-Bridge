package com.triango.mualiy.larp.arm.core.env

import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.Shell

/**
 * Builds the `chroot … sh -c '…'` wrapper that redirects `pm`/`am`/`cmd` calls
 * into the 32-bit Android 13 rootfs.  When chroot is disabled the command runs
 * against the host system, which is useful for diagnostics.
 */
fun TriangoSettings.envCommand(command: String): String =
    if (useChroot && environmentRoot.isNotBlank()) {
        "chroot ${Shell.quote(environmentRoot)} /system/bin/sh -c ${Shell.quote(command)}"
    } else {
        command
    }

/** Path **inside** the Triango rootfs. */
fun TriangoSettings.envPath(path: String): String = "$environmentRoot$path"

/** Same path, but only when it is reachable from the host (never chrooted). */
fun TriangoSettings.hostPath(path: String): String = path
