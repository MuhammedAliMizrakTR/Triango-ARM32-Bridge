package com.triango.mualiy.larp.arm.core.pkg

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads installed applications from both worlds.
 *
 *  - Host list  → [PackageManager] of the running system.
 *  - Triango list → `pm list packages` inside the chroot, because the 32-bit
 *    environment has its own package manager database.
 */
class PackageRepository(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    private val pm: PackageManager get() = context.packageManager

    /** Packages installed on the host system (transfer source). */
    suspend fun hostPackages(includeSystem: Boolean, includeSelf: Boolean = false): List<PackageInfo> =
        withContext(Dispatchers.IO) {
            pm.getInstalledApplications(PackageManager.GET_META_DATA).mapNotNull { ai ->
                val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
                if (!includeSystem && isSystem) return@mapNotNull null
                if (!includeSelf && isSelf(ai.packageName)) return@mapNotNull null
                toInfo(ai)
            }.sortedBy { it.label.lowercase() }
        }

    /** Packages installed inside the Triango environment (management target). */
    suspend fun environmentPackages(includeSystem: Boolean): List<PackageInfo> =
        withContext(Dispatchers.IO) {
            val settings = settingsProvider()
            val result = shell.exec(
                environmentCommand(settings, "pm list packages ${if (includeSystem) "-s -3" else "-3"}"),
                timeoutMs = 60_000,
            )
            if (!result.ok) return@withContext emptyList()
            val names = result.stdoutLines()
                .mapNotNull { line -> line.substringAfter("package:", "").trim().ifBlank { null } }
                .distinct()
                .filterNot { isSelf(it) }
            if (names.isEmpty()) return@withContext emptyList()
            // One dumpsys per package is slow, so pass everything in a single
            // loop and only keep the fields we need.
            val script = names.joinToString(" ; ") { pkg ->
                "echo @@${pkg}; dumpsys package ${Shell.quote(pkg)} | " +
                    "grep -E 'versionName=|versionCode=|lastUpdateTime=|codePath=|primaryCpuAbi=|targetSdk=' | head -8"
            }
            val dump = shell.exec(environmentCommand(settings, script), timeoutMs = 180_000)
            parseDump(names, dump.stdout, includeSystem)
        }

    /** Maps environment package names to their data directory size. */
    suspend fun measureEnvironmentUsage(packages: List<PackageInfo>): Map<String, Long> {
        if (packages.isEmpty()) return emptyMap()
        val settings = settingsProvider()
        val dir = if (settings.useChroot) "${settings.environmentRoot}/data/data" else "/data/data"
        val result = shell.exec("du -sk $dir 2>/dev/null", timeoutMs = 120_000)
        if (!result.ok) return emptyMap()
        return result.stdoutLines().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) return@mapNotNull null
            val kb = parts[0].toLongOrNull() ?: return@mapNotNull null
            parts[1].substringAfterLast('/') to kb * 1024
        }.toMap()
    }

    /**
     * Merges both worlds so the home screen can show "installed here / also on
     * the host" in one row.  Environment apps win because they are the ones the
     * app manages; labels come from the host package manager when available.
     */
    fun merge(
        environment: List<PackageInfo>,
        host: List<PackageInfo>,
        usage: Map<String, Long>,
    ): List<PackageInfo> {
        val hostByName = host.associateBy { it.packageName }
        return environment.map { pkg ->
            val hostMatch = hostByName[pkg.packageName]
            pkg.copy(
                inHost = hostMatch != null,
                label = hostMatch?.label?.takeIf { it.isNotBlank() } ?: pkg.label,
                abi = hostMatch?.abi?.takeIf { it.isNotBlank() } ?: pkg.abi,
                targetSdk = if (pkg.targetSdk == 0) hostMatch?.targetSdk ?: 0 else pkg.targetSdk,
                minSdk = if (pkg.minSdk == 0) hostMatch?.minSdk ?: 0 else pkg.minSdk,
                dataBytes = usage[pkg.packageName] ?: -1,
                isProtected = pkg.isProtected || isProtected(pkg.packageName),
            )
        }.sortedBy { it.label.lowercase() }
    }

    /** True for the packages that make up Android 13 itself. */
    fun isProtected(packageName: String): Boolean =
        packageName == "android" ||
            packageName.startsWith("com.android.") ||
            packageName.startsWith("com.google.android.") ||
            packageName.startsWith("android.") ||
            packageName in PROTECTED_EXTRA

    private fun isSelf(packageName: String): Boolean =
        packageName == context.packageName || packageName.startsWith(context.packageName + ".")

    private fun environmentCommand(settings: TriangoSettings, command: String): String =
        if (settings.useChroot) {
            "chroot ${Shell.quote(settings.environmentRoot)} /system/bin/sh -c ${Shell.quote(command)}"
        } else {
            command
        }

    private fun parseDump(names: List<String>, stdout: String, includeSystem: Boolean): List<PackageInfo> {
        val entries = linkedMapOf<String, MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        stdout.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("@@") -> {
                    val m = mutableMapOf<String, String>()
                    entries[line.removePrefix("@@").trim()] = m
                    current = m
                }
                current != null && '=' in line -> {
                    val key = line.substringBefore('=').trim().substringAfterLast(' ')
                    val value = line.substringAfter('=').trim()
                    current?.putIfAbsent(key, value)
                }
            }
        }
        return names.map { pkg ->
            val m = entries[pkg].orEmpty()
            val codePath = m["codePath"]?.takeIf { it.isNotBlank() }
            PackageInfo(
                packageName = pkg,
                label = pkg.substringAfterLast('.'),
                versionName = m["versionName"],
                versionCode = m["versionCode"]?.substringBefore(' ')?.toLongOrNull() ?: 0L,
                isSystem = !includeSystem || isProtected(pkg),
                isEnabled = true,
                uid = -1,
                apkPaths = listOfNotNull(codePath),
                lastUpdateTime = m["lastUpdateTime"]?.toLongOrNull() ?: 0L,
                abi = m["primaryCpuAbi"].orEmpty().takeUnless { it == "null" }.orEmpty(),
                minSdk = 0,
                targetSdk = m["targetSdk"]?.toIntOrNull() ?: 0,
                installedSince = 0L,
                inEnvironment = true,
                inHost = false,
                isProtected = isProtected(pkg),
            )
        }
    }

    private fun toInfo(ai: ApplicationInfo): PackageInfo {
        val label = runCatching { pm.getApplicationLabel(ai).toString() }
            .getOrDefault(ai.packageName.substringAfterLast('.'))
        var versionName: String? = null
        var versionCode = 0L
        var firstInstall = 0L
        var lastUpdate = 0L
        var minSdk = 0
        var abi = ""
        runCatching {
            val info = pm.getPackageInfo(ai.packageName, 0)
            versionName = info.versionName
            versionCode = info.longVersionCode
            firstInstall = info.firstInstallTime
            lastUpdate = info.lastUpdateTime
            minSdk = info.applicationInfo?.minSdkVersion ?: 0
            abi = primaryAbi(info.applicationInfo)
        }
        return PackageInfo(
            packageName = ai.packageName,
            label = label,
            versionName = versionName,
            versionCode = versionCode,
            isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            isEnabled = ai.enabled,
            uid = ai.uid,
            apkPaths = apkPaths(ai),
            lastUpdateTime = lastUpdate,
            abi = abi.ifBlank { primaryAbi(ai) },
            minSdk = minSdk,
            targetSdk = ai.targetSdkVersion,
            installedSince = firstInstall,
            inEnvironment = false,
            inHost = true,
            isProtected = isProtected(ai.packageName),
        )
    }

    /**
     * `ApplicationInfo.primaryCpuAbi` is not part of the public SDK on recent
     * API levels, so fall back to the native library directory (…/lib/arm) and
     * finally to the device ABI list.
     */
    private fun primaryAbi(ai: ApplicationInfo?): String {
        if (ai == null) return ""
        runCatching {
            val field = ApplicationInfo::class.java.getField("primaryCpuAbi")
            (field.get(ai) as? String)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        ai.nativeLibraryDir?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { return it }
        return ""
    }

    private fun apkPaths(ai: ApplicationInfo): List<String> {
        val paths = mutableListOf<String>()
        ai.sourceDir?.let { paths += it }
        ai.splitSourceDirs?.let { paths += it.toList() }
        return paths.distinct()
    }

    private companion object {
        val PROTECTED_EXTRA = setOf(
            "com.android.settings",
            "com.android.systemui",
            "com.android.phone",
            "com.android.shell",
        )
    }
}
