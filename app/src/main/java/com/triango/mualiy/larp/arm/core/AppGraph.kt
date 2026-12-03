package com.triango.mualiy.larp.arm.core

import android.app.Application
import com.triango.mualiy.larp.arm.core.backup.BackupRepository
import com.triango.mualiy.larp.arm.core.env.EnvironmentProbe
import com.triango.mualiy.larp.arm.core.env.Native32Probe
import com.triango.mualiy.larp.arm.core.env.RuntimeBootstrapper
import com.triango.mualiy.larp.arm.core.env.RuntimeInstaller
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.launch.FullscreenController
import com.triango.mualiy.larp.arm.core.pkg.ApkInstaller
import com.triango.mualiy.larp.arm.core.pkg.PackageActions
import com.triango.mualiy.larp.arm.core.pkg.PackageRepository
import com.triango.mualiy.larp.arm.core.settings.SettingsStore
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.transfer.AppTransfer

/**
 * Hand-rolled service locator.
 *
 * A DI framework would add a build dependency for no benefit in a single-module
 * app; everything here is stateless apart from [SettingsStore] and [JobRunner],
 * so a plain lazy graph is enough and keeps the APK small.
 */
class AppGraph(app: Application) {

    /** Application context, for services that need it outside a composable. */
    val context: Application = app

    val settings = SettingsStore(app)

    val shell = RootShell()

    private fun currentSettings() = settings.settings.value

    private val native32 = Native32Probe(app, shell)

    val environment = EnvironmentProbe(shell, currentSettings(), native32)

    val bootstrapper = RuntimeBootstrapper(shell) { currentSettings() }

    val installer = RuntimeInstaller(app, shell) { currentSettings() }

    val packages = PackageRepository(app, shell) { currentSettings() }

    val actions = PackageActions(app, shell, { currentSettings() }, packages::isProtected)

    val apkInstaller = ApkInstaller(app, shell) { currentSettings() }

    val backups = BackupRepository(app, shell) { currentSettings() }

    val transfer = AppTransfer(app, shell) { currentSettings() }

    val fullscreen = FullscreenController(app, shell) { currentSettings() }

    fun jobRunner(scope: kotlinx.coroutines.CoroutineScope) = JobRunner(scope)
}
