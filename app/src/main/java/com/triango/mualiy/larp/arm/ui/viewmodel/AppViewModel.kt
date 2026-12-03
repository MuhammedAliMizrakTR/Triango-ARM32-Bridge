package com.triango.mualiy.larp.arm.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triango.mualiy.larp.arm.core.AppGraph
import com.triango.mualiy.larp.arm.core.env.EnvironmentSnapshot
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.model.ActionResult
import com.triango.mualiy.larp.arm.core.model.BackupEntry
import com.triango.mualiy.larp.arm.core.model.JobState
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.SortOrder
import com.triango.mualiy.larp.arm.core.model.TransferMethod
import com.triango.mualiy.larp.arm.core.pkg.PickedApk
import com.triango.mualiy.larp.arm.core.settings.RuntimeVariant
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val apps: List<PackageInfo> = emptyList(),
    val query: String = "",
    val showSystem: Boolean = false,
    val sort: SortOrder = SortOrder.Name,
    val error: String? = null,
) {
    val filtered: List<PackageInfo>
        get() {
            val q = query.trim().lowercase()
            val base = apps.filter { showSystem || !it.isProtected }
                .filter {
                    q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.contains(q)
                }
            return when (sort) {
                SortOrder.Name -> base.sortedBy { it.label.lowercase() }
                SortOrder.Updated -> base.sortedByDescending { it.lastUpdateTime }
                SortOrder.BackupSize -> base.sortedByDescending { it.dataBytes }
            }
        }
}

data class TransferUiState(
    val hostApps: List<PackageInfo> = emptyList(),
    val envApps: Set<String> = emptySet(),
    val loading: Boolean = true,
    val query: String = "",
    val method: TransferMethod = TransferMethod.Apk,
    val selected: PackageInfo? = null,
    val showSystem: Boolean = false,
    /** APKs chosen with the system file picker, installed as-is. */
    val pickedApks: List<PickedApk> = emptyList(),
    val installing: Boolean = false,
    /** Show only packages that also ship 32-bit code — the ones that will run. */
    val only32Bit: Boolean = false,
) {
    val filtered: List<PackageInfo>
        get() {
            val q = query.trim().lowercase()
            return hostApps
                .filter { showSystem || !it.isSystem }
                .filter { !only32Bit || it.is32Bit || it.abi.isBlank() }
                .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.contains(q) }
        }
}

data class BackupUiState(
    val loading: Boolean = true,
    val entries: List<BackupEntry> = emptyList(),
    val apps: List<PackageInfo> = emptyList(),
    val includeApk: Boolean = true,
)

data class SettingsUiState(
    val settings: TriangoSettings = TriangoSettings.Default,
    val environment: EnvironmentSnapshot = EnvironmentSnapshot(),
    val probing: Boolean = true,
    val message: String? = null,
)

class AppViewModel(private val graph: AppGraph) : ViewModel() {

    private val _environment = MutableStateFlow(EnvironmentSnapshot())
    val environment: StateFlow<EnvironmentSnapshot> = _environment.asStateFlow()

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()

    private val _transfer = MutableStateFlow(TransferUiState())
    val transfer: StateFlow<TransferUiState> = _transfer.asStateFlow()

    private val _backup = MutableStateFlow(BackupUiState())
    val backup: StateFlow<BackupUiState> = _backup.asStateFlow()

    private val _settings = MutableStateFlow(SettingsUiState())
    val settings: StateFlow<SettingsUiState> = _settings.asStateFlow()

    val jobRunner: JobRunner = graph.jobRunner(viewModelScope)
    val job: StateFlow<JobState?> = jobRunner.state

    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts: SharedFlow<String> = _toasts.asSharedFlow()

    init {
        viewModelScope.launch {
            graph.settings.settings.collect { s ->
                _settings.value = _settings.value.copy(settings = s)
                _home.value = _home.value.copy(sort = s.sortOrder, showSystem = _home.value.showSystem)
            }
        }
        refreshEnvironment()
        viewModelScope.launch {
            // Give the first probe a moment, then continue an interrupted setup.
            kotlinx.coroutines.delay(1_500)
            autoResumeSetup()
        }
    }

