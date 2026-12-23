/* Üs — arayüz duman testi (bağımlılıksız mini DOM, node ile çalışır).
   Kullanım: node tools/ui_test.js */
'use strict';
const fs = require('fs');
const vm = require('vm');
const path = require('path');

const kok = path.join(__dirname, '..');
let gecen = 0, kalan = 0;
function ok(kosul, ad) {
  if (kosul) { gecen++; console.log('  gecti: ' + ad); }
  else { kalan++; console.log('  KALDI: ' + ad); }
}

// ---------------- sahte DOM ----------------
const dugumler = new Map();

function yeniDugum(sel, id) {
  const siniflar = new Set();
  const din = {};
  const oz = {};
  const el = {
    id: id || null,
    __sel: sel,
    textContent: '',
    value: '',
    checked: false,
    width: 0,
    height: 0,
    style: {},
    children: [],
    getContext() {
      return {
        fillStyle: '',
        fillRect() {},
        canvas: {},
      };
    },
  };
  Object.defineProperty(el, 'className', {
    get: () => Array.from(siniflar).join(' '),
    set: (v) => { siniflar.clear(); String(v).split(/\s+/).filter(Boolean).forEach((x) => siniflar.add(x)); }
  });
  el.classList = {
    add: (c) => siniflar.add(c),
    remove: (c) => siniflar.delete(c),
    contains: (c) => siniflar.has(c),
    toggle: (c, z) => {
      const a = z === undefined ? !siniflar.has(c) : !!z;
      if (a) siniflar.add(c); else siniflar.delete(c);
      return a;
    }
  };
  el.addEventListener = (ad, f) => { (din[ad] = din[ad] || []).push(f); };
  el.removeEventListener = () => {};
  el.uyar = (ad, ev) => {
    (din[ad] || []).forEach((f) => f(Object.assign({ target: el, stopPropagation() {}, preventDefault() {} }, ev || {})));
  };
  el.click = () => el.uyar('click');
  el.getAttribute = (a) => (a in oz ? oz[a] : null);
  el.setAttribute = (a, v) => { oz[a] = String(v); };
  el.matches = () => false;
  el.closest = () => null;
  el.scrollHeight = 100;
  el.scrollTop = 0;
  Object.defineProperty(el, 'innerHTML', {
    get: () => el.__html || '',
    set: (v) => { el.__html = String(v); }
  });
  return el;
}

function getir(sel) {
  if (!dugumler.has(sel)) dugumler.set(sel, yeniDugum(sel, sel.charAt(0) === '#' ? sel.slice(1) : null));
  return dugumler.get(sel);
}

// index.html'deki tüm id'leri ve data-... düğmelerini düğüm olarak tohumla
const html = fs.readFileSync(path.join(kok, 'app', 'assets', 'ui', 'index.html'), 'utf8');
const idRe = /id="([A-Za-z0-9_-]+)"/g;
let m;
while ((m = idRe.exec(html))) getir('#' + m[1]);

const document = {
  readyState: 'complete',
  activeElement: { id: '' },
  querySelector: (s) => (dugumler.has(s) ? dugumler.get(s) : (s.charAt(0) === '#' ? null : getir(s))),
  querySelectorAll: (s) => {
    // "#dest-oneriler .dugme-cip" → sabit üç düğme
    if (s === '#dest-oneriler .dugme-cip') return [];
    return [];
  },
  getElementById: (id) => dugumler.get('#' + id) || null,
  createElement: (tag) => yeniDugum(tag),
  addEventListener: () => {},
  documentElement: {},
};
document.documentElement = { classList: { toggle() {}, add() {}, remove() {} } };

