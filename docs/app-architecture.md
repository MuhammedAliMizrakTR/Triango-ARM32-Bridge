# Triango uygulama mimarisi (v2.x)

Bu belge `app/` modülünün iç yapısını, veri akışını ve ayrıcalıklı işlem sınırını açıklar.

## Modül haritası

```
app/src/main/java/com/triango/mualiy/larp/arm/
├── TriangoApp.kt              Application; AppGraph'i kurar
├── MainActivity.kt            Tek Activity, edge-to-edge, Compose girişi
├── core/
│   ├── AppGraph.kt            Elle yazılmış servis konteyneri (DI framework yok)
│   ├── shell/RootShell.kt     su -c … ; ShellResult, Shell.quote, Shell.humanBytes
│   ├── env/
│   │   ├── TriangoEnvironment.kt  EnvironmentProbe + EnvironmentSnapshot
│   │   └── EnvCommand.kt      TriangoSettings.envCommand(…) chroot sarmalayıcı
│   ├── settings/              TriangoSettings, ThemeMode, SortOrder, SettingsStore (SharedPreferences + StateFlow)
│   ├── pkg/
│   │   ├── PackageRepository.kt  host + Triango listeleri, birleştirme, korumalı paket kuralı
│   │   └── PackageActions.kt     force-stop, clear cache/data, uninstall, start, APK export
│   ├── backup/BackupRepository.kt  tar.gz yedek/geri yükleme/silme
│   ├── transfer/AppTransfer.kt     APK ve ana sistem aktarımı (split APK desteği)
│   ├── launch/FullscreenController.kt  tam ekran başlatma + kalıcı immersive
│   ├── job/JobRunner.kt        adımlı, iptal edilebilir, canlı günlüklü iş yürütücü
│   └── model/Models.kt         PackageInfo, BackupEntry, JobState, TransferMethod, ActionResult
└── ui/
    ├── TriangoRoot.kt          Scaffold + NavigationBar + detay sheet + JobSheet
    ├── theme/                  Color, Shape, Type, Theme (Material 3 Expressive)
    ├── components/             AppRow, JobSheet, Actions, Common, Wordmark
    ├── screens/                HomeScreen, TransferScreen, BackupScreen, SettingsScreen, AppDetailSheet
    ├── launch/LaunchPadActivity.kt  Tam ekran açılış ekranı
    └── viewmodel/AppViewModel.kt    HomeUiState, TransferUiState, BackupUiState, SettingsUiState
```

## Katmanlar ve sorumluluklar

| Katman | Kural |
| --- | --- |
| `core/shell` | Tek ayrıcalıklı kanal. Başka hiçbir sınıf `su` çağırmaz. |
| `core/pkg`, `core/backup`, `core/transfer`, `core/launch` | Yalnızca `RootShell` üzerinden komut üretir; kullanıcı girdisini `Shell.quote` ile kaçırır. |
| `core/job` | Uzun süren her iş buradan geçer; UI aynı `JobSheet` bileşenini gösterir. |
| `ui/viewmodel` | Durum üretir, yan etki yapmaz; `JobRunner`'ı sahiplenir. |
| `ui/screens` | Durumsuz (stateless) composable'lar; geri çağırma ile ViewModel'e bağlanır. |

## Veri akışı

```
Kullanıcı → Screen (callback) → AppViewModel → Repository/Action → RootShell → su → chroot → pm/am/tar
                                     ↑                                              │
                                     └──────────── JobState / ShellResult ──────────┘
```

`RootShell.exec` her çağrıda şunları döndürür: komut dizesi, çıkış kodu, stdout, stderr,
zaman aşımı bilgisi. `JobRunner` adımları ilerletir, günlüğe satır ekler, iptal bayrağını
kontrol eder ve hata durumunda adımı `Failed` olarak işaretler.

## Ortam (environment) modeli

`EnvironmentSnapshot` şu alanları taşır: `rootAccess`, `rootManager`, `rootfsPath`,
`rootfsPresent`, `environmentApiLevel`, `environmentAbi`, `hostAbiList`,
`supports32BitRuntime`, `chrootEnabled`, `busybox`, `tarAvailable`, `freeBytes`, `notes`.

`ready = rootAccess && rootfsPresent`. Ana ekran hazır değilse nedeni açıkça gösterir
(root yok / kök dizin yok / 32-bit ABI yok).

## Yedek formatı

```
<backupRoot>/<package>/<epoch_ms>/
├── data.tar.gz      → cd /data/data && tar -czf … <package>
├── meta.properties  → packageName, label, versionName, createdAt, sizeBytes, abi, format, notes
└── apk/             → base.apk, split_1.apk … (isteğe bağlı)
```

