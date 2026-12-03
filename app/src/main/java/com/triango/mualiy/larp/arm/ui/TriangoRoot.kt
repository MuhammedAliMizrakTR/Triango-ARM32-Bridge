package com.triango.mualiy.larp.arm.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.triango.mualiy.larp.arm.core.model.BackupEntry
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.ui.components.JobSheet
import com.triango.mualiy.larp.arm.ui.screens.AppDetailSheet
import com.triango.mualiy.larp.arm.ui.screens.BackupScreen
import com.triango.mualiy.larp.arm.ui.screens.HomeScreen
import com.triango.mualiy.larp.arm.ui.screens.SettingsScreen
import com.triango.mualiy.larp.arm.ui.screens.TransferScreen
import com.triango.mualiy.larp.arm.ui.viewmodel.AppViewModel

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Triango", Icons.Rounded.Android),
    Transfer("Aktarım", Icons.Rounded.SystemUpdate),
    Backup("Yedek", Icons.Rounded.History),
    Settings("Ayarlar", Icons.Rounded.Settings),
}

@Composable
fun TriangoRoot(viewModel: AppViewModel) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    val environment by viewModel.environment.collectAsStateWithLifecycle()
    val transfer by viewModel.transfer.collectAsStateWithLifecycle()
    val backup by viewModel.backup.collectAsStateWithLifecycle()
    val settingsState by viewModel.settings.collectAsStateWithLifecycle()
    val job by viewModel.job.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var detail by remember { mutableStateOf<PackageInfo?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { viewModel.loadApps() }
    LaunchedEffect(tab) {
        when (tab) {
            Tab.Transfer -> viewModel.loadTransferCandidates()
            Tab.Backup -> viewModel.loadBackups()
            else -> Unit
        }
    }
    LaunchedEffect(Unit) {
        viewModel.toasts.collect { message ->
            snackbar.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            icon = { Icon(entry.icon, contentDescription = entry.label) },
                            label = { Text(entry.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            when (tab) {
                Tab.Home -> HomeScreen(
                    state = home,
                    environment = environment,
                    runtimeVariant = settingsState.settings.runtimeVariant,
                    job = job,
                    onVariant = { viewModel.setRuntimeVariant(it) },
                    onAutoResume = { v -> viewModel.updateSettings { it.copy(autoResume = v) } },
                    onAutoFinishFromCache = { v -> viewModel.updateSettings { it.copy(autoFinishFromCache = v) } },
                    onKeepAwake = { v -> viewModel.updateSettings { it.copy(keepAwake = v) } },
                    onInstallRuntime = { viewModel.installRuntime(settingsState.settings.runtimeVariant) },
                    onReinstallFromCache = viewModel::reinstallRuntimeFromCache,
                    backups = backup.entries.map { it.packageName }.toSet(),
                    onRefresh = { viewModel.loadApps(force = true) },
                    onQueryChange = viewModel::setQuery,
                    onOpenApp = { detail = it },
                    onSort = viewModel::setSort,
                    onShowSystem = viewModel::setShowSystem,
                    onOpenSettings = { tab = Tab.Settings },
                    onOpenTransfer = { tab = Tab.Transfer },
                    onOpenBackup = { tab = Tab.Backup },
                )

                Tab.Transfer -> TransferScreen(
                    state = transfer,
                    onQuery = viewModel::setTransferQuery,
                    onMethod = viewModel::setTransferMethod,
                    onShowSystem = viewModel::setTransferShowSystem,
                    onOnly32Bit = viewModel::setTransferOnly32Bit,
                    onSelect = viewModel::selectTransferTarget,
                    onStart = viewModel::startTransfer,
                    onPickUris = viewModel::addPickedApkUris,
                    onClearPicked = viewModel::clearPickedApks,
                    onInstallPicked = viewModel::installPickedApks,
                )

                Tab.Backup -> BackupScreen(
                    state = backup,
                    backupRoot = settingsState.settings.backupRoot,
                    onBackup = viewModel::backupApp,
                    onRestore = viewModel::restoreBackup,
                    onDelete = viewModel::deleteBackup,
                    onIncludeApk = viewModel::setIncludeApk,
                )

                Tab.Settings -> SettingsScreen(
                    settings = settingsState.settings,
                    environment = environment,
                    probing = settingsState.probing,
                    onTheme = viewModel::setThemeMode,
                    onDynamicColor = viewModel::setDynamicColor,
                    onAccent = viewModel::setAccent,
                    onChroot = viewModel::setUseChroot,
                    onFullscreen = viewModel::setAutoFullscreen,
                    onRunDiagnostics = viewModel::runDiagnostics,
                    onPrepareEnvironment = viewModel::prepareEnvironment,
                    onInstallRuntime = { viewModel.installRuntime(settingsState.settings.runtimeVariant) },
                    onReinstallFromCache = viewModel::reinstallRuntimeFromCache,
                    onVariant = { viewModel.setRuntimeVariant(it) },
                    onAutoResume = { v -> viewModel.updateSettings { it.copy(autoResume = v) } },
                    onAutoFinishFromCache = { v -> viewModel.updateSettings { it.copy(autoFinishFromCache = v) } },
                    onKeepAwake = { v -> viewModel.updateSettings { it.copy(keepAwake = v) } },
                )
            }
        }
    }

    val current = detail
    val context = androidx.compose.ui.platform.LocalContext.current
    if (current != null) {
        AppDetailSheet(
            app = current,
            backups = backup.entries,
            autoFullscreen = settingsState.settings.autoFullscreenLegacy,
            onDismiss = { detail = null },
            onLaunch = { fullscreen ->
                viewModel.openLaunchPad(current, context, fullscreen)
                detail = null
            },
            onForceStop = { viewModel.forceStop(current) },
            onClearCache = { viewModel.clearCache(current) },
            onClearData = {
                viewModel.clearData(current)
                detail = null
            },
            onUninstall = {
                viewModel.uninstall(current)
                detail = null
            },
            onExportApk = { viewModel.exportApk(current) },
            onBackup = { viewModel.backupApp(current) },
            onRestore = { entry -> restoreTo(viewModel, entry, current) },
            onToggleFullscreen = { viewModel.setAutoFullscreen(!settingsState.settings.autoFullscreenLegacy) },
        )
    }

    JobSheet(
        job = job,
        onDismiss = { viewModel.jobRunner.clear() },
        onCancel = { viewModel.jobRunner.cancel() },
    )
}

private fun restoreTo(viewModel: AppViewModel, entry: BackupEntry, app: PackageInfo) {
    viewModel.restoreBackup(entry, app)
}
