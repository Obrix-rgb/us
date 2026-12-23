/* Üs — arayüz mantığı (çerçevesiz, bağımlılıksız) */
(function () {
  'use strict';

  var $ = function (s) { return document.querySelector(s); };
  var $$ = function (s) { return Array.prototype.slice.call(document.querySelectorAll(s)); };

  // ------------------------------------------------------------------ köprü
  var cbSayac = 0;
  var bekleyenCbs = {};
  var Android = window.Android;

  function cagir(metot, args) {
    return new Promise(function (coz) {
      var id = 'c' + (++cbSayac);
      bekleyenCbs[id] = coz;
      try {
        Android.cagir(metot, JSON.stringify(args || {}), id);
      } catch (e) {
        delete bekleyenCbs[id];
        coz({ ok: false, hata: 'köprü hatası: ' + e.message });
      }
      setTimeout(function () {
        if (bekleyenCbs[id]) { delete bekleyenCbs[id]; coz({ ok: false, hata: 'zaman aşımı' }); }
      }, 60000);
    });
  }
  window.__cevap = function (id, sonuc) {
    var f = bekleyenCbs[id];
    delete bekleyenCbs[id];
    if (f) f(sonuc || { ok: false, hata: 'boş yanıt' });
  };

  // ------------------------------------------------------------------ durum
  var S = {
    mod: 'sunucu',
    durum: 'kapali', mesaj: '', profil: {}, link: '', kod: '',
    profiller: [], aktifId: '', yerelIp: '', agMetni: '', wifiHazir: false,
    sadeceWifi: true, otoBasla: true, xraySurum: '', surum: '', surumKod: 0,
    ikiliVar: false, kilavuzGoruldu: true, gunluk: [], guncelleme: null,
    istemciler: [], istemciAktifId: '', vpnDurum: 'kapali', vpnMesaj: '',
    vpnAdres: '', sonBaglantilar: [], istemciTrafik: [], qrBekliyor: false
  };

  // ------------------------------------------------------------------ yardımcı
  function kacis(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }
  var toastZaman = null;
  function toast(mesaj) {
    var t = $('#toast');
    if (!t) return;
    t.textContent = mesaj;
    t.classList.remove('gizli');
    if (toastZaman) clearTimeout(toastZaman);
    toastZaman = setTimeout(function () { t.classList.add('gizli'); }, 2800);
  }
  function odakta(sel) {
    var e = $(sel);
    return e && document.activeElement === e;
  }

  // ------------------------------------------------------------------ QR çizimi
  function qrCanvasCiz(el, metin, px) {
    if (typeof el === 'string') el = $(el);
    if (!el) return false;
    var q = null;
    try { q = window.QR.uret(metin, 'M'); } catch (e) { q = null; }
    if (!q) return false;
    px = px || 720;
    el.width = px;
    el.height = px;
    var ctx = el.getContext('2d');
    if (!ctx) return false;
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, px, px);
    var mod = Math.floor(px / (q.boyut + 8));
    var ic = mod * (q.boyut + 8);
    var bas = Math.floor((px - ic) / 2);
    ctx.fillStyle = '#0B1020';
    for (var r = 0; r < q.boyut; r++) {
      for (var c = 0; c < q.boyut; c++) {
        if (q.moduller[r * q.boyut + c]) {
          ctx.fillRect(bas + (c + 4) * mod, bas + (r + 4) * mod, mod, mod);
        }
      }
    }
    return true;
  }

  // ------------------------------------------------------------------ mod
  function modSec(m) {
    S.mod = m;
    var sunucu = $('#bolum-sunucu');
    var istemci = $('#bolum-istemci');
    if (sunucu) sunucu.classList.toggle('gizli', m !== 'sunucu');
    if (istemci) istemci.classList.toggle('gizli', m !== 'istemci');
    var bs = $('#mod-sunucu'), bi = $('#mod-istemci');
    if (bs) bs.classList.toggle('secili', m === 'sunucu');
    if (bi) bi.classList.toggle('secili', m === 'istemci');
    ciz();
  }

  // ------------------------------------------------------------------ çizim
  function durumEtiketi(d) {
    switch (d) {
      case 'calisiyor': return 'çalışıyor';
      case 'wifi-bekliyor': return 'Wi-Fi bekliyor';
      case 'internet-bekliyor': return 'internet bekliyor';
      case 'baslatiliyor': return 'başlatılıyor';
      case 'hata': return 'hata';
      default: return 'kapalı';
    }
  }

  function cizUst() {
    var d = S.durum;
    var vpnAcik = S.vpnDurum === 'bagli' || S.vpnDurum === 'baglaniyor';
    var rozet = $('#rozet');
    if (S.mod === 'istemci') {
      rozet.textContent = vpnAcik ? 'VPN açık' : 'kapalı';
      rozet.className = 'rozet ' + (S.vpnDurum === 'bagli' ? 'calisiyor' :
        (S.vpnDurum === 'hata' ? 'hata' : (vpnAcik ? 'bekliyor' : 'kapali')));
    } else {
      rozet.textContent = durumEtiketi(d);
      rozet.className = 'rozet ' + (d === 'calisiyor' ? 'calisiyor' :
        (d === 'hata' ? 'hata' : (d === 'kapali' ? 'kapali' : 'bekliyor')));
    }
  }

  function cizSunucu() {
    var d = S.durum;
    var btn = $('#btn-calisma');
    var acikMi = d !== 'kapali';
    btn.textContent = acikMi ? 'Durdur' : 'Başlat';
    btn.className = 'buyuk' + (acikMi ? ' durdur' : '');

    $('#durum-metin').textContent = S.mesaj || durumEtiketi(d);
    $('#cip-port').textContent = 'port ' + (S.profil.port || '—');
    $('#cip-ag').textContent = S.agMetni || '—';
    $('#cip-xray').textContent = 'xray ' + (S.xraySurum || '—');
    $('#durum-alt').textContent = S.yerelIp ? ('Yerel IP: ' + S.yerelIp) : '';
    if (S.dnsRapor) $('#dns-bilgi').textContent = S.dnsRapor;

    if (!odakta('#g-ad')) $('#g-ad').value = S.profil.ad || '';
    if (!odakta('#g-port')) $('#g-port').value = S.profil.port || '';
    if (!odakta('#g-dest')) $('#g-dest').value = S.profil.dest || '';
    if (!odakta('#g-dis')) $('#g-dis').value = S.profil.disAdres || '';

    var link = S.link || '';
    if (link) {
      $('#qr-kutu').classList.remove('gizli');
      $('#qr-bos').classList.add('gizli');
      qrCanvasCiz('#qr', link, 720);
      $('#link-metin').textContent = link;
    } else {
      $('#qr-kutu').classList.add('gizli');
      $('#qr-bos').classList.remove('gizli');
      $('#link-metin').textContent = '— (dış adres gerekli)';
    }
    $('#kod-metin').textContent = S.kod || '—';
    if (S.kod) {
      $('#qr-kod-kutu').classList.remove('gizli');
      qrCanvasCiz('#qr-kod', S.kod, 720);
    } else {
      $('#qr-kod-kutu').classList.add('gizli');
    }

    $('#a-uuid').textContent = S.profil.uuid || '—';
    $('#a-acik').textContent = S.profil.acik || '—';
    $('#a-sid').textContent = S.profil.sid || '—';

    var pl = $('#profil-liste');
    if (pl) {
      var h = '';
      for (var i = 0; i < S.profiller.length; i++) {
        var p = S.profiller[i];
        h += '<div class="satir' + (p.id === S.aktifId ? ' secili' : '') + '" data-profil="' +
          kacis(p.id) + '">' +
          '<div class="satir-adi"><b>' + kacis(p.ad) + (p.id === S.aktifId ? ' ✓' : '') + '</b>' +
          '<div>:' + kacis(p.port) + ' · ' + kacis(p.dest) +
          (p.disAdres ? ' · ' + kacis(p.disAdres) : '') +
          (p.hazir ? '' : ' · anahtarsız') + '</div></div>' +
          '<button class="tehlike" data-sil="' + kacis(p.id) + '">Sil</button>' +
          '</div>';
      }
      pl.innerHTML = h || '<div class="ince">Henüz profil yok.</div>';
    }

    $('#k-sadece-wifi').checked = !!S.sadeceWifi;
    $('#k-oto-basla').checked = !!S.otoBasla;

    var g = $('#gunluk');
    if (g) {
      var satirlar = S.gunluk || [];
      g.textContent = satirlar.length ? satirlar.slice(-60).join('\n') : '—';
      g.scrollTop = g.scrollHeight;
    }

    // ---- bağlananlar
    var bl = $('#baglananlar-liste');
    if (bl) bl.innerHTML = trafikHtml(S.sonBaglantilar, 'Henüz bağlanan yok.');
    var it = $('#istemci-trafik');
    if (it) it.innerHTML = trafikHtml(S.istemciTrafik, 'Henüz trafik yok.');
  }

  function trafikHtml(liste, bosYazi) {
    var h = '';
    liste = liste || [];
    for (var k = 0; k < liste.length; k++) {
      var b = liste[k];
      h += '<div class="satir satir-bag">' +
        '<span class="nokta' + (b.cevrimici ? ' canli' : '') + '"></span>' +
        '<div class="satir-adi"><b>' + kacis(b.ip) + '</b>' +
        '<div>' + kacis(b.sonZaman || '') + ' · ' + kacis(b.sayi) + ' bağlantı · ' +
        kacis(b.hedef || '') + '</div></div>' +
        '<span class="durum-etiket ' + (b.durum === 'accepted' ? 'kabul' : 'ret') + '">' +
        kacis(b.durum) + '</span></div>';
    }
    return h || '<div class="ince">' + kacis(bosYazi) + '</div>';
  }

  function cizIstemci() {
    var acikMi = S.vpnDurum === 'bagli' || S.vpnDurum === 'baglaniyor';
    var btn = $('#btn-vpn');
    btn.textContent = acikMi ? 'Kes' : 'Bağlan';
    btn.className = 'buyuk' + (acikMi ? ' durdur' : '');

    $('#vpn-metin').textContent = S.vpnMesaj || (acikMi ? 'Bağlı' : 'Kapalı');
    $('#vpn-adres').textContent = 'adres ' + (S.vpnAdres || '—');
    var d = S.vpnDurum;
    $('#vpn-durum').textContent = d === 'bagli' ? 'bağlı' :
      (d === 'baglaniyor' ? 'bağlanıyor' : (d === 'hata' ? 'hata' : 'kapalı'));

    var il = $('#istemci-liste');
    if (il) {
      var h = '';
      for (var i = 0; i < S.istemciler.length; i++) {
        var x = S.istemciler[i];
        var sec = x.id === S.istemciAktifId;
        h += '<div class="satir' + (sec ? ' secili' : '') + '" data-istemci="' + kacis(x.id) + '">' +
          '<div class="satir-adi"><b>' + kacis(x.ad) + (sec ? ' ✓' : '') + '</b>' +
          '<div>' + kacis(x.adres || x.yerel || '—') + ':' + kacis(x.port) +
          (x.yerel ? ' · yerel ' + kacis(x.yerel) : '') + '</div></div>' +
          '<button class="tehlike" data-istemci-sil="' + kacis(x.id) + '">Sil</button>' +
          '</div>';
      }
      il.innerHTML = h || '<div class="ince">Henüz sunucu eklenmedi.</div>';
    }
  }

  function ciz() {
    cizUst();
    cizSunucu();
    cizIstemci();
    $('#surum-bilgi').textContent = 'Üs ' + (S.surum || '?') + ' · Xray ' + (S.xraySurum || '?') +
      (S.ikiliVar ? '' : ' · ⚠ ikili yok');
    if (S.kilavuzGoruldu === false) $('#kilavuz').classList.remove('gizli');
  }

  function yukle(sessiz) {
    return cagir('durum').then(function (r) {
      if (!r || !r.ok) {
        if (!sessiz) toast((r && r.hata) || 'Durum okunamadı');
        return r;
      }
      S.durum = r.durum; S.mesaj = r.mesaj; S.profil = r.profil || {};
      S.link = r.link || ''; S.kod = r.kod || '';
      S.profiller = r.profiller || []; S.aktifId = r.aktifId || '';
      S.yerelIp = r.yerelIp || ''; S.agMetni = r.agMetni || ''; S.wifiHazir = !!r.wifiHazir;
      S.sadeceWifi = !!r.sadeceWifi; S.otoBasla = !!r.otoBasla;
      S.xraySurum = r.xraySurum || ''; S.surum = r.surum || ''; S.surumKod = r.surumKod || 0;
      S.ikiliVar = !!r.ikiliVar; S.kilavuzGoruldu = !!r.kilavuzGoruldu; S.gunluk = r.gunluk || [];
      S.istemciler = r.istemciler || []; S.istemciAktifId = r.istemciAktifId || '';
      S.vpnDurum = r.vpnDurum || 'kapali'; S.vpnMesaj = r.vpnMesaj || '';
      S.vpnAdres = r.vpnAdres || ''; S.sonBaglantilar = r.sonBaglantilar || [];
      S.istemciTrafik = r.istemciTrafik || [];
      S.dnsRapor = r.dnsRapor || '';
      ciz();
      return r;
    });
  }

  // ------------------------------------------------------------------ işlemler
  function istemciEkle(kod) {
    return cagir('istemciEkle', { a: kod }).then(function (r) {
      if (r && r.ok) {
        toast(r.mesaj || 'Sunucu eklendi');
        yukle(true);
        modSec('istemci');
      } else {
        toast((r && r.hata) || 'Kod geçersiz');
      }
      return r;
    });
  }

  function baglan() {
    if (S.vpnDurum === 'bagli' || S.vpnDurum === 'baglaniyor') {
      cagir('istemciKes').then(function () { toast('VPN kapatıldı'); yukle(true); });
      return;
    }
    if (!S.istemciler.length) { toast('Önce sunucu ekle (QR okut / kod yapıştır)'); return; }
    cagir('istemciBagla').then(function (r) {
      if (r && r.ok && r.izinGerek) {
        toast('VPN izni isteniyor…');
        cagir('vpnIzniIste');
        return;
      }
      if (r && !r.ok) toast(r.hata || 'Bağlanılamadı');
      else { toast('Bağlanılıyor…'); }
      yukle(true);
    });
  }

  // ------------------------------------------------------------------ olaylar
  function bagla() {
    $('#mod-sunucu').addEventListener('click', function () { modSec('sunucu'); });
    $('#mod-istemci').addEventListener('click', function () { modSec('istemci'); });

    $('#btn-calisma').addEventListener('click', function () {
      var acikMi = S.durum !== 'kapali';
      cagir(acikMi ? 'durdur' : 'baslat').then(function (r) {
        if (r && r.ok) { S.durum = r.durum; S.mesaj = r.mesaj; ciz(); }
        else toast((r && r.hata) || 'İşlem başarısız');
      });
    });

    $('#btn-kaydet').addEventListener('click', function () {
      var port = parseInt($('#g-port').value, 10);
      cagir('profilKaydet', {
        ad: $('#g-ad').value, port: isNaN(port) ? 0 : port,
        dest: $('#g-dest').value, disAdres: $('#g-dis').value
      }).then(function (r) {
        if (r && r.ok) { toast('Kaydedildi'); yukle(true); }
        else toast((r && r.hata) || 'Kaydedilemedi');
      });
    });

    $$('#dest-oneriler .dugme-cip').forEach(function (b) {
      b.addEventListener('click', function () {
        $('#g-dest').value = b.getAttribute('data-dest');
        toast('Hedef seçildi, kaydetmeyi unutma');
      });
    });

    $('#btn-dis-ip').addEventListener('click', function () {
      cagir('internetAdres').then(function (r) {
        if (r && r.ok && r.ip) {
          $('#ip-bilgi').textContent = 'Dış IP: ' + r.ip +
            ' — bu adres çoğu ev internetinde ortaktır (CGNAT); port yönlendirme ya da tünel gerekir.';
          toast('Dış IP: ' + r.ip);
        } else {
          $('#ip-bilgi').textContent = 'Dış adres bulunamadı (internet yok?).';
          toast('Bulunamadı');
        }
      });
    });

    $('#btn-upnp').addEventListener('click', function () {
      $('#upnp-bilgi').textContent = 'Modemle konuşuluyor…';
      cagir('portYonlendir').then(function (r) {
        if (r && r.ok) {
          $('#upnp-bilgi').textContent = (r.mesaj || 'Eklendi') +
            (r.disIp ? ' · dış IP: ' + r.disIp : '');
          toast('Port yönlendirme eklendi');
          yukle(true);
        } else {
          $('#upnp-bilgi').textContent = (r && r.hata) || 'UPnP başarısız';
          toast((r && r.hata) || 'UPnP başarısız');
        }
      });
    });

    $('#btn-dns-test').addEventListener('click', function () {
      $('#dns-bilgi').textContent = 'DNS deneniyor…';
      cagir('dnsTest').then(function (r) {
        if (r && r.ok) {
          $('#dns-bilgi').textContent = r.rapor || 'Sonuç boş';
          toast('DNS testi bitti');
          yukle(true);
        } else {
          $('#dns-bilgi').textContent = (r && r.hata) || 'DNS testi başarısız';
          toast((r && r.hata) || 'DNS testi başarısız');
        }
      });
    });

    $('#btn-dis-ip-yaz').addEventListener('click', function () {
      cagir('internetAdres').then(function (r) {
        if (!r || !r.ok || !r.ip) { toast('Dış adres bulunamadı (internet yok?)'); return; }
        $('#g-dis').value = r.ip;
        cagir('profilKaydet', { disAdres: r.ip }).then(function (r2) {
          if (r2 && r2.ok) {
            toast('Dış adres yazıldı: ' + r.ip);
            $('#ip-bilgi').textContent = 'Sabit IP kullanılıyor: ' + r.ip +
              ' — modeme port yönlendirme (8443/TCP) yapmayı unutma.';
            yukle(true);
          } else {
            toast((r2 && r2.hata) || 'Kaydedilemedi');
          }
        });
      });
    });

    $('#btn-qr-yerel').addEventListener('click', function () {
      if (!S.yerelIp) { toast('Yerel IP bulunamadı (Wi-Fi bağlı mı?)'); return; }
      $('#g-dis').value = S.yerelIp;
      cagir('profilKaydet', { disAdres: S.yerelIp }).then(function (r) {
        if (r && r.ok) { toast('Yerel IP (' + S.yerelIp + ') kaydedildi'); yukle(true); }
        else toast((r && r.hata) || 'Kaydedilemedi');
      });
    });

    $('#btn-link-kopya').addEventListener('click', function () {
      if (!S.link) { toast('Önce dış adres gir'); return; }
      cagir('pano', { a: S.link }).then(function (r) { toast(r && r.ok ? r.mesaj : 'Kopyalanamadı'); });
    });

    $('#btn-kod-kopya').addEventListener('click', function () {
      cagir('pano', { a: S.kod }).then(function (r) { toast(r && r.ok ? r.mesaj : 'Kopyalanamadı'); });
    });

    $('#btn-acik-kopya').addEventListener('click', function () {
      cagir('pano', { a: S.profil.acik || '' }).then(function (r) {
        toast(r && r.ok ? r.mesaj : 'Kopyalanamadı');
      });
    });

    $('#btn-yenile').addEventListener('click', function () {
      if (!window.confirm('Anahtarlar yenilenecek. Eski link/QR ile bağlanan istemciler kesilecek. Devam?')) return;
      cagir('anahtarUret').then(function (r) {
        if (r && r.ok) { toast(r.mesaj || 'Yenilendi'); yukle(true); }
        else toast((r && r.hata) || 'Yenilenemedi');
      });
    });

    $('#btn-profil-ekle').addEventListener('click', function () {
      cagir('profilEkle').then(function (r) {
        if (r && r.ok) { toast('Yeni sunucu oluşturuldu'); yukle(true); }
        else toast((r && r.hata) || 'Oluşturulamadı');
      });
    });

    $('#profil-liste').addEventListener('click', function (ev) {
      var sil = ev.target.getAttribute && ev.target.getAttribute('data-sil');
      if (sil) {
        if (!window.confirm('Bu profil silinsin mi?')) return;
        cagir('profilSil', { a: sil }).then(function (r) {
          if (r && r.ok) { toast('Silindi'); yukle(true); } else toast('Silinemedi');
        });
        return;
      }
      var satir = ev.target.closest ? ev.target.closest('[data-profil]') : null;
      if (!satir) return;
      var id = satir.getAttribute('data-profil');
      if (id && id !== S.aktifId) {
        cagir('profilSec', { a: id }).then(function (r) {
          if (r && r.ok) { toast('Profil seçildi'); yukle(true); }
        });
      }
    });

    // ---- istemci
    $('#btn-vpn').addEventListener('click', baglan);

    $('#btn-qr-tara').addEventListener('click', function () {
      S.qrBekliyor = true;
      cagir('qrBasla').then(function (r) {
        if (!r || !r.ok) { S.qrBekliyor = false; toast('Kamera açılamadı'); }
      });
    });

    $('#btn-istemci-ekle').addEventListener('click', function () {
      var kod = $('#g-istemci-kod').value.trim();
      if (!kod) { toast('Kodu yapıştır'); return; }
      istemciEkle(kod).then(function (r) {
        if (r && r.ok) $('#g-istemci-kod').value = '';
      });
    });

    $('#istemci-liste').addEventListener('click', function (ev) {
      var sil = ev.target.getAttribute && ev.target.getAttribute('data-istemci-sil');
      if (sil) {
        if (!window.confirm('Bu sunucu silinsin mi?')) return;
        cagir('istemciSil', { a: sil }).then(function (r) {
          if (r && r.ok) { toast('Silindi'); yukle(true); } else toast('Silinemedi');
        });
        return;
      }
      var satir = ev.target.closest ? ev.target.closest('[data-istemci]') : null;
      if (!satir) return;
      var id = satir.getAttribute('data-istemci');
      if (id && id !== S.istemciAktifId) {
        cagir('istemciSec', { a: id }).then(function (r) {
          if (r && r.ok) { toast('Sunucu seçildi'); yukle(true); }
        });
      }
    });

    $('#btn-istemci-yenile').addEventListener('click', function () {
      cagir('baglananlar').then(function () { yukle(true); toast('Yenilendi'); });
    });

    $('#btn-baglanan-yenile').addEventListener('click', function () {
      cagir('baglananlar').then(function (r) {
        if (r && r.ok) { S.sonBaglantilar = r.liste || []; cizSunucu(); toast('Yenilendi'); }
      });
    });

    $('#btn-baglanan-temizle').addEventListener('click', function () {
      cagir('baglananlarTemizle').then(function (r) {
        if (r && r.ok) { S.sonBaglantilar = r.liste || []; cizSunucu(); toast('Temizlendi'); }
      });
    });

    $('#k-sadece-wifi').addEventListener('change', function () {
      cagir('ayarYaz', { a: 'sadeceWifi', b: this.checked }).then(function () { yukle(true); });
    });
    $('#k-oto-basla').addEventListener('change', function () {
      cagir('ayarYaz', { a: 'otoBasla', b: this.checked }).then(function () { yukle(true); });
    });

    $('#btn-gunluk-kopya').addEventListener('click', function () {
      var satirlar = S.gunluk || [];
      if (!satirlar.length) { toast('Günlük boş'); return; }
      var metin = 'Üs ' + (S.surum || '?') + ' günlük (' + satirlar.length + ' satır)\n' + satirlar.join('\n');
      cagir('pano', { a: metin, b: 120 }).then(function (r) {
        toast(r && r.ok ? 'Günlük kopyalandı' : 'Kopyalanamadı');
      });
    });

    $('#btn-gunluk-temizle').addEventListener('click', function () {
      cagir('gunlukTemizle').then(function () { yukle(true); });
    });

    $('#btn-guncelleme').addEventListener('click', function () {
      cagir('guncellemeKontrol').then(function (r) {
        if (r && r.ok && r.guncel) toast('Güncel: ' + (r.mevcut || ''));
        else if (r && r.ok) guncellemeGoster(r);
        else toast((r && r.hata) || 'Denetlenemedi');
      });
    });

    $('#gunc-indir').addEventListener('click', function () {
      var g = S.guncelleme;
      if (!g) return;
      $('#gunc-durum').textContent = 'İndiriliyor…';
      cagir('guncellemeIndir', { a: g.url }).then(function (r) {
        if (!r || !r.ok) { $('#gunc-durum').textContent = (r && r.hata) || 'İndirme başarısız'; return; }
        $('#gunc-durum').textContent = 'Kurulum ekranı açılıyor…';
        cagir('guncellemeKur').then(function (r2) {
          $('#gunc-durum').textContent = (r2 && (r2.mesaj || r2.hata)) || '';
        });
      });
    });

    $('#gunc-sayfa').addEventListener('click', function () {
      cagir('guncellemeAc', { a: S.guncelleme ? S.guncelleme.sayfa : '' });
    });
    $('#gunc-tekrar').addEventListener('click', function () {
      cagir('guncellemeKontrol').then(function (r) {
        if (r && r.ok && r.guncel) {
          $('#guncelleme-katman').classList.add('gizli');
          toast('Güncel');
        } else if (r && r.ok) guncellemeGoster(r);
      });
    });

    $('#kilavuz-kapat').addEventListener('click', function () {
      cagir('kilavuzKapat').then(function () {
        $('#kilavuz').classList.add('gizli');
        S.kilavuzGoruldu = true;
      });
    });
  }

  // ------------------------------------------------------------------ güncelleme
  function guncellemeGoster(g) {
    S.guncelleme = g;
    $('#gunc-notlar').textContent = g.notlar || '';
    $('#gunc-durum').textContent = 'Yeni sürüm: v' + (g.surum || '?') + ' · mevcut: ' +
      (g.mevcut || '?');
    $('#guncelleme-katman').classList.remove('gizli');
  }

  window.__olay = function (zarf) {
    var ad = zarf && zarf.olay;
    var v = zarf ? zarf.veri : null;
    if (ad === 'durum') {
      yukle(true);
    } else if (ad === 'vpn') {
      if (v && v.ok === false) toast(v.hata || 'VPN izni verilmedi');
      yukle(true);
    } else if (ad === 'qr') {
      if (S.qrBekliyor) {
        S.qrBekliyor = false;
        if (typeof v === 'string' && v.length > 0) istemciEkle(v);
      }
    } else if (ad === 'qrHata') {
      S.qrBekliyor = false;
      toast(String(v || 'QR okunamadı'));
    } else if (ad === 'guncelleme') {
      if (v && v.durum === 'indiriliyor') {
        $('#gunc-durum').textContent = 'İndiriliyor… %' + v.yuzde;
      } else if (v && v.durum === 'indirildi') {
        $('#gunc-durum').textContent = 'İndirildi';
      } else if (v && v.ok === false) {
        $('#gunc-durum').textContent = v.hata || 'Hata';
      } else if (v && v.ok) {
        guncellemeGoster(v);
      }
    }
  };

  // ------------------------------------------------------------------ başlat
  function basla() {
    bagla();
    yukle(true);
    setInterval(function () { yukle(true); }, 4000);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', basla);
  } else {
    basla();
  }
})();