// ---------------- köprü sahtesi ----------------
const cagrilar = [];
const cevaplar = {
  durum: () => durumYaniti(),
};
function durumYaniti(ek) {
  return Object.assign({
    ok: true,
    durum: 'calisiyor',
    mesaj: 'Port 8443 · hedef www.turkiye.gov.tr',
    surum: '1.0.0', surumKod: 10000, xraySurum: '26.12.22', ikiliVar: true,
    sadeceWifi: true, otoBasla: true, wifiHazir: true,
    agMetni: 'Wi-Fi bağlı · internet var', yerelIp: '192.168.1.44',
    profil: {
      id: 'abcd1234', ad: 'Ev', port: 8443, dest: 'www.turkiye.gov.tr',
      uuid: '11111111-2222-3333-4444-555555555555',
      ozel: 'OZEL', acik: 'ACIKANAHTAR', sid: 'a1b2c3d4', disAdres: 'ev.duckdns.org',
      fp: 'chrome', akis: 'xtls-rprx-vision'
    },
    link: 'vless://11111111-2222-3333-4444-555555555555@ev.duckdns.org:8443?type=tcp&encryption=none' +
      '&security=reality&pbk=ACIKANAHTAR&fp=chrome&sni=www.turkiye.gov.tr&sid=a1b2c3d4&spx=%2F' +
      '&flow=xtls-rprx-vision#Ev',
    kod: 'USN1|eyJzIjoiRXYifQ',
    profiller: [
      { id: 'abcd1234', ad: 'Ev', port: 8443, dest: 'www.turkiye.gov.tr', disAdres: 'ev.duckdns.org', hazir: true }
    ],
    aktifId: 'abcd1234',
    kilavuzGoruldu: true,
    gunluk: ['— başlatıldı · port 8443 · hedef www.turkiye.gov.tr —'],
    vpnDurum: 'kapali', vpnMesaj: '', vpnAdres: '', vpnIzinGerek: false,
    istemciler: [
      { id: 'c1', ad: 'Ev', adres: 'ev.duckdns.org', yerel: '192.168.1.44', port: 8443, dest: 'www.turkiye.gov.tr' }
    ],
    istemciAktifId: 'c1',
    istemciTrafik: [
      { ip: '10.10.0.2', sayi: 5, sonZaman: '2026/12/23 22:06:10', hedef: 'tcp:www.google.com:443',
        durum: 'accepted', email: '', cevrimici: true }
    ],
    sonBaglantilar: [
      { ip: '192.168.1.77', sayi: 3, sonZaman: '2026/12/23 19:05:35', hedef: 'tcp:example.com:443',
        durum: 'accepted', email: 'us', cevrimli: true, cevrimici: true }
    ]
  }, ek || {});
}

let sonCevap = null;
const Android = {
  cagir(metot, argsJson, cbId) {
    cagrilar.push({ metot, args: JSON.parse(argsJson || '{}') });
    let cevap = { ok: true, mesaj: 'tamam' };
    if (cevaplar[metot]) cevap = cevaplar[metot](JSON.parse(argsJson || '{}'));
    sonCevap = cevap;
    setTimeout(() => pencere.__cevap(cbId, cevap), 0);
  }
};

// ---------------- pencerе / vm ----------------
const pencere = {
  document, Android,
  console,
  setTimeout, clearTimeout, setInterval: () => 1, clearInterval: () => {},
  Promise, JSON, Math, Date, Array, Object, String, Number, isNaN, parseInt, parseFloat,
  encodeURIComponent, decodeURIComponent,
};
pencere.window = pencere;
pencere.confirm = () => true;
const ctx = vm.createContext(pencere);

// önce QR modülleri (mühürden gelen saf JS)
vm.runInContext(fs.readFileSync(path.join(kok, 'app', 'assets', 'ui', 'qr-tablo.js'), 'utf8'), ctx, { filename: 'qr-tablo.js' });
vm.runInContext(fs.readFileSync(path.join(kok, 'app', 'assets', 'ui', 'qr.js'), 'utf8'), ctx, { filename: 'qr.js' });

// ---------------- testler ----------------
function bekle(ms) { return new Promise((r) => setTimeout(r, ms || 5)); }

