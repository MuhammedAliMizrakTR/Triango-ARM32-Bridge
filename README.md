# Triango — ARM32 Bridge

> **TR —** Qualcomm Oryon tabanlı yeni nesil yonga setlerinde (Snapdragon 8 Elite, **8 Elite Gen 5 / SM8850** …) tamamen kaldırılan **Arm32 / AArch32** çalıştırma desteğini geri kazandırmayı amaçlayan açık kaynak köprü projesi. Teslimat biçimi: **çekirdeğe dokunmayan, root seviyesinde tek bir Android uygulaması** (`com.triango.mualiy.larp.arm`). İlk hedef cihaz: **Samsung Galaxy S26 Ultra (m3q)**.
>
> **EN —** An open-source bridge that brings back **Arm32 (AArch32) execution** on Qualcomm SoCs that dropped it (Oryon: Snapdragon 8 Elite / 8 Elite Gen 5). Delivered as **one neutral Android app** (`com.triango.mualiy.larp.arm`) — no kernel module, no `/system` writes. Primary target device: **Samsung Galaxy S26 Ultra (m3q)**.

---

## Neden? / Why?

Snapdragon 8 Elite (SM8750) ve 8 Elite Gen 5 (SM8850) ile Qualcomm, Oryon CPU çekirdeklerinde AArch32 EL0 desteğini tamamen kaldırdı. Sonuç:

- `armeabi-v7a` APK'lar **kurulamaz ve çalışmaz** (`abilist32` boş, zygote32 yok).
- 32-bit ELF'ler `execve`'de **ENOEXEC** alır — donanım AArch32 talimat setini yürütemez.
- Samsung Galaxy S26 Ultra kutudan **"Apps: 64-bit only"** çıkar (bkz. `docs/device-s26-ultra.md`).

Triango bu boşluğu **cihaza dokunmayan bir yaklaşımla** kapatır: 64-bit çekirdeği değiştirmek yerine **`chroot` ile ayrılmış tam bir Android 13 (API 33) 32-bit kullanıcı alanı** içinde çalıştırılır. İmaj, LineageOS 20'nin `waydroid_arm` yapısıdır — `system/bin/linker` dahil eksiksiz bir `armeabi-v7a` Android userland'i içerir. Uygulama bu imajı indirir, doğrular, `/data/local/triango` altına yerleştirir ve tüm `pm`/`am` çağrılarını bu kök dizine yönlendirir.

Qualcomm's Oryon cores (Snapdragon 8 Elite / 8 Elite Gen 5) have **no AArch32 EL0 support at all**. Triango works around this without touching the device: a complete **32-bit Android 13 (API 33) userland** — LineageOS 20's `waydroid_arm` image — is installed under `/data/local/triango` and entered through `chroot`, so `pm`/`am` manage exactly that world.

## Nasıl çalışır? / How it works

```
 Kullanıcı "Kur" düğmesine basar                     (tek dokunuş)
        │
        ▼
 ┌───────────────────────────────────────────────┐
 │ RuntimeInstaller (uygulama içi, root kabuk)   │
 │ 1 indir  LineageOS 20 / Android 13 · waydroid_arm
 │ 2 doğrula ZIP + SHA-256 + system.img          │
 │ 3 aç     unzip / toybox unzip                 │
 │ 4 yerleştir  loop mount → /data/local/triango │
 │ 5 hazırla  data/dev/proc/sys, linker denetimi │
 │ 6 doğrula  chroot … getprop ro.build.version.sdk
 └───────────────────┬───────────────────────────┘
                     ▼
 /data/local/triango/  ← 32-bit Android 13 chroot
   system/ data/ dev/ proc/ sys/ tmp/ backups/
                     ▲
                     │ pm install / am start (chroot içinde)
 ┌───────────────────┴───────────────────────────┐
 │ Uygulama: listele · aktar · yedekle · başlat  │
 │ 32-bit kanıtı: assets/triango_probe32 (ELF32) │
 └───────────────────────────────────────────────┘
```

Uygulama **hiçbir zaman** `/system` altına yazmaz, özellik (`setprop`) değiştirmez,
zygote'a dokunmaz ve çekirdek modülü yüklemez. Tek istediği root erişimidir; root
erişimi kaldırıldığında uygulama yalnızca teşhis gösterir.

