# Yol Haritası / Roadmap

## v2.0 — Neutral köprü: root uygulaması 🚧 (bu sürüm)

- [x] LKM/KernelSU dağıtım yolunun terk edilmesi (bootloop/kararsızlık)
- [x] `com.triango.mualiy.larp.arm` uygulamasının iskeleti (AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.11.01)
- [x] Material 3 Expressive tema (`material3` 1.5.0): `MaterialTheme(motionScheme = expressive)`, 32dp+ köşeler, ifade edici tipografi
- [x] `RootShell`: tek ayrıcalıklı komut kanalı, `Shell.quote` ile kaçırma, zaman aşımı
- [x] Ortam tanılama: root yöneticisi, chroot, ABI, `tar`, boş alan
- [x] Uygulama listeleme (Triango + ana sistem birleşik görünüm, veri boyutu, ABI, yedek durumu)
- [x] Zorla durdurma, cache silme, veri silme, kaldırma (sistem paketleri korumalı)
- [x] `tar.gz` veri yedeği ve geri yükleme (sahiplik + `restorecon`)
- [x] Aktarım: **APK ile** ve **ana sistemden** (APK + `/data/data`), arayüzde ayrı kartlar
- [x] Launch pad ile tam ekran başlatma + eski uygulamalar için açılıp kapatılabilir immersive düzeltmesi
- [x] CI: `.github/workflows/android.yml` debug + release APK artefaktı

### v2.1 — Sıradaki adımlar

- [ ] 32-bit Android 13 kök dizini kurulum sihirbazı (system image indirme + doğrulama + bağlama)
- [ ] 32-bit süreçler için GPU/EGL köprüsünün uygulama tarafından yönetilmesi (legacy `gpu/` kodunun yeniden kullanımı)
- [ ] Yedek şifreleme (isteğe bağlı, parola tabanlı)
- [ ] Zamanlanmış otomatik yedek (WorkManager)
- [ ] Uygulama bazlı tam ekran profilleri (kalıcı saklama)
- [ ] Release imzalama (CI keystore) ve GitHub Releases'e APK yükleme

---

Aşağıdaki bölümler v1.x LKM/KernelSU hattının tarihsel kaydıdır.

## v0.1 — Temel köprü (bu sürüm) ✅

- [x] `triango_bridge.ko`: binfmt yakalama (GKI android16-6.12 uyumlu, yalnızca export semboller)
- [x] `triango-bridge`: ELF32 ARM ayrıştırıcı, argv sözleşmeleri (lkm / manual), `--probe`, `--selftest`
- [x] Motor arayüzü + `qemu-arm` motoru (argv kurulumu; motor binary'si harici)
- [x] Arm32 EABI → AArch64 syscall eşleme tablosu (JIT sözleşmesi, testlerle korumalı)
- [x] Emüle yığın/auxv üretici (JIT için)
- [x] KernelSU/BakaSU modül paketi + binfmt_misc yedeği + idempotent kurulum
- [x] Host birim testleri + CI (test + LKM derleme)

## v0.2 — Kullanılabilir günlük deneyim

- [x] **GPU dişli katmanı iskeleti** (GLES + Vulkan): kanal protokolü, thunk
  üreteci (`gpu/gen_thunks.py`), `triango-gpud` daemon iskeleti, 4000+ host
  testi — `docs/gpu-thunking.md`
- [x] **`INSTALL_FAILED_NO_MATCHING_ABIS` çözümü**: `abilist32` prop'ları
  (post-fs-data `resetprop` + `system.prop`) + `tools/pm-install-arm32.sh`
  — `docs/abi-fix.md`
- [x] **GPU turu 2**: `glShaderSource` (string dizisi), `glReadPixels`,
  `eglChooseConfig` + ~100 thunk girişi; **jeton-eşleme tablosu**
  (32-bit misafir ↔ 64-bit driver handle) — `make -C gpu test` 4098 kontrol
- [x] **NativeBridge KSU modülü v1.0**: `libtriango_native_bridge.so`
  (arayüz v6, ELF kapısı, motor eklentisi ABI), LateLoad uyumlu,
  soft-reboot aktivasyon (linkerconfig + resetprop + zygote restart),
  **WebUI** — `docs/nativebridge.md`
- [ ] GPU turu 3: ANativeWindow/gralloc köprüsü, struct_conv üreteci
  (pNext zinciri), `eglGetProcAddress` shim eşleme
- [ ] `tools/build-qemu-engine.sh` ile statik qemu-arm üretimi (CI artefaktı)
- [ ] sysroot32 paketleyici (armeabi-v7a bionic + linker çıkarımı/otomatik paketleme)
- [ ] Bellek/performans: qemu `plugin`/TB cache ayarları, çoklu çekirdek
- [ ] logcat entegrasyonu (`liblog`) ve yapılandırılabilir log seviyesi

## v0.3 — Uygulama düzeyi (Houdini benzeri)

- [x] **NativeBridge arayüzü + modül** (`ro.dalvik.vm.native.bridge=libtriango_native_bridge.so`,
  WebUI, soft reboot) — `docs/nativebridge.md`
- [x] **Motor eklentisi**: `libtriango_nb_engine.so` — V1.1(a): ARM/Thumb-2
  yorumlayıcı + ELF32 yükleyici + host trambolin + libc shim'leri (30 test).
  Native hız (JIT) bir sonraki adım: `nativebridge/engine/` üzerine
  arm32→arm64 blok çevirici.
- [ ] zygote32 / `app_process32` yolu: arm32 ART + 32-bit framework kütüphaneleri
- [ ] Binder/servis köprüsü: arm32 uygulama ↔ 64-bit system_server
- [ ] SurfaceFlinger/GPU: EGL/Vulkan **dişli** tamamlama (struct_conv üreteci,
  pNext zinciri; `docs/gpu-thunking.md` §4-5) — arm32 vendor lib'leri gerekmez

## v0.4 — Triango JIT motoru

- [x] arm32→AArch64 blok JIT (`nativebridge/engine/jit*.{c,h}`): sınıflandırıcı
  + çevirici (x64 ve a64 backend), yorumlayıcıya güvenli düşüş (INTERP),
  W^X blok arenası, bayrak birleştirme (N/Z/C/V ↔ CPSR 31:28) — 110/110 test
- [x] VFP/NEON yorumlayıcı (98-kelime tablo + 56 test) JIT bloklarından
  ortak `t32_vfp_exec` ile çalışır
- [ ] Doğrudan blok bağlama (block linking), VFP/NEON JIT'i, reg-shift inline
- [ ] `syscalls.c` tablosuna dayalı syscall trampolin (pointer-32, timespec32, stat64 fixup'ları)
- [ ] `stack.c` ile misafir proses yığını/auxv/vdso32 emülasyonu
- [ ] Self-modifying code / icache senkronizasyonu, sinyal çevirisi

## v1.0

- [ ] Seçilmiş popüler arm32 APK'ların uçtan uca çalıştığı doğrulanmış liste
- [ ] Cihaz profilleri: S26 Ultra (m3q) + SM8750/SM8850 ailesi
- [ ] Güvenlik denetimi + kararlılık (stress test, 24 saat oyun testi)

---

Katkı alanları: JIT tasarım dokümanı (`docs/` altında `jit-design.md` önerilir),
sysroot paketleme, ART entegrasyon denemeleri, cihaz test raporları.
