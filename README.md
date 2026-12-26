# Acil Tool

Acil durumlarda tek ekrandan hızlı erişim sağlayan Android uygulaması (Kotlin + Jetpack Compose).

## Özellikler
- **Flaş modları:** Sabit, SOS, Çakar ve Ritim
- **Ses / uyarı modları:** Siren, Alarm, Mors, Tarama ve Gürültü (`AudioTrack` ile yerel ton üretimi)
- **Titreşim desteği:** Modlarla senkronize veya bağımsız kullanım
- **Özel Mors metni ve hız ayarları:** Çakar süresi ve alarm ses seviyesi kontrolü

## İzinler ve Gizlilik
- **Kamera / Flaş (`CAMERA`):** Yalnızca arka flaşı açıp kapatmak için kullanılır; fotoğraf veya video kaydı yapılmaz.
- **Titreşim (`VIBRATE`):** Uyarı sinyalleri içindir.
- **Ses (`STREAM_ALARM`):** Cihaz içinde anlık ses üretir; ağ erişimi, hesap veya reklam/analitik SDK'sı bulunmaz.

## İndirme ve Kurulum
1. [v1.0.0 Sürüm Sayfası](https://github.com/xemdiosw/acil-tool/releases/tag/v1.0.0) adresine git.
2. **Assets** altından `app-debug.apk` dosyasını indir (not: bu sürüm test/debug APK'sıdır).
3. Android cihazda tarayıcı veya dosya yöneticisi için **Bilinmeyen kaynaklardan yükleme** iznini verip kur.

## Not
Acil durum aracıdır; resmi kurtarma veya acil çağrı servislerinin yerini tutmaz.