**32-bit gerçekten çalışıyor mu?** İki ayrı yol var ve uygulama ikisini de dener:
çekirdeğin kendisi (AArch32 varsa) ve **Triango motoru** — arm32 ELF'i düşük 4 GB
konuk alanına yükleyip yorumlayıcı/AArch64 JIT ile çalıştıran, syscall'ları
kullanıcı alanında taklit eden katman. SM-S948B gibi AArch32'siz çekirdeklerde
birincisi başarısız olur, ikincisi **aynı ELF'i çalıştırır** (kanıt: `make -C
nativebridge elf-run-test`). Cihazın `abilist32` gibi özelliklerine güvenilmez
(SM-S948B gibi 64-bit-only cihazlar bayat değer bildirebilir). Uygulama, APK içinde
taşıdığı 126 baytlık statik ARM32 ELF'i (`assets/triango_probe32`) `/data/local/tmp`
altına kopyalayıp **fiilen çalıştırır**; yalnızca yazdığı `triango32` işaretini görürse
"32-bit çalışıyor" der. Aksi durumda "32-bit yok" olarak raporlar.

Ayrıntılar: [`docs/app-architecture.md`](docs/app-architecture.md) ·
[`docs/neutral-cutover.md`](docs/neutral-cutover.md)

## Hedef cihaz / Target device

| | Samsung Galaxy S26 Ultra |
|---|---|
| Model | SM-S948B / SM-S948U (kod adı **m3q**) |
| SoC | Qualcomm Snapdragon 8 Elite Gen 5 for Galaxy (**SM8850-AC**), Oryon 2+6 |
| CPU | 64-bit **yalnızca** — AArch32 EL0 **yok** |
| Android | 16 (API 36), One UI 8.5 |
| Kernel | `6.12.30-android16-5-…-4k` (GKI android16-6.12, 4 KB sayfa) |
| Durum | Arm32 uygulamalar: ❌ (stok) → Triango ile kademeli ✅ |

Diğer 64-bit-only Qualcomm cihazlar (SM8750/SM8850 tabanlı OnePlus, Xiaomi, Pixel-vari tüm cihazlar) da aynı yoldan faydalanır; bkz. `docs/device-s26-ultra.md`.

## Depo düzeni / Repository layout

```
app/                         Android uygulaması (Kotlin + Compose M3 Expressive)
  src/main/assets/triango_probe32   Statik ARM32 ELF — 32-bit yürütme kanıtı
  src/main/java/…/core/env/         RuntimeInstaller, Native32Probe, EnvironmentProbe
  src/main/java/…/ui/               Home / Aktarım / Yedek / Ayarlar ekranları
kernel/triango-bridge-lkm/   [LEGACY] Çekirdek LKM — kullanılmıyor, arşiv
bridge/                      [LEGACY] Kullanıcı alanı köprüsü (AArch64, C)
gpu/                         [LEGACY] GLES/Vulkan dişli katmanı
module/                      [LEGACY] KernelSU modül paketi
tools/                       Derleme, paketleme, sembol denetimi yardımcıları
docs/                        Mimari, cihaz profili, neutral geçiş notları
```

## Derleme / Build

```bash
# APK (debug + release) — CI her push'ta üretir, etiket release yayınlar
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease

