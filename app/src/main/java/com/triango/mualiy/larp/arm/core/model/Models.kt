package com.triango.mualiy.larp.arm.core.model

import java.io.File

/** One application as seen by the package manager of a given world. */
data class PackageInfo(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val uid: Int,
    val apkPaths: List<String>,
    val lastUpdateTime: Long,
    val abi: String,
    val minSdk: Int,
    val targetSdk: Int,
    val installedSince: Long,
    /** True when the package is installed in the 32-bit Triango environment. */
    val inEnvironment: Boolean,
    val inHost: Boolean,
    /**
     * True for `com.android.*`, `com.google.android.*`, `android` … — those
     * belong to Android 13 itself and must never be uninstalled or wiped.
     */
    val isProtected: Boolean = false,
    /** Sum of `du` for the data dir; -1 when unknown (needs root). */
    val dataBytes: Long = -1,
) {
    val primaryApk: String? get() = apkPaths.firstOrNull()
    val hasSplits: Boolean get() = apkPaths.size > 1
    val world: World
        get() = when {
            inEnvironment && inHost -> World.Both
            inEnvironment -> World.Triango
            else -> World.Host
        }

    /** 32-bit apps are the whole point of the bridge, so flag them. */
    val is32Bit: Boolean get() = abi.startsWith("arm") && ("v7" in abi || "v8a" == abi.takeLast(3)) || abi == "x86"

    val displaySubtitle: String
        get() = buildString {
            append(packageName)
            versionName?.takeIf { it.isNotBlank() }?.let { append(" · v").append(it) }
            if (dataBytes > 0) {
                append(" · ")
                append(com.triango.mualiy.larp.arm.core.shell.Shell.humanBytes(dataBytes))
            }
        }
}

enum class World { Triango, Host, Both }

/** A stored app-data archive. */
data class BackupEntry(
    val id: String,
    val packageName: String,
    val label: String,
    val createdAt: Long,
    val sizeBytes: Long,
    val archivePath: String,
    val includedApk: Boolean,
    val abi: String,
    val versionName: String?,
    val format: String = ArchiveFormat.TAR_GZ,
    val notes: String = "",
) {
    val file: File get() = File(archivePath)
    val isMissing: Boolean get() = !file.exists()
}

object ArchiveFormat {
    const val TAR_GZ = "tar.gz"
    const val TAR = "tar"
}

/** A single step in a long-running job, shown live in the UI. */
data class JobStep(
    val label: String,
    val state: StepState = StepState.Pending,
    val detail: String = "",
)

enum class StepState { Pending, Running, Done, Failed, Skipped }

/** Live state of a job (transfer, backup, restore, uninstall …). */
data class JobState(
    val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val running: Boolean = false,
    val finished: Boolean = false,
    val success: Boolean = false,
    val steps: List<JobStep> = emptyList(),
    val log: List<String> = emptyList(),
    val error: String? = null,
) {
    val progress: Float
        get() = if (steps.isEmpty()) 0f
        else steps.count { it.state == StepState.Done || it.state == StepState.Skipped } / steps.size.toFloat()

    val currentStep: String
        get() = steps.firstOrNull { it.state == StepState.Running }?.label
            ?: steps.lastOrNull { it.state == StepState.Done }?.label.orEmpty()
}

/** Static description of the two transfer methods, used by the UI cards. */
enum class TransferMethod(val requiresData: Boolean) {
    /** Copy the installed APK(s) and re-install them in Triango. */
    Apk(requiresData = false),

    /** Copy the APK(s) plus the whole data directory of the host app. */
    MainSystem(requiresData = true),
}

/** Result of a destructive package action. */
data class ActionResult(
    val success: Boolean,
    val message: String,
    val detail: String = "",
)