Geri yükleme:

1. `am force-stop <pkg>`
2. `cd /data/data && tar -xzf <archive>`
3. `chown -R <özgün uid:gid>` + `chmod 0771` + `restorecon -RF`
4. `test -d` ile doğrulama

`tar` sahiplik/izin bilgisini korur; `restorecon` Android'in `untrusted_app` etiketini
yeniden uygular. Böylece geri yüklenen veri, uygulama tarafından okunabilir kalır.

## Aktarım yöntemleri

`TransferMethod.Apk` (4 adım):

1. ABI denetimi — yalnızca `arm64-v8a` içeren APK'lar reddedilir (32-bit ortamda çalışmaz).
2. APK(lar) `…/tmp/transfer/<pkg>` altına kopyalanır.
3. `pm install -r -d` ya da split APK'lar için `install-create` → `install-write` → `install-commit`.
4. `pm path` ile doğrulama.

`TransferMethod.MainSystem` (7 adım): yukarıdakiler + `am force-stop`,
`cp -a /data/data/<pkg>` → Triango veri dizini, `chown`/`restorecon`, doğrulama.

## Tam ekran

- Normal başlatma: `monkey -p <pkg> -c android.intent.category.LAUNCHER 1`
- Tam ekran: `settings put global policy_control immersive.full=*`,
  `settings put secure immersive_mode_confirmations confirmed`,
  ardından `am start -W …`; başarısız olursa `monkey`.
- Kapatma: `policy_control null*` + ilk açılışta yedeklenen değerlerin geri yüklenmesi.