    // ---------------------------------------------------------------- environment

    fun refreshEnvironment() {
        viewModelScope.launch {
            _settings.value = _settings.value.copy(probing = true)
            val snapshot = graph.environment.probe()
            _environment.value = snapshot
            _settings.value = _settings.value.copy(environment = snapshot, probing = false)
            if (!snapshot.rootAccess) {
                _toasts.emit("Root erişimi yok — Magisk/KernelSU/APatch üzerinden izin verin")
            }
        }
    }

    // ---------------------------------------------------------------------- home

    fun loadApps(force: Boolean = false) {
        if (_home.value.loading.not() && !force && _home.value.apps.isNotEmpty()) return
        viewModelScope.launch {
            _home.value = if (force) _home.value.copy(refreshing = true) else _home.value.copy(loading = true)
            runCatching {
                val env = graph.packages.environmentPackages(includeSystem = true)
                val host = graph.packages.hostPackages(includeSystem = true)
                val usage = graph.packages.measureEnvironmentUsage(env)
                graph.packages.merge(env, host, usage)
            }.onSuccess { merged ->
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.triango.mualiy.larp.arm.ui.components.prewarmIcons(
                        graph.context,
                        merged.map { it.packageName },
                    )
                }
                _home.value = _home.value.copy(apps = merged, loading = false, refreshing = false, error = null)
            if (_backup.value.apps.isEmpty()) _backup.value = _backup.value.copy(apps = merged)
            }.onFailure { t ->
                _home.value = _home.value.copy(
                    loading = false,
                    refreshing = false,
                    error = t.message ?: "Uygulama listesi alınamadı",
                )
            }
        }
    }

    fun setQuery(query: String) {
        _home.value = _home.value.copy(query = query)
    }

    fun setShowSystem(show: Boolean) {
        _home.value = _home.value.copy(showSystem = show)
        graph.settings.update { it.copy(showSystemApps = show) }
    }

    fun setSort(sort: SortOrder) {
        _home.value = _home.value.copy(sort = sort)
        graph.settings.update { it.copy(sortOrder = sort) }
    }

    // ------------------------------------------------------------------- actions

    fun forceStop(pkg: PackageInfo) = simple("${pkg.label} durduruluyor") {
        graph.actions.forceStop(pkg)
    }

    fun clearCache(pkg: PackageInfo) = simple("${pkg.label} önbelleği siliniyor") {
        graph.actions.clearCache(pkg)
    }

    fun clearData(pkg: PackageInfo) = simple("${pkg.label} verileri siliniyor") {
        graph.actions.clearData(pkg)
    }

    fun uninstall(pkg: PackageInfo) = simple("${pkg.label} kaldırılıyor") {
        graph.actions.uninstall(pkg).also { if (it.success) loadApps(force = true) }
    }

    fun exportApk(pkg: PackageInfo) = simple("${pkg.label} APK dışa aktarılıyor") {
        graph.actions.exportApk(pkg)
    }

    fun launch(pkg: PackageInfo, fullscreen: Boolean = true) = simple("${pkg.label} başlatılıyor") {
        if (fullscreen) {
            val r = graph.fullscreen.launchFullscreen(pkg.packageName)
            ActionResult(r.success, if (r.success) "${pkg.label} tam ekran başlatıldı" else r.message, r.detail)
        } else {
            val r = graph.fullscreen.plainLaunch(pkg.packageName)
            ActionResult(r.success, if (r.success) "${pkg.label} başlatıldı" else r.message)
        }
    }

    /** Opens the branded launch pad, which then starts the app full screen. */
    fun openLaunchPad(pkg: PackageInfo, context: android.content.Context, fullscreen: Boolean = true) {
        val intent = android.content.Intent(
            context,
            com.triango.mualiy.larp.arm.ui.launch.LaunchPadActivity::class.java,
        )
            .putExtra(com.triango.mualiy.larp.arm.ui.launch.LaunchPadActivity.EXTRA_PACKAGE, pkg.packageName)
            .putExtra(com.triango.mualiy.larp.arm.ui.launch.LaunchPadActivity.EXTRA_LABEL, pkg.label)
            .putExtra(com.triango.mualiy.larp.arm.ui.launch.LaunchPadActivity.EXTRA_FULLSCREEN, fullscreen)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { toast("Başlatma ekranı açılamadı: ${it.message}") }
    }

    /** Applies / clears the persistent immersive fix for legacy apps. */
    fun toggleFullscreenFix(enabled: Boolean) {
        graph.settings.update { it.copy(autoFullscreenLegacy = enabled) }
        viewModelScope.launch {
            val result = if (enabled) {
                graph.fullscreen.applyPersistentImmersive()
            } else {
                graph.fullscreen.clearImmersive()
            }
            _toasts.emit(result.message)
        }
    }

    fun clearImmersive() {
        viewModelScope.launch {
            val r = graph.fullscreen.clearImmersive()
            _toasts.emit(r.message)
        }
    }

    private fun simple(label: String, block: suspend () -> ActionResult) {
        viewModelScope.launch {
            _toasts.emit(label)
            val result = runCatching { block() }.getOrElse {
                ActionResult(false, label + " başarısız", it.message.orEmpty())
            }
            _toasts.emit(if (result.success) result.message else "${result.message}: ${result.detail}")
            refreshEnvironment()
        }
    }

    // ------------------------------------------------------------------ transfer

    fun loadTransferCandidates() {
        viewModelScope.launch {
            _transfer.value = _transfer.value.copy(loading = true)
            val host = runCatching { graph.packages.hostPackages(includeSystem = true) }.getOrDefault(emptyList())
            val env = runCatching { graph.packages.environmentPackages(includeSystem = true) }
                .getOrDefault(emptyList())
                .map { it.packageName }
                .toSet()
            _transfer.value = _transfer.value.copy(hostApps = host, envApps = env, loading = false)
        }
    }

    fun setTransferQuery(q: String) {
        _transfer.value = _transfer.value.copy(query = q)
    }

    fun setTransferMethod(method: TransferMethod) {
        _transfer.value = _transfer.value.copy(method = method)
    }

    fun setTransferShowSystem(show: Boolean) {
        _transfer.value = _transfer.value.copy(showSystem = show)
    }

    fun setTransferOnly32Bit(only: Boolean) {
        _transfer.value = _transfer.value.copy(only32Bit = only)
    }

    fun selectTransferTarget(pkg: PackageInfo?) {
        _transfer.value = _transfer.value.copy(selected = pkg)
    }

    /** Describes the URIs returned by the system file picker and stores them. */
    fun addPickedApkUris(uris: List<android.net.Uri>) {
        viewModelScope.launch {
            val described = runCatching {
                uris.map { graph.apkInstaller.describe(it) }
            }.getOrElse {
                toast("APK okunamadı: ${it.message}")
                emptyList()
            }
            _transfer.value = _transfer.value.copy(pickedApks = described)
        }
    }

    fun clearPickedApks() {
        _transfer.value = _transfer.value.copy(pickedApks = emptyList())
    }

    /** Installs the picked APK(s) into the Triango environment. */
    fun installPickedApks() {
        val apks = _transfer.value.pickedApks
        if (apks.isEmpty()) {
            toast("Önce bir APK seçin")
            return
        }
        _transfer.value = _transfer.value.copy(installing = true)
        jobRunner.run(
            title = "APK kuruluyor",
            subtitle = apks.first().displayName,
            steps = graph.apkInstaller.steps,
        ) {
            graph.apkInstaller.install(apks, this)
            _transfer.value = _transfer.value.copy(pickedApks = emptyList(), installing = false)
            loadTransferCandidates()
            loadApps(force = true)
            "APK kuruldu"
        }
    }

    // ------------------------------------------------------------- installer

    /** One-tap: download + verify + extract + place the Android 13 32-bit runtime. */
    fun installRuntime(variant: RuntimeVariant) {
        graph.settings.update {
            it.copy(
                runtimeVariant = variant,
                runtimeImageUrl = variant.armUrl,
                autoResume = true,
            )
        }
        runInstallerJob(variant, auto = false)
    }

    /**
     * The "user pressed nothing" path: if a previous setup was interrupted (or
     * the image is already on disk), continue it without asking again.
     *
     * Called from `init` and whenever the app returns to the foreground, so a
     * killed process — the launcher, a reboot, a dead battery — never leaves the
     * user with a half-installed environment.
     */
    fun autoResumeSetup() {
        if (jobRunner.isBusy) return
        val s = graph.settings.settings.value
        val env = _environment.value
        if (env.ready) return
        val hasCachedImage = cachedImageBytes() > 0
        if (!s.autoResume && !(s.autoFinishFromCache && hasCachedImage)) return
        if (env.runtimeInstalled && !hasCachedImage) return
        runInstallerJob(s.runtimeVariant, auto = true)
    }

    private fun cachedImageBytes(): Long {
        val dir = java.io.File(graph.settings.settings.value.downloadDir)
        return dir.listFiles()?.filter { it.name.endsWith(".zip") }?.sumOf { it.length() } ?: 0L
    }

    private fun runInstallerJob(variant: RuntimeVariant, auto: Boolean) {
        val steps = graph.installer.steps
        jobRunner.run(
            title = if (auto) "Kurulum sürüyor" else "Android 13 32-bit ortamı kuruluyor",
            subtitle = if (auto) "Kaldığı yerden devam ediyor" else variant.label,
            steps = steps,
        ) {
            val session = this
            val wake = acquireWakeLock()
            try {
                // The installer advances the step labels itself; the callback is
                // only used to keep a coarse log line for very long downloads.
                val result = graph.installer.install(variant, session) { bytes, total, _ ->
                    if (total > 0 && bytes > 0 && bytes % (64L * 1024 * 1024) < (256L * 1024)) {
                        session.log("${bytes / (1024 * 1024)} / ${total / (1024 * 1024)} MB")
                    }
                }
                graph.settings.update {
                    it.copy(runtimeInstalledAt = System.currentTimeMillis(), autoResume = false)
                }
                refreshEnvironment()
                loadApps(force = true)
                result
            } finally {
                wake?.let { runCatching { it.release() } }
            }
        }
    }

    /** Keeps the CPU alive through the download; Wi-Fi drops when the phone sleeps. */
    private fun acquireWakeLock(): android.os.PowerManager.WakeLock? {
        if (!graph.settings.settings.value.keepAwake) return null
        return runCatching {
            val pm = graph.context.getSystemService(android.os.PowerManager::class.java)
            pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "Triango:setup")?.apply {
                setReferenceCounted(false)
                acquire(45 * 60 * 1000L)
            }
        }.getOrNull()
    }

    fun reinstallRuntimeFromCache() {
        jobRunner.run(
            title = "Yeniden kurulum",
            subtitle = "İndirilen imajdan",
            steps = graph.installer.steps,
        ) {
            val result = graph.installer.reinstallFromCache(this)
            refreshEnvironment()
            loadApps(force = true)
            result
        }
    }

    fun setRuntimeVariant(variant: RuntimeVariant) {
        graph.settings.update { it.copy(runtimeVariant = variant, runtimeImageUrl = variant.armUrl) }
    }

    fun startTransfer(pkg: PackageInfo, method: TransferMethod) {
        val steps = graph.transfer.steps(method)
        jobRunner.run(
            title = "Aktarım: ${pkg.label}",
            subtitle = if (method == TransferMethod.Apk) "APK yöntemi" else "Ana sistem yöntemi",
            steps = steps,
        ) {
            graph.transfer.transfer(pkg, method, this)
            loadTransferCandidates()
            loadApps(force = true)
            "Aktarım tamamlandı"
        }
    }

    // -------------------------------------------------------------------- backup

    fun loadBackups() {
        viewModelScope.launch {
            _backup.value = _backup.value.copy(loading = true)
            val entries = runCatching { graph.backups.list() }.getOrDefault(emptyList())
            val apps = _home.value.apps
            _backup.value = _backup.value.copy(entries = entries, apps = apps, loading = false)
        }
    }

    fun backupApp(pkg: PackageInfo) {
        val includeApk = _backup.value.includeApk
        val steps = listOf(
            "Klasör hazırlanıyor",
            "Veri arşivleniyor",
            "APK kopyalanıyor",
            "Bütünlük ve meta",
            "Tamamlandı",
        )
        jobRunner.run(
            title = "Yedek: ${pkg.label}",
            subtitle = pkg.packageName,
            steps = steps,
        ) {
            val entry = graph.backups.backup(pkg, includeApk, this)
            loadBackups()
            "Yedek hazır: " + com.triango.mualiy.larp.arm.core.shell.Shell.humanBytes(entry.sizeBytes)
        }
    }

    fun restoreBackup(entry: BackupEntry, pkg: PackageInfo) {
        jobRunner.run(
            title = "Geri yükleme: ${entry.label}",
            subtitle = entry.archivePath,
            steps = listOf("Uygulama durduruluyor", "Hedef denetleniyor", "Arşiv açılıyor", "Sahiplik onarımı", "Doğrulama"),
        ) {
            graph.backups.restore(entry, pkg, this)
            loadApps(force = true)
            "Geri yükleme tamamlandı"
        }
    }

    fun deleteBackup(entry: BackupEntry) {
        viewModelScope.launch {
            val ok = graph.backups.delete(entry)
            _toasts.emit(if (ok) "Yedek silindi" else "Yedek silinemedi")
            loadBackups()
        }
    }

    fun setIncludeApk(include: Boolean) {
        _backup.value = _backup.value.copy(includeApk = include)
    }

    // ------------------------------------------------------------------ settings

    fun updateSettings(transform: (TriangoSettings) -> TriangoSettings) {
        graph.settings.update(transform)
        _settings.value = _settings.value.copy(settings = graph.settings.settings.value)
    }

    fun setThemeMode(mode: com.triango.mualiy.larp.arm.core.settings.ThemeMode) =
        updateSettings { it.copy(themeMode = mode) }

    fun setDynamicColor(enabled: Boolean) = updateSettings { it.copy(dynamicColor = enabled) }

    fun setAccent(accent: com.triango.mualiy.larp.arm.ui.theme.TriangoAccent) =
        updateSettings { it.copy(accent = accent) }

    fun setUseChroot(enabled: Boolean) {
        updateSettings { it.copy(useChroot = enabled) }
        refreshEnvironment()
    }

    fun setAutoFullscreen(enabled: Boolean) = toggleFullscreenFix(enabled)

    fun setBackupRoot(path: String) = updateSettings { it.copy(backupRoot = path) }

    /** Creates the chroot skeleton (directories + bind mounts) with live steps. */
    fun prepareEnvironment() {
        jobRunner.run(
            title = "Ortam hazırlanıyor",
            subtitle = graph.settings.settings.value.environmentRoot,
            steps = graph.bootstrapper.steps,
        ) {
            graph.bootstrapper.prepare(this)
            refreshEnvironment()
            "Ortam iskeleti hazır"
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            _settings.value = _settings.value.copy(probing = true)
            val snapshot = graph.environment.probe()
            _environment.value = snapshot
            _settings.value = _settings.value.copy(environment = snapshot, probing = false)
            _toasts.emit(
                if (snapshot.ready) "Ortam hazır: ${snapshot.rootManager}, API ${snapshot.environmentApiLevel}"
                else "Ortam hazır değil: ${snapshot.notes.firstOrNull() ?: "kök dizin yok"}",
            )
        }
    }

    fun toast(message: String) {
        viewModelScope.launch { _toasts.emit(message) }
    }
}