# Eski (legacy) bileşenler — artık dağıtılmıyor, yalnızca arşiv
make -C bridge test
make -C gpu test
```

Gereksinimler: JDK 21, Android SDK 37.2, AGP 9.5.x, Gradle 9.9.x, Kotlin/Compose 2.4.x.

## Kurulum / Install

1. [Releases](https://github.com/MuhammedAliMizrakTR/Triango-ARM32-Bridge/releases) sayfasından
   `triango-*-release.apk` dosyasını indirin ve kurun (debug APK 66 MB'lık teşhis
   yapısıdır; günlük kullanım için release sürümü önerilir).
2. Uygulamayı açın, root isteğini onaylayın (KernelSU / Magisk / APatch).
3. **Kur** düğmesine bir kez basın. Uygulama Android 13 (LineageOS 20) 32-bit
   `waydroid_arm` imajını indirir, doğrular, açar, `/data/local/triango` altına
   yerleştirir ve `chroot` içinde doğrular. İndirme yarıda kalırsa uygulama
   açılışta **kaldığı yerden devam eder**.
4. **Aktarım** sekmesinde cihazdaki uygulamaları (gerçek simgeleriyle) görün;
   `APK` veya `APK + veri` yöntemiyle Triango ortamına taşıyın.

> İndirme ~690 MB (Vanilla) / ~1,1 GB (GApps) + 73 MB vendor imajıdır. Wi-Fi önerilir.

## GPU desteği / GPU support (v0.2 — legacy)

OpenGL ES ve Vulkan için **iki** çalışma biçimi:

- **Normal:** misafir (arm32) doğrudan yerel sürücü kitaplıklarını kullanır
  (sysroot32'te arm32 blob varsa).
- **Dişli (geared):** arm32 shim → paylaşımlı bellek kanalı → `triango-gpud`
  → arm64 sürücü (Adreno blob **veya** Mesa Turnip Vulkan).

Mimari, protokol, struct-dönüşüm ve bilinen sınırlar:
[`docs/gpu-thunking.md`](docs/gpu-thunking.md).

## `INSTALL_FAILED_NO_MATCHING_ABIS` (v0.2 — legacy)

Sistem geneli ABI prop'ları (abilist32) modülle otomatik açılır; tek
kurulumluk geçici çözüm: `tools/pm-install-arm32.sh`. Ayrıntılar:
[`docs/abi-fix.md`](docs/abi-fix.md).

## NativeBridge modülü v1.1(a) (WebUI · soft reboot · motor — legacy)

`libtriango_native_bridge.so` (Android NativeBridge v6) + **yorumlayıcı motor
eklentisi** `libtriango_nb_engine.so` + KSU modülü: **LateLoad uyumlu**,
**soft reboot ile aktive olur** (tam yeniden başlatma gerekmez), **KernelSU
WebUI** (durum kartları, tek dokunuşla aktivasyon, günlük görüntüleyici).
Ayrıntılar: [`docs/nativebridge.md`](docs/nativebridge.md).

**Dürüstlük notu (v1.2.2-b):** motor, arm32 ARM/Thumb-2 komut setini
**blok JIT** ile yerel hıza çevirir (x64/AArch64 backend); kapsama dışı
komutlar tek adımlık **yorumlayıcı düşüşü** ile çalışır (semantik tek
kaynak: yorumlayıcı). VFP/NEON bu sürümde **yorumlayıcı** üzerinden tam
desteklidir (JIT'e alınması sonraki adımdır). libc shim'leri host üzerinde
native hızdadır.

## Durum / Status — uygulama (v2.1)

| Bileşen | Durum |
|---|---|
| Tek APK teslimatı (`com.triango.mualiy.larp.arm`) | ✅ v2.1.0-neutral |
| Gerçek 32-bit yürütme testi (`assets/triango_probe32`) | ✅ ARM32 ELF, cihazda çalıştırılır |
| Tek dokunuşlu Android 13 32-bit kurulumu (indir → doğrula → yerleştir) | ✅ |
| Kurulumu kaldığı yerden sürdürme (açılışta otomatik) | ✅ |
| Cihaz uygulama listesi + gerçek simgeler + 32-bit filtresi | ✅ |
| APK seçici (SAF, çoklu dosya) | ✅ |
| APK / APK + veri aktarımı, yedekleme, tam ekran | ✅ |
| **arm32 çalıştırma motoru** (`nativebridge/engine` → `libtriango32.so`, JNI) | ✅ statik ELF + Linux ABI |
| Çekirdek modülü, NativeBridge, `/system` yazımı | ❌ kaldırıldı (legacy) |

### Legacy bileşen durumu (v1.2.2-b — arşiv)

| Bileşen | Durum |
|---|---|
| `triango_bridge.ko` (binfmt yakalama, GKI 6.12 uyumlu) | ✅ CI'da derlenir |
| `triango-bridge` (ELF32 yükleyici, argv sözleşmesi, motor arayüzü) | ✅ + host birim testleri |
| `qemu-arm` motor entegrasyonu | ✅ argv kurulumu hazır (motor binary'si harici) |
| GPU dişli katmanı (thunk üretici + protokol + jeton tablosu + gpud) | ✅ `make -C gpu test` (4098 kontrol) |
| GPU normal mod (doğrudan arm32 blob geçişi) | ✅ tasarım + sysroot32 yerleşimi hazır |
| `INSTALL_FAILED_NO_MATCHING_ABIS` çözümü (abilist32) | ✅ kurulum anında + her boot (doğrudan paket yükleyici) |
| NativeBridge (libtriango_native_bridge, v6 arayüz + WebUI + soft reboot) | ✅ zygote-güvenli (gecikmeli aktivasyon, lazy init) |
| **Motor eklentisi** (`libtriango_nb_engine.so`: ARM/Thumb-2 **JIT** + yorumlayıcı + VFP/NEON + ELF32 + trambolin + shim'ler) | ✅ 110/110 test (JIT + yorumlayıcı diferansiyel) |
| KernelSU / BakaSU modül paketi (WebUI'li) | ✅ v1.2.2-b |
| Triango JIT motoru (arm32→yerel blok çevirici) | ✅ v1.2.0-b (x64 + AArch64 backend) |
| zygote64 çökme düzeltmeleri (Android 17 kök neden + watchdog/otomatik geri alma) | ✅ v1.2.2-b hotfix |

### Android 17 kök neden analizi (v1.2.2-b — AOSP kaynağıyla doğrulandı)

Kaynak: Android 17 ART ağacı — `libnativebridge/native_bridge.cc`, `runtime/runtime.cc`
(1:1 inceleyen sürüm: GrapheneOS `platform_art` `17` dalı).

1. **İsim reddi (kesin engel):** `NativeBridgeNameAcceptable()` yalnızca
   `[a-zA-Z][a-zA-Z0-9._-]*` kabul eder — `/data/...` gibi mutlak yol **dlopen'dan
   önce reddedilir**; bridge hiç yüklenemez. Artık prop yalnızca saf ad
   (`libtriango_native_bridge.so`); .so systemless mount ile `/system/lib64`'ten
   çözülür (modül yükü). Mount yoksa aktivasyon **iptal** — çözülemeyecek prop
   asla kurulmaz.
2. **Host ISA reddi (kesin engel):** ART `initialize()`/`getAppEnv()`'e konuk
   ISA'yı değil **host ISA'yı** geçirir (`GetInstructionSetString(kRuntimeISA)`
   → `arm64`). Eski katı `armeabi*` kontrolü her uygulama init'ini başarısız
   kılıyordu. Artık boş olmayan her ISA kabul edilir; konuk ABI denetimi
   `isSupported()` (ARM ELF kapısı) tarafında yapılır.
3. **`stop`/`start` kaldırıldı:** modern init'de ana sınıfı aşağıda bırakabilen
   eski builtins yerine yalnızca hedefli `ctl.restart zygote[+_secondary]`.
4. **`ld.config.txt` sed yaması kaldırıldı:** Android 17 bölüm-tabanlı formatta
   eski düz-anahtar deseni sessizce eşleşmiyordu (no-op) — kaldırılarak linker
   yapılandırma bozulma riski tamamen elimine edildi.
5. **60 sn zygote watchdog + otomatik geri alma:** zygote64/system_server geri
   gelmezse tüm prop değişiklikleri geri alınır, `logcat -d`/`dmesg`/`getprop`
   dökümleri `log/rollback-<ts>/` altına kaydedilir ve `config/safe_mode` açılır
   — cihaz **asla** zygote'suz kalmaz; loglar çökmeden önce toplanır.
6. Boot-sayaçlı safe mode (art arda 3 başarısız boot → köprü kalıcı kapalı) korunur.

## Güvenlik / Safety

- Uygulama **hiçbir zaman** `/system`, `vendor` veya `boot` bölümlerine yazmaz; çekirdek
  modülü yüklemez, sistem özelliklerini değiştirmez ve zygote'u yeniden başlatmaz.
  Tüm dosyaları `/data/local/triango` altında tutar; uygulamayı silmek yeterlidir.
- Root erişimi yalnızca `su -c` üzerinden, sabit şablonlu komutlarla kullanılır
  (`Shell.quote` ile kaçışlanır); kullanıcı girdisi doğrudan kabuğa verilmez.
- Tek gerçek risk indirilen imajın kendisidir: kaynak WayDroid/LineageOS'un resmî
  SourceForge dağıtımıdır ve her indirme ZIP imzası + SHA-256 ile doğrulanır.
- Yalnızca **kendi cihazınızda** kullanın.

## Lisans / License

Kullanıcı alanı kodu: **MIT** (`LICENSE`). Çekirdek modülü: **GPL-2.0-only** (SPDX başlıkları geçerlidir).

---

### Katkı / Contributing

Fikir, hata raporu ve PR'lar bekleniyor. Özellikle: arm32 sysroot paketleme, JIT motor tasarımı ve ART/zygote32 entegrasyon denemeleri.