`LaunchPadActivity` bu akışı görsel bir geçişle sarar (recents'te görünmez, ayrı task affinity).

## Koruma kuralları

- `PackageRepository.isProtected` → `android`, `com.android.*`, `com.google.android.*`,
  `android.*` ve ek olarak settings/systemui/phone/shell.
- Korumalı paketlerde veri silme ve kaldırma düğmeleri devre dışıdır; repository ikinci kez
  kontrol eder (UI atlatılsa bile işlem yapılmaz).
- Aktarım sırasında 64-bit-only APK tespit edilirse işlem başlamadan anlaşılır mesajla durur.

## Material 3 Expressive kullanımı

- `MaterialTheme(colorScheme, typography, shapes, motionScheme = MotionScheme.expressive())`
  (material3 1.5.0 imzası).
- Hareket: `MotionScheme.expressive()` varsayılan yay animasyonları; `MorphBlob` ve
  `TriangoMark` imza hareketleri.
- Şekil: `Shapes(extraSmall = 8.dp, small = 14.dp, medium = 20.dp, large = 28.dp, extraLarge = 36.dp)`
  ve kart/hero için 24–32 dp köşeler.
- Tipografi: `displayLarge` 56 sp'den `labelSmall` 11 sp'ye, SemiBold başlıklar, sıkı harf aralığı.
- Renk: elle seçilmiş mint/iris/amber paleti; `dynamicColor` açıksa Material You kullanılır,
  kapalıysa `TriangoAccent` ile birincil rol döndürülür.
- `MaterialShapes` / `LoadingIndicator` bilinçli olarak kullanılmadı: 1.5.0'da hâlâ
  `@ExperimentalMaterial3ExpressiveApi` ve API'si değişebilir.

## Tek dokunuşlu kurulum (v2.1)

`RuntimeInstaller` dört aşamayı tek bir `JobRunner` işi içinde yürütür ve her aşamayı
canlı olarak `SetupCard` üzerinde gösterir.

| Adım | Komut / API | Not |
|---|---|---|
| İndirme | `HttpURLConnection` + elle yönlendirme takibi | SourceForge `/download` ucu; `Range` ile devam |
| Doğrulama | `PK` imzası, `ZipFile` girdi listesi, SHA-256 | Eksik/kirli indirme sessizce kabul edilmez |
| Açma | `unzip` → `toybox unzip` yedeği | Sparse imajlar `simg2img` ile ham forma çevrilir |
| Yerleştirme | `mount -o ro,loop` → `losetup -r` | Başarısızsa net hata; chroot imajı olmadan "kuruldu" denmez |
| Hazırlık | `mkdir`, `mount -t proc/sysfs/devtmpfs`, `restorecon` | `/system/bin/linker` ELF32 olarak doğrulanır |
| Doğrulama | `chroot … /system/bin/getprop ro.build.version.sdk` | Çıktı yoksa `build.prop`'tan okunur ve uyarı verilir |

### Neden host'un linker'ı kopyalanmıyor?

Eski sürüm `cp /system/bin/linker` yapıyordu. 64-bit bir telefonda bu dosya **64-bit**
bir ELF'tir; rootfs'e kopyalandığında chroot'taki tüm 32-bit çalıştırılabilir dosyalar
`ENOEXEC` verir. Artık linker yalnızca **doğrulanır** (`e_ident[EI_CLASS] == 1`),
asla kopyalanmaz.

### Otomatik devam

- `TriangoSettings.autoResume`: kullanıcı bir kez **Kur**'a bastıysa `true` olur.
  `MainActivity.onResume` → `AppViewModel.autoResumeSetup()` yarıda kalan işi sürdürür.
- `autoFinishFromCache`: imaj zaten indirildiyse açılışta yerleştirme adımları çalışır.
- `keepAwake`: indirme boyunca `PARTIAL_WAKE_LOCK` (45 dk, referans sayılmaz).

## Simgeler

`AppIcon`, `PackageManager.getApplicationIcon` → `Drawable.toBitmap(144, 144)` ile
gerçek simgeyi `Dispatchers.IO` üzerinde yükler ve süreç içi `iconCache`'te tutar.
`prewarmIcons` liste yüklendikten sonra tüm paketleri 32'lik parçalar hâlinde önceden
çözer, böylece kaydırma sırasında harf avatarına düşülmez. Simge çözülemezse (yalnızca
ortamda kurulu paket, kaldırılmış ana sistem uygulaması) `AppAvatar` yedeği kullanılır.

## 32-bit köprüsü (v2.2) — çekirdek desteği olmadan arm32 çalıştırma

SM-S948B gibi cihazlarda `execve()` bir EM_ARM ELF'i **ENOEXEC** ile reddeder:
Oryon çekirdekleri AArch32 EL0 içermez. Bu bir "ayar" değil, donanım/çekirdek
sınırıdır; `setprop` ile açılamaz, LKM ile yamanmadan çekirdeğe eklenemez.

Triango bu yüzden yürütmeyi **kullanıcı alanına** taşır:

```
 arm32 ELF  ──► t32_linux_run_file()          (engine/linux_proc.c)
                  ├─ ELF32 doğrulama (EM_ARM)
                  ├─ PT_LOAD → düşük 4 GB konuk alanı
                  ├─ Linux süreç yığını: argc/argv/envp/auxv
                  └─ yorumlayıcı + AArch64 JIT döngüsü
                          └─ SVC #0 ──► t32_linux_dispatch()   (engine/linux_abi.c)
                                          write/read/open/stat64/mmap2/brk/…
```

Ölçülebilir kanıt: `app/src/main/assets/triango_probe32` (126 bayt, `write(1,…)` +
`exit(0)`) cihazda çekirdek tarafından reddedilirken, aynı dosya motor tarafından
çalıştırılıp `triango32` çıktısını veriyor. Bu test CI'da her derlemede koşar:

```bash
make -C nativebridge elf-run-test    # triango32-exec: PASS
make -C nativebridge linux-abi-test  # open/write/read/stat64/uname/exit
make -C nativebridge engine-test     # 110/110 (JIT + yorumlayıcı)
```

### Desteklenen / desteklenmeyen (dürüst tablo)

| | Durum |
|---|---|
| Statik arm32 ELF (ET_EXEC / PIE ET_DYN), ARM + Thumb-2 + VFP | ✅ çalışır |
| Linux syscall ABI: dosya G/Ç, stat, mmap2, brk, uname, saat, exit | ✅ |
| arm32 **paylaşımlı kütüphane** (`libfoo.so` + `ld-linux.so`) | ⏳ sonraki aşama (`t32_elf_load` hazır, dinamik bağlayıcı yok) |
| İş parçacığı (`clone`), süreç oluşturma, `ioctl` | ❌ açıkça `ENOSYS`/`ENOTTY` |
| Grafik/GUI, JNI köprüsü, GPU | ❌ kapsam dışı |

Yani: **arm32 komut satırı araçları ve statik ikili dosyalar bu cihazda artık
çalışıyor.** Play Store'dan kurulan 32-bit *Android uygulamaları* ise native
kütüphanelerinin yanı sıra Android çalışma zamanına (binder, JNI, SurfaceFlinger)
ihtiyaç duyar; bu, Tango/Mango gibi projelerin yıllar süren işidir ve bu depoda
henüz yok. Bu ayrımı UI'da da yazıyoruz — "köprü etkin" demek "her 32-bit APK
açılır" demek değil.