(async function () {
  console.log('— index.html');
  ok(getir('#btn-calisma') !== null && html.includes('id="btn-calisma"'), 'başlat/durdur düğmesi var');
  ok(html.includes('id="qr"') && html.includes('id="qr-kutu"'), 'QR tuvali var');
  ok(html.includes('id="link-metin"') && html.includes('id="kod-metin"'), 'link + eşleştirme kodu alanları var');
  ok(html.includes('id="g-port"') && html.includes('id="g-dest"') && html.includes('id="g-dis"'), 'sunucu formu alanları var');
  ok(html.includes('id="guncelleme-katman"') && html.includes('id="kilavuz"'), 'güncelleme + kılavuz katmanı var');
  ok(html.includes('qr.js') && html.includes('qr-tablo.js'), 'QR betikleri sayfaya bağlı');
  // YerelSunucu yalnız "<jeton>/ui/..." yollarını sunar: göreli yollar "ui/" ile başlamalı
  const varliklar = [];
  const vRe = /(?:href|src)="([^"]+)"/g;
  let vm2;
  while ((vm2 = vRe.exec(html))) varliklar.push(vm2[1]);
  ok(varliklar.length >= 4 && varliklar.every((u) => u.startsWith('ui/')),
    'tüm yerel varlık yolları "ui/" ile başlıyor (' + varliklar.join(', ') + ')');
  ok(varliklar.every((u) => fs.existsSync(path.join(kok, 'app', 'assets', u))),
    'tüm yerel varlıklar assets/ içinde var');

  console.log('— QR');
  const q = pencere.QR.uret(durumYaniti().link, 'M');
  ok(q && q.boyut > 20, 'vless linki QR matrisine dönüştü (boyut ' + (q && q.boyut) + ')');
  ok(pencere.QR.uret('USN1|eyJzIjoiRXYifQ', 'M').boyut > 0, 'eşleştirme kodu da QR olabiliyor');

  console.log('— uygulama.js');
  vm.runInContext(fs.readFileSync(path.join(kok, 'app', 'assets', 'ui', 'uygulama.js'), 'utf8'), ctx, { filename: 'uygulama.js' });
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'durum'), 'açılışta durum çağrıldı');
  ok(getir('#rozet').textContent === 'çalışıyor', 'rozet "çalışıyor"');
  ok(getir('#btn-calisma').textContent === 'Durdur', 'düğme "Durdur" oldu');
  ok(getir('#cip-port').textContent === 'port 8443', 'port çipi 8443');
  ok(getir('#link-metin').textContent.indexOf('vless://') === 0, 'link yazıldı');
  ok(getir('#kod-metin').textContent.indexOf('USN1|') === 0, 'kod yazıldı');
  ok(getir('#qr').width === 720, 'QR tuvaline çizim yapıldı');
  ok(getir('#g-dest').value === 'www.turkiye.gov.tr', 'hedef alanı profilden dolduruldu');
  ok(getir('#profil-liste').innerHTML.indexOf('abcd1234') >= 0, 'profil listesi çizildi');

  console.log('— etkileşim');
  cagrilar.length = 0;
  getir('#btn-calisma').click();
  await bekle(20);
  ok(cagrilar.length > 0 && cagrilar[0].metot === 'durdur', 'çalışırken düğme "durdur" çağırır');

  cagrilar.length = 0;
  getir('#g-port').value = '2443';
  getir('#g-dest').value = 'www.microsoft.com';
  getir('#g-dis').value = 'ev.duckdns.org';
  getir('#btn-kaydet').click();
  await bekle(20);
  const kaydet = cagrilar.find((c) => c.metot === 'profilKaydet');
  ok(kaydet && kaydet.args.port === 2443, 'kaydet portu sayı olarak gönderdi');
  ok(kaydet && kaydet.args.dest === 'www.microsoft.com', 'kaydet hedefi gönderdi');
  ok(kaydet && kaydet.args.disAdres === 'ev.duckdns.org', 'kaydet dış adresi gönderdi');

  cagrilar.length = 0;
  getir('#btn-link-kopya').click();
  await bekle(20);
  const kopya = cagrilar.find((c) => c.metot === 'pano');
  ok(kopya && kopya.args.a.indexOf('vless://') === 0, 'link kopyalama panoya vless linki verdi');

  cagrilar.length = 0;
  getir('#btn-yenile').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'anahtarUret'), 'anahtar yenile çağrıldı');

  cagrilar.length = 0;
  getir('#btn-dis-ip').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'internetAdres'), 'dış IP istendi');

  console.log('— olaylar');
  pencere.__olay({ olay: 'durum', veri: null });
  await bekle(20);
  pencere.__olay({
    olay: 'guncelleme',
    veri: { ok: true, guncel: false, surum: '1.1.0', mevcut: '1.0.0', url: 'https://x/Us.apk', notlar: 'notlar' }
  });
  ok(!getir('#guncelleme-katman').classList.contains('gizli'), 'güncelleme katmanı açıldı');
  ok(getir('#gunc-durum').textContent.indexOf('1.1.0') >= 0, 'yeni sürüm yazıldı');

  console.log('— 1.2.0: mod sekmeleri, istemci (VPN), QR okuma, bağlananlar');
  ok(html.includes('id="mod-sunucu"') && html.includes('id="mod-istemci"'), 'mod sekmeleri var');
  ok(html.includes('id="bolum-istemci"') && html.includes('id="btn-vpn"'), 'istemci bölümü + Bağlan düğmesi var');
  ok(html.includes('id="btn-qr-tara"') && html.includes('id="g-istemci-kod"'), 'QR tara + kod ekle alanları var');
  ok(html.includes('id="baglananlar-liste"'), 'bağlananlar listesi var');
  ok(html.includes('id="istemci-trafik"'), 'istemci trafik listesi var');
  ok(html.includes('id="btn-dis-ip-yaz"'), 'Dış IP\'yi adres yaz düğmesi var');
  ok(html.includes('id="btn-upnp"'), 'UPnP otomatik port yönlendirme düğmesi var');
  ok(html.includes('id="btn-gunluk-kopya"'), 'günlük kopyalama düğmesi var');
  ok(html.includes('id="qr-kod"') && html.includes('id="qr-kod-kutu"'), 'USN1 kodu için ikinci QR tuvali var');
  ok(html.includes('android') === false, 'html android referansı yok');

  ok(getir('#istemci-liste').innerHTML.indexOf('ev.duckdns.org') >= 0, 'istemci listesi çizildi');
  ok(getir('#baglananlar-liste').innerHTML.indexOf('192.168.1.77') >= 0, 'bağlananlar listesi çizildi');
  ok(getir('#istemci-trafik').innerHTML.indexOf('www.google.com') >= 0, 'istemci trafik listesi çizildi');
  ok(getir('#baglananlar-liste').innerHTML.indexOf('nokta canli') >= 0, 'çevrimiçi noktası yeşil');

  getir('#mod-istemci').click();
  await bekle(10);
  ok(!getir('#bolum-istemci').classList.contains('gizli'), 'istemci sekmesi açıldı');
  ok(getir('#bolum-sunucu').classList.contains('gizli'), 'sunucu bölümü gizlendi');
  ok(getir('#mod-istemci').classList.contains('secili'), 'istemci sekmesi seçili');
  getir('#mod-sunucu').click();
  await bekle(10);
  ok(!getir('#bolum-sunucu').classList.contains('gizli'), 'sunucu sekmesine dönüldü');

  cagrilar.length = 0;
  getir('#btn-vpn').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'istemciBagla'), 'Bağlan → istemciBagla çağrıldı');

  cagrilar.length = 0;
  getir('#btn-qr-tara').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'qrBasla'), 'QR tara → kamera açıldı (qrBasla)');
  cagrilar.length = 0;
  pencere.__olay({ olay: 'qr', veri: durumYaniti().kod });
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'istemciEkle' && c.args.a === durumYaniti().kod),
    'QR okununca istemciEkle çağrıldı (kod aynen gönderildi)');

  cagrilar.length = 0;
  pencere.__olay({ olay: 'qrHata', veri: 'Kamera izni verilmedi' });
  await bekle(10);
  ok(getir('#toast').textContent.indexOf('Kamera') >= 0, 'qrHata toast gösterdi');

  cagrilar.length = 0;
  cevaplar.internetAdres = () => ({ ok: true, ip: '85.104.22.7' });
  getir('#btn-dis-ip-yaz').click();
  await bekle(20);
  const yaz = cagrilar.find((c) => c.metot === 'profilKaydet');
  ok(yaz && yaz.args.disAdres === '85.104.22.7', 'Dış IP adres alanına yazıldı (profilKaydet disAdres)');
  delete cevaplar.internetAdres;

  cagrilar.length = 0;
  cevaplar.dnsTest = () => ({ ok: true, rapor: '192.168.1.1 ✓ · 1.1.1.1 ✗ · DoH 8.8.8.8 ✗ → seçilen: 192.168.1.1' });
  getir('#btn-dns-test').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'dnsTest'), 'DNS test düğmesi dnsTest çağırır');
  ok(getir('#dns-bilgi').textContent.indexOf('192.168.1.1 ✓') >= 0, 'DNS raporu bilgi satırına yazıldı');
  delete cevaplar.dnsTest;

  cagrilar.length = 0;
  cevaplar.portYonlendir = () => ({ ok: true, mesaj: 'Port yönlendirme eklendi', disIp: '85.104.22.7' });
  getir('#btn-upnp').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'portYonlendir'), 'UPnP düğmesi portYonlendir çağırır');
  ok(getir('#upnp-bilgi').textContent.indexOf('85.104.22.7') >= 0, 'UPnP sonucu bilgi satırına yazıldı');
  delete cevaplar.portYonlendir;

  cagrilar.length = 0;
  getir('#btn-gunluk-kopya').click();
  await bekle(20);
  const gk = cagrilar.find((c) => c.metot === 'pano');
  ok(gk && gk.args.a.indexOf('günlük') >= 0, 'günlük kopyalama panoya metin verdi');

  cagrilar.length = 0;
  getir('#btn-baglanan-yenile').click();
  await bekle(20);
  ok(cagrilar.some((c) => c.metot === 'baglananlar'), 'bağlananlar yenilendi');

  console.log('');
  console.log('geçen: ' + gecen + ', kalan: ' + kalan);
  process.exit(kalan ? 1 : 0);
})();
