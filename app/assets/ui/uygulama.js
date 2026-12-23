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
    durum: 'kapali', mesaj: '', profil: {}, link: '', kod: '',
    profiller: [], aktifId: '', yerelIp: '', agMetni: '', wifiHazir: false,
    sadeceWifi: true, otoBasla: true, xraySurum: '', surum: '', surumKod: 0,
    ikiliVar: false, kilavuzGoruldu: true, gunluk: [], guncelleme: null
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

  // ------------------------------------------------------------------ QR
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

  function ciz() {
    var d = S.durum;
    var rozet = $('#rozet');
    rozet.textContent = durumEtiketi(d);
    rozet.className = 'rozet ' + (d === 'calisiyor' ? 'calisiyor' :
      (d === 'hata' ? 'hata' : (d === 'kapali' ? 'kapali' : 'bekliyor')));

    var btn = $('#btn-calisma');
    var acikMi = d !== 'kapali';
    btn.textContent = acikMi ? 'Durdur' : 'Başlat';
    btn.className = 'buyuk' + (acikMi ? ' durdur' : '');

    $('#durum-metin').textContent = S.mesaj || durumEtiketi(d);
    $('#cip-port').textContent = 'port ' + (S.profil.port || '—');
    $('#cip-ag').textContent = S.agMetni || '—';
    $('#cip-xray').textContent = 'xray ' + (S.xraySurum || '—');
    $('#durum-alt').textContent = S.yerelIp ? ('Yerel IP: ' + S.yerelIp) : '';

    // form alanları (kullanıcı yazarken ezme)
    if (!odakta('#g-ad')) $('#g-ad').value = S.profil.ad || '';
    if (!odakta('#g-port')) $('#g-port').value = S.profil.port || '';
    if (!odakta('#g-dest')) $('#g-dest').value = S.profil.dest || '';
    if (!odakta('#g-dis')) $('#g-dis').value = S.profil.disAdres || '';

    // QR + link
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

    // anahtarlar
    $('#a-uuid').textContent = S.profil.uuid || '—';
    $('#a-acik').textContent = S.profil.acik || '—';
    $('#a-sid').textContent = S.profil.sid || '—';

    // profiller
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

    // ayarlar
    $('#k-sadece-wifi').checked = !!S.sadeceWifi;
    $('#k-oto-basla').checked = !!S.otoBasla;

    // günlük
    var g = $('#gunluk');
    if (g) {
      var satirlar = S.gunluk || [];
      g.textContent = satirlar.length ? satirlar.slice(-60).join('\n') : '—';
      g.scrollTop = g.scrollHeight;
    }

    // sürüm
    $('#surum-bilgi').textContent = 'Üs ' + (S.surum || '?') + ' · Xray ' + (S.xraySurum || '?') +
      (S.ikiliVar ? '' : ' · ⚠ ikili yok');

    // kılavuz
    if (S.kilavuzGoruldu === false) $('#kilavuz').classList.remove('gizli');
  }

  function yukle(sessiz) {
    return cagir('durum').then(function (r) {
      if (!r || !r.ok) {
        if (!sessiz) toast((r && r.hata) || 'Durum okunamadı');
        return r;
      }
      S = {
        durum: r.durum, mesaj: r.mesaj, profil: r.profil || {}, link: r.link || '',
        kod: r.kod || '', profiller: r.profiller || [], aktifId: r.aktifId || '',
        yerelIp: r.yerelIp || '', agMetni: r.agMetni || '', wifiHazir: !!r.wifiHazir,
        sadeceWifi: !!r.sadeceWifi, otoBasla: !!r.otoBasla,
        xraySurum: r.xraySurum || '', surum: r.surum || '', surumKod: r.surumKod || 0,
        ikiliVar: !!r.ikiliVar, kilavuzGoruldu: !!r.kilavuzGoruldu, gunluk: r.gunluk || [],
        guncelleme: S.guncelleme
      };
      ciz();
      return r;
    });
  }

  // ------------------------------------------------------------------ olaylar
  function bagla() {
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

    $('#btn-kod-al').addEventListener('click', function () {
      var kod = $('#g-kod').value.trim();
      if (!kod) { toast('Kodu yapıştır'); return; }
      cagir('profilIceAl', { a: kod }).then(function (r) {
        if (r && r.ok) { $('#g-kod').value = ''; toast(r.mesaj || 'Kaydedildi'); yukle(true); }
        else toast((r && r.hata) || 'Kod geçersiz');
      });
    });

    $('#k-sadece-wifi').addEventListener('change', function () {
      cagir('ayarYaz', { a: 'sadeceWifi', b: this.checked }).then(function () { yukle(true); });
    });
    $('#k-oto-basla').addEventListener('change', function () {
      cagir('ayarYaz', { a: 'otoBasla', b: this.checked }).then(function () { yukle(true); });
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
