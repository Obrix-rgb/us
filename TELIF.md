# Telif ve üçüncü taraf bileşenler

Üs (dev.obrix.us) — © 2026 Obrix. Lisans: AGPL-3.0-or-later (bkz. LICENSE).

## Gömülü bileşenler

| Bileşen | Sürüm | Lisans | Kaynak |
|---|---|---|---|
| Xray-core (`lib/arm64-v8a/libxray.so`) | v26.12.22 | MPL-2.0 + LGPL-3.0 | https://github.com/XTLS/Xray-core |
| QR kodlayıcı (`qr.js`, `qr-tablo.js`) | — | AGPL-3.0 (bu depo) | Mühür projesinden türetilmiş özgün kod |
| ZXing core (`app/libs/zxing-core-3.5.3.jar`) | 3.5.3 | Apache-2.0 | https://github.com/zxing/zxing |

Xray-core, `XTLS/Xray-core` resmî sürümünden, `Xray-android-arm64-v8a.zip` dosyasından
değiştirilmeden alınmıştır; ikili dosyanın SHA-256'sı:

```
d52e809bb9371a3a98902352c46f39f8d13fd13a1610bf583633da4cc044a523  xray
```

## Kaynak kod

Bu depo uygulamanın tüm kaynak kodunu içerir (AGPL-3.0 uyarınca). Xray-core ikilisi
depoya konmaz; `build.sh` sürüm etiketinden indirir.
