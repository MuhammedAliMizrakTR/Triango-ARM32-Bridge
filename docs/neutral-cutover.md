# Neutral geçiş: LKM'den root uygulamasına

Bu belge, Triango Arm32 Bridge'in v1.x (yüklenebilir kernel modülü + KernelSU modülü)
yaklaşımından v2.x (**neutral**, root seviyesinde Android uygulaması) yaklaşımına geçişini
ve bu kararın nedenlerini kaydeder.

## Neden değişti?

v1.2.2-b, `/system/lib64` altına bir NativeBridge kütüphanesi yerleştiriyor,
`ro.dalvik.vm.native.bridge` özelliğini değiştiriyor ve zygote'u yeniden başlatıyordu.
Watchdog ve otomatik geri alma mekanizmasına rağmen sahadaki sonuç:

- bootloop (zygote/system_server açılmıyor),
- rastgele çökmeler (system_server, launcher),
- kararsız ısınma/pil davranışı.

Bu tür bir arıza, sistem bölümüne yazıldığı için **kullanıcı tarafından kolayca geri
alınamıyor**. Triango bu nedenle "cihazı riske atan köprü" olmaktan çıkıp
"cihazı riske atmayan yönetim uygulaması" olacak şekilde yeniden tasarlandı.

## Yeni yaklaşım

| Katman | v1.x (legacy) | v2.x (neutral) |
| --- | --- | --- |
| Dağıtım | KernelSU/BakaSU modül zip'i | Tek APK (`com.triango.mualiy.larp.arm`) |
| Çekirdek | `triango_bridge.ko` (LKM) | Yok |
| `binfmt_misc` | Kayıtlı | Kullanılmıyor |
| `/system` | Yazılıyor (`.so`, `ld.config.txt`) | Salt okunur |
| Sistem özellikleri | `ro.dalvik.vm.native.bridge` değiştiriliyor | Değiştirilmiyor |
| Zygote | Yeniden başlatılıyor | Dokunulmuyor |
| 32-bit ortam | NativeBridge katmanı | `chroot` ile ayrılmış Android 13 kök dizini |
| Geri alma | Modül kaldırma + yeniden başlatma | Uygulamayı silmek yeterli |

### Kök dizin

Varsayılan: `/data/local/triango`

```
/data/local/triango/
├── system/          → 32-bit Android 13 system image içeriği
├── data/
│   ├── data/        → uygulama verileri (pm ile yönetilir)
│   └── app/         → kurulu APK'lar
├── dev/ proc/ sys/  → chroot için bağlanan sanal dosya sistemleri
├── tmp/transfer/    → aktarım aşamasında geçici APK'lar
└── backups/         → tar.gz yedekleri
```

`/data/adb/...` yerine `/data/local` seçildi: Magisk/KernelSU/APatch bu dizini otomatik
olarak yüklemez, böylece hiçbir root yöneticisi Triango dosyalarını kendiliğinden çalıştırmaz.

### Komut kanalı

Tüm ayrıcalıklı işler `RootShell` üzerinden geçer:

```
su -c 'chroot /data/local/triango /system/bin/sh -c "pm list packages -3"'
```

Kurallar:

1. Kullanıcı girdisi asla doğrudan komut dizesine eklenmez; `Shell.quote` kullanılır.
2. Paket adları `PackageRepository` tarafından doğrulanır, sistem paketleri korumalıdır.
3. Her adım `JobRunner` ile kayıt altına alınır; kullanıcı canlı komut günlüğünü görür.

### Tam ekran ve legacy düzeltmesi

Eski uygulamalar (Android 5–8 dönemi) kendi `windowInsets` hesaplarını yaptıkları için
tam ekranda siyah şeritler veya kaymış düzen gösterebiliyor. Triango:

1. Uygulamayı `am start` ile başlatır,
2. `settings put global policy_control immersive.full=*` uygular,
3. `settings put secure immersive_mode_confirmations confirmed` ile onay diyaloğunu kapatır.

Bu ayar **Ayarlar → Tam ekran** ve her uygulamanın detay sayfasından kapatılabilir.
Kapatıldığında önceki `policy_control` değeri geri yüklenir (değer ilk açılışta yedeklenir).

## Legacy dizinler

`kernel/`, `module/`, `bridge/`, `gpu/`, `nativebridge/` ve `tools/` altındaki kod silinmedi;
tarihsel referans ve mevcut CI işleri için korunuyor. Yeni sürüm bunların hiçbirini
yüklemez veya çalıştırmaz. Yeniden etkinleştirmeyin: bu yol, bootloop riskini geri getirir.

## Göç (v1.x kurulu cihazlar)

1. KernelSU/BakaSU yöneticisinden `triango_arm32_bridge` modülünü kaldırın.
2. Cihazı yeniden başlatın (`/system` üzerindeki değişiklikler geri alınır).
3. Triango APK'sını kurun ve root izni verin.
4. Triango kök dizinini oluşturun (kurulum betiği veya elle) ve Ayarlar → Tanılama ile doğrulayın.
