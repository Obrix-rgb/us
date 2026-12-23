# Üs — telefonunu VLESS-REALITY sunucusuna çevir (Android)

Eski bir Android telefonu, ev Wi-Fi'sine bağlı bırakıp **kendi kişisel proxy sunucun**
olarak kullanmayı sağlayan tek amaçlı bir uygulama. İçinde **Xray-core** (VLESS + REALITY +
XTLS-Vision) gömülüdür; internet ünlü bir siteye ait TLS el sıkışmasına benzeyen trafikle
dışarı çıkar.

- **İki mod**: *Sunucu* (telefonu sunucu yapar) ve *İstemci (VPN)* (telefondaki tüm trafiği
  başka bir Üs sunucusuna gönderir; cihaz içi VpnService + gömülü Xray tun inbound).
- **QR okuma**: istemci telefonda QR taranır (Camera2 + ZXing) ya da `USN1|...` kodu yapıştırılır.
- **Bağlananlar**: sunucu tarafında Xray erişim kaydından okunan kaynak IP / saat / hedef listesi.
- **Sunucu tarafı DNS**: gelen 53/udp sorguları `dns` outbound ile **DoH** (`https://8.8.8.8/dns-query`,
  `https://1.1.1.1/dns-query`) + yedek düz DNS ile yanıtlanır. (Android'de "localhost" (sistem
  çözümleyici) çalışmaz: Go /etc/resolv.conf bulamayınca 127.0.0.1:53'e düşer.)
- **Günlük kopyalama** düğmesi; başlatma satırında uygulama sürümü de yazılır.
- **İstemci teşhisi**: "Tünelden geçen trafik" listesi (istemcinin kendi erişim kaydı) + sunucuya
  erişilemezse bağlanmadan önce anlaşılır hata (erik IP/dış adres/port yönlendirme ipucu).
- **UPnP ile otomatik port yönlendirme**: modem arayüzüne girmeden 8443/TCP kuralı ekler (modemde UPnP açıksa).
- **Dış IP'yi adres yaz**: sabit IP varsa tek dokunuş (DDNS gerekmez).
- **vless:// linki ve USN1 kodu**: istemci ikisini de kabul eder; sunucu tarafında ikisi için QR gösterilir.
- **TUN fd geçişi**: Android fork sonrası ≥3 fd'leri kapattığı için TUN, stdin(0) üzerinden
  (`ProcessBuilder.Redirect.INHERIT` + `xray.tun.fd=0`) Xray alt sürecine devredilir.
- **Yalnız Wi-Fi**: mobil veriye geçince sunucuyu durdurur, Wi-Fi + internet gelene kadar bekler.
- **Kendiliğinden toparlar**: bağlantı koparsa / süreç çökerse üstel geri çekilmeyle yeniden başlar.
- **QR + eşleştirme kodu**: üretilen `vless://` linki QR olarak gösterilir (v2rayNG, Hiddify,
  sing-box okutur); `USN1|...` kodu cihazlar arası taşınır (özel anahtar içermez).
- **Profiller**: birden çok sunucu profili, aktif profil seçimi, anahtar yenileme.
- **GitHub Releases ile güncelleme**: yeni sürüm çıkınca uygulama güncellenmeden kullanılamaz.

## İki cihazda kurulum

1. **Sunucu telefon**: Üs → *Sunucu* sekmesi → **Başlat** → "Eşleştirme kodu" / QR.
2. **İstemci telefon**: Üs → *İstemci (VPN)* sekmesi → **QR kodu tara** (ya da kodu yapıştır) → **Bağlan** → Android VPN izni "Tamam".
3. Bağlantı seçimi: kod hem sunucunun yerel IP'sini hem dış adresini taşır; istemci erişilebilen
   ilkini otomatik dener (önce yerel, sonra dış adres).

## Kurulum

1. `Us-<sürüm>.apk` dosyasını kur (yalnız **arm64-v8a**).
2. Uygulamayı aç → "Başlat". İlk açılışta anahtarlar `xray x25519` ile üretilir.
3. Ayarlar → **Ayarlar → Uygulamalar → Üs → Pil → Kısıtlamasız** seç (yoksa sistem servisi öldürür).
4. İstemci telefonda **v2rayNG** (veya Hiddify) → `+` → *QR kodunu tara*.
5. Bağlan; tüm uygulamalar bu telefondan çıkar.

