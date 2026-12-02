# Triango — 32-bit Android 13 köprüsü (neutral sürüm)

**Triango**, 64-bit bir Android cihazda **32-bit Android 13** ortamı çalıştırıp bu ortamdaki
uygulamaları yöneten, **root seviyesinde çalışan bir Android uygulamasıdır**.

- Paket adı: `com.triango.mualiy.larp.arm`
- Yaklaşım: **neutral / non-destructive** — sistem bölümüne yazma yok, LKM yok, KernelSU modülü yok
- Arayüz: **Jetpack Compose + Material 3 Expressive** (`material3` 1.5.0, Compose BOM 2026.11.01)
- Hedef cihaz: Galaxy S26 Ultra (m3q, SM8850-AC), Android 16 / API 36, One UI 8.5

> **Önemli:** Bu sürüm, v1.2.2-b'deki yüklenebilir kernel modülü (LKM) + KernelSU modülü
> yaklaşımını **bırakır**. O yaklaşım cihazda bootloop, çökme ve kararsızlığa yol açtığı için
> kaldırıldı. Yeni sürüm hiçbir sistem dosyasını, özelliği veya çekirdek modülünü değiştirmez;
> tüm işlemler root kabuğu üzerinden Triango kök dizininde yapılır. Ayrıntılar:
> [`docs/neutral-cutover.md`](docs/neutral-cutover.md).

---

## Ne yapar?

| Yetenek | Açıklama |
| --- | --- |
| **32-bit Android 13 ortamı** | 64-bit CPU üzerinde, `chroot` ile ayrılmış 32-bit Android 13 kök dizini. Köprü bu ortamda yaşar. |
| **Uygulama listeleme** | Triango ortamındaki uygulamalar; etiket, sürüm, ABI, veri boyutu ile birlikte. |
| **Kaldırma / veri silme / cache silme / zorla durdurma** | Hepsi yalnızca Triango ortamında, `pm`/`am` üzerinden. Sistem paketleri korumalı. |
| **Veri yedeği ve geri yükleme** | `tar.gz` arşivi; sahiplik (uid/gid) ve SELinux etiketi korunur. |
| **Uygulama aktarımı** | İki yöntem, arayüzde ayrı kartlar: **APK ile** ve **ana sistemden** (APK + veri). |
| **Tam ekran başlatma** | Her uygulama Triango launch pad'i üzerinden tam ekran açılır. |
| **Otomatik tam ekran düzeltmesi** | Eski (legacy) uygulamalar için kalıcı immersive; **açılıp kapatılabilir**. |

## Ekranlar

1. **Triango (ana ekran)** — ortam durumu (root, chroot, ABI, boş alan), uygulama listesi,
   arama, sıralama, sistem uygulamalarını gösterme.
2. **Uygulama detayı** — tam ekran/normal başlatma, zorla durdur, cache sil, veri sil, APK dışa
   aktar, veriyi yedekle, kaldır; tam ekran davranışını uygulama bazında değiştirme; teknik bilgiler.
3. **Aktarım** — iki yöntem kartı + ana sistemdeki uygulamaların listesi; adım adım canlı ilerleme.
4. **Yedek** — yedek alınacak uygulamalar, mevcut yedekler, geri yükleme ve silme.
5. **Ayarlar** — ortam kök dizini, chroot anahtarı, otomatik tam ekran anahtarı, tema
   (sistem/açık/koyu), dinamik renk (Material You), vurgu rengi, tanılama.

## Kurulum

1. [Releases](https://github.com/MuhammedAliMizrakTR/Triango-ARM32-Bridge/releases) sayfasından
   `triango-arm.apk` dosyasını indirin (veya CI artefaktı `triango-apk`).
2. APK'yı cihaza kurun; Magisk / KernelSU / APatch üzerinden **root izni** verin.
3. Triango ortamının kök dizini varsayılan olarak `/data/local/triango`'dur
   (Ayarlar → Ortam kök dizini). Bu dizin yoksa uygulama listeleme yapılmaz ve ana ekran
   bunu açıkça bildirir.
4. Ayarlar → **Tanılamayı çalıştır** ile root, chroot, `tar`, ABI ve boş alan denetimini görün.

### Gereksinimler

- Root erişimi (`su`)
- 32-bit ABI desteği olan cihaz (`ro.product.cpu.abilist32`)
- Triango 32-bit Android 13 kök dizini (`system/`, `data/`, `dev/`, `proc/`)

## Geliştirme

```bash
./gradlew :app:assembleDebug      # debug APK
./gradlew :app:assembleRelease    # release APK
```

| Bileşen | Sürüm |
| --- | --- |
| Android Gradle Plugin | 9.5.3 (built-in Kotlin) |
| Gradle | 9.9.3 |
| Kotlin | 2.4.21 |
| compileSdk | 37.2 |
| Compose BOM | 2026.11.01 |
| material3 | 1.5.0 (Material 3 Expressive) |
| minSdk / targetSdk | 31 / 37 |

CI: `.github/workflows/android.yml` — her push'ta debug + release APK üretir ve
`triango-apk` artefaktı olarak yükler.

## Depo yapısı

```
app/                     → Triango uygulaması (Kotlin + Compose)
  core/shell/            → RootShell: tek ayrıcalıklı komut kanalı
  core/env/              → ortam tanılama + chroot komut sarmalayıcı
  core/pkg/              → paket listeleme ve yıkıcı işlemler
  core/backup/           → tar.gz yedek / geri yükleme
  core/transfer/         → APK ve ana sistem aktarımı
  core/launch/           → tam ekran + legacy immersive düzeltmesi
  core/job/              → adımlı, iptal edilebilir iş yürütücü
  ui/                    → Material 3 Expressive tema, bileşenler, ekranlar
docs/                    → mimari, neutral geçiş, güvenlik notları
kernel/, module/, bridge/, gpu/, nativebridge/, tools/
                         → v1.x LKM/KernelSU yaklaşımının arşivi (legacy)
```

`kernel/`, `module/`, `bridge/`, `gpu/` ve `nativebridge/` dizinleri **legacy** olarak
işaretlidir: derlenmeye devam eder (mevcut CI işleri), ancak yeni sürümün dağıtım yolu değildir.

## Güvenlik / neutral tasarım

- Sistem bölümüne (`/system`, `/vendor`) **yazılmaz**.
- Kernel modülü **yüklenmez**, `binfmt_misc` **kaydedilmez**, `ro.dalvik.vm.native.bridge`
  **değiştirilmez**, `ld.config.txt` **yamalanmaz**.
- Root yalnızca `pm`, `am`, `cmd`, `tar`, `cp`, `restorecon` gibi standart araçlar için kullanılır.
- Her komut, kullanıcı girdisi yerine sabit şablonlardan üretilir ve `Shell.quote` ile kaçırılır.
- Tam ekran düzeltmesi `settings put global policy_control` kullanır; yazılan değerler önce
  yedeklenir, özellik kapatıldığında geri yüklenir.

## Lisans

Kullanıcı alanı kodu MIT; `kernel/` altındaki eski LKM kodu GPL-2.0-only.
Ayrıntı: [`LICENSE`](LICENSE).