## Erişim: dış adres meselesi

Bu telefon evdedir; okuldan/başka ağdan gelebilmesi için **dışarıdan bulunabilir bir adres** gerekir:

| Yol | Nasıl |
|---|---|
| **Aynı Wi-Fi** (test) | "Yerel IP ile QR" düğmesi; adres `192.168.x.x` olur |
| **Port yönlendirme** | Modemde 8443/tcp → telefonun (`192.168.x.x`) 8443'üne yönlendir + DDNS (DuckDNS) |
| **Tünel** | Ev bilgisayarında `cloudflared` / benzeri bir tünel; adres alanına tünelin hostname'i yazılır |

Not: Türkiye'de birçok ev interneti **CGNAT** arkasındadır (ortak genel IP) → port yönlendirme
işe yaramaz; o durumda tünel ya da gerçek IP'li hat gerekir. "Dış IP'yi bul" düğmesi yalnız bilgi verir.

## Hedef site (SNI)

`dest`/`sni` olarak **TLS 1.3 + HTTP/2** destekleyen, hedef ağda erişilebilir bir site seçilir.
Varsayılan: `www.turkiye.gov.tr`. Önerilenler: `www.microsoft.com`, `www.google.com`,
`www.youtube.com`, `www.apple.com`.

## Güvenlik

- Özel anahtar cihazdan çıkmaz (yalnız `files/profiller.json`, uygulamaya özel dizin).
- Arayüz `127.0.0.1` üzerinde rastgele port + rastgele jetonla yayınlanır; dışarıya açık değil.
- `android:allowBackup="false"`, bulut yedeği kapalı.
- Eşleştirme kodu (`USN1|...`) ve QR yalnız **istemci** bilgilerini taşır (uuid, açık anahtar, sid).

## Teknik

- Gradle yok: `aapt2` + `javac` + `D8` + `zipalign` + `apksigner` (`./build.sh`).
- Xray-core `v26.12.22` (LGPL-3.0/MIT) ikilisi `lib/arm64-v8a/libxray.so` olarak APK'da
  (`extractNativeLibs=true`) gelir; ilk kurulumda indirilir ve `vendor/` içine önbelleklenir.
- Java: `MainActivity` (WebView + yerel arayüz), `Kopru` (JS köprüsü), `UsServisi` (ön plan
  servisi + durum makinesi), `Xray` (süreç/config), `Ag` (ağ gözcüsü, Wi-Fi'ye bağlama),
  `Depo` (profiller, link/kod), `Bildirim`, `AcAlimi` (boot), `Guncelleme`, `ApkProvider`.
- Doğrulama yapılandırması `network=raw`, `security=reality`, `flow=xtls-rprx-vision`.
- Testler: `node tools/ui_test.js` (26), `tools/TestUs.java` (41).

## Testleri çalıştırma

```sh
node tools/ui_test.js

javac -classpath /opt/sdk/platforms/android-34-ext12/android.jar -d yap/test \
  app/src/dev/obrix/us/{Json,Depo,Xray,Sonuc}.java tools/TestUs.java
java -cp yap/test:/opt/sdk/platforms/android-34-ext12/android.jar dev.obrix.us.TestUs
```

## Bilinen sınırlar

- Yalnız **arm64-v8a** (32-bit ve x86 telefonlarda çalışmaz).
- Port 1024'ten küçük olamaz (root gerekir) → 443 değil 8443 gibi bir port kullanılır.
- CGNAT arkasındaki hatlarda port yönlendirme çalışmaz.
- Sunucu açıkken başkasına kullanıcı (`client`) eklenemez; tek kullanıcı vardır.
- Tünel (cloudflared) uygulamaya gömülü değildir; ayrı kurulur.

## Lisans

AGPL-3.0-or-later (bkz. `LICENSE`). Gömülü Xray-core: MPL-2.0/LGPL-3.0 (bkz. `TELIF.md`).
