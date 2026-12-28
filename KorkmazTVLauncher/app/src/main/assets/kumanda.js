// KORKMAZ TV telefon kumandasi
'use strict';
const $ = (s) => document.querySelector(s);
const oku = (a) => { try { return localStorage.getItem(a) || ''; } catch (e) { return ''; } };
const sakla = (a, d) => { try { localStorage.setItem(a, d); } catch (e) {} };
let pin = oku('pin');
// TV'deki QR kod buraya "#p=PIN" ile gelir: PIN'i kaydet, adresten sil.
(function qrPin() {
  const m = /^#p=(\d{4})$/.exec(location.hash);
  if (!m) return;
  pin = m[1];
  sakla('pin', pin);
  history.replaceState(null, '', location.pathname);
})();

function toast(m) {
  const t = $('#toast');
  t.textContent = m;
  t.classList.add('on');
  clearTimeout(toast.z);
  toast.z = setTimeout(() => t.classList.remove('on'), 1800);
}

function titre() { if (navigator.vibrate) navigator.vibrate(12); }

function simge(ad) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  const u = document.createElementNS('http://www.w3.org/2000/svg', 'use');
  u.setAttribute('href', '#' + ad);
  s.appendChild(u);
  return s;
}

// ---- TV ile konusma ----
// TV kapaliyken istek dakikalarca beklemesin diye 6 saniyede birakilir.
function api(yol, secenek) {
  const o = secenek || {};
  const c = new AbortController();
  const z = setTimeout(() => c.abort(), o.sure || 6000);
  o.signal = c.signal;
  o.headers = { 'X-Pin': pin };
  return fetch('/api/' + yol, o).then((r) => {
    if (r.status === 401) { pinIste(); throw new Error('pin'); }
    if (r.status === 429) { pinIste(); throw new Error('bekle'); }
    return r.json().then((d) => {
      baglanti(true);
      if (!r.ok) throw new Error('ret');
      return d;
    });
  }).catch((e) => {
    if (!['pin', 'ret', 'bekle'].includes(e.message)) baglanti(false);
    throw e;
  }).finally(() => clearTimeout(z));
}

/** Basarili olursa mesaji gosterir; olmazsa nedenini soyler. */
function gonder(yol, govde, mesaj) {
  return api(yol, { method: 'POST', body: govde || '' })
    .then(() => { if (mesaj) toast(mesaj); })
    .catch((e) => { if (e.message !== 'pin' && e.message !== 'bekle') toast(e.message === 'ret' ? 'TV bunu açamadı' : 'TV yanıt vermiyor'); });
}

function tus(kod, uzun) {
  titre();
  gonder('tus?k=' + kod + (uzun ? '&uzun=1' : ''));
}

// ---- Tema: TV ile ortak. TV'den gelen deger esas; telefondan degisince TV'ye de yazilir. ----
const TEMALAR = ['siyah', 'beyaz', 'kirmizi'];
let tema = '';
function temaUygula(t) {
  tema = TEMALAR.includes(t) ? t : 'siyah';
  document.documentElement.className = tema;
  const m = document.querySelector('meta[name=theme-color]');
  if (m) m.content = { siyah: '#0E1013', beyaz: '#FFFFFF', kirmizi: '#1A0D11' }[tema];
  sakla('tema', tema);
}
temaUygula(oku('tema'));
$('#temaDugme').addEventListener('click', () => {
  temaUygula(TEMALAR[(TEMALAR.indexOf(tema) + 1) % 3]);
  titre();
  gonder('tema?t=' + tema);
});

// ---- Alttan acilan paneller ----
let panel = null;
function panelAc(id) {
  panelKapat();
  panel = $('#' + id);
  panel.classList.add('on');
  $('#perde').classList.add('on');
  const g = panel.querySelector('input');
  if (g) { g.value = ''; g.focus(); }
}
function panelKapat() {
  if (!panel) return;
  panel.classList.remove('on');
  $('#perde').classList.remove('on');
  if (document.activeElement) document.activeElement.blur();
  panel = null;
}
$('#perde').addEventListener('click', panelKapat);
document.addEventListener('click', (e) => {
  const ac = e.target.closest('[data-ac]');
  if (ac) { titre(); panelAc(ac.dataset.ac); } else if (e.target.closest('[data-kapat]')) panelKapat();
});

// ---- PIN ----
function pinIste() {
  if ($('#pinEkran').classList.contains('on')) return;
  panelKapat();
  $('#pinEkran').classList.add('on');
  setTimeout(() => $('#pinGir').focus(), 50);
}
function pinDene() {
  pin = $('#pinGir').value.trim();
  $('#pinHata').textContent = '';
  api('durum').then((d) => {
    sakla('pin', pin);
    $('#pinEkran').classList.remove('on');
    $('#pinGir').value = '';
    $('#pinGir').blur();
    durumYaz(d);
    listeleriAl();
  }).catch((e) => {
    $('#pinHata').textContent = e.message === 'pin' ? 'PIN yanlış. TV ekranında saatin altına bakın.'
      : e.message === 'bekle' ? 'Çok fazla yanlış deneme. Birkaç dakika bekleyin.' : 'TV yanıt vermiyor.';
    $('#pinGir').select();
  });
}
$('#pinTamam').addEventListener('click', pinDene);
$('#pinGir').addEventListener('input', () => { if (/^\d{4}$/.test($('#pinGir').value)) pinDene(); });
$('#pinGir').addEventListener('keydown', (e) => { if (e.key === 'Enter') pinDene(); });
$('#pinSifirla').addEventListener('click', pinIste);
$('#pinKaydet').addEventListener('click', () => {
  const yeni = $('#yeniPin').value.trim(), hata = $('#yeniPinHata');
  if (!/^\d{4}$/.test(yeni)) { hata.textContent = 'PIN 4 rakam olmalı'; return; }
  hata.textContent = '';
  api('pin?yeni=' + yeni, { method: 'POST' }).then(() => {
    pin = yeni;
    sakla('pin', pin);
    panelKapat();
    toast('PIN değişti: ' + yeni);
  }).catch(() => { hata.textContent = 'PIN değiştirilemedi'; });
});

// ---- Sekmeler ----
document.querySelectorAll('nav button').forEach((b) => b.addEventListener('click', () => {
  document.querySelectorAll('nav button').forEach((x) => x.classList.toggle('on', x === b));
  document.querySelectorAll('main section').forEach((s) => s.classList.toggle('on', s.id === 's-' + b.dataset.s));
  $('main').scrollTop = 0;
  if (b.dataset.s === 'ac') listeleriAl();
  if (b.dataset.s === 'daha') macAl();
}));

// ---- Basma efekti: sayfadaki tum dugmelerde ayni his ----
document.addEventListener('pointerdown', (e) => {
  const d = e.target.closest('button');
  if (d) d.classList.add('bas');
});
const birak = () => {
  const l = document.querySelectorAll('button.bas');
  setTimeout(() => l.forEach((d) => d.classList.remove('bas')), 90); // cok kisa dokunuslarda da efekt gorunsun
};

// ---- Basili tutunca tekrar ----
// Her tekrar oncekinin yanitini bekler: ag yavassa tuslar birikip parmak kalkinca akmaz.
let tekrarNo = 0;
function tekrarla(is) {
  const no = ++tekrarNo;
  setTimeout(function adim() {
    if (no !== tekrarNo) return;
    is().then(() => setTimeout(adim, 60));
  }, 420);
}
function tekrarDur() { tekrarNo++; }
const tusBekle = (k) => { titre(); return gonder('tus?k=' + k + '&bekle=1'); };

document.addEventListener('pointerdown', (e) => {
  const b = e.target.closest('[data-k]');
  if (!b) return;
  tus(b.dataset.k);
  if (b.hasAttribute('data-tekrar')) tekrarla(() => tusBekle(b.dataset.k));
});
['pointerup', 'pointercancel'].forEach((ad) => document.addEventListener(ad, () => { tekrarDur(); birak(); }, true));
window.addEventListener('blur', () => { tekrarDur(); birak(); });
document.addEventListener('contextmenu', (e) => { if (!e.target.closest('input')) e.preventDefault(); });

// ---- Yon pedi: dokun = yon/OK, kaydir = hareket, yone basili tut = tekrar, OK'a basili tut = uzun OK ----
const pad = $('#pad');
function yak(k) {
  const el = k === 23 ? $('#okDaire') : pad.querySelector('.y' + k);
  el.classList.add(k === 23 ? 'bas' : 'yan');
  setTimeout(() => el.classList.remove('bas', 'yan'), 140);
}
function yonGonder(k, uzun) { tus(k, uzun); yak(k); }
function bolge(e) {
  const r = pad.getBoundingClientRect();
  const x = e.clientX - r.left - r.width / 2, y = e.clientY - r.top - r.height / 2;
  if (Math.hypot(x, y) < r.width * 0.21) return 23;
  return Math.abs(x) > Math.abs(y) ? (x > 0 ? 22 : 21) : (y > 0 ? 20 : 19);
}
let x0 = 0, y0 = 0, bitti = true, uzunZ = 0;
pad.addEventListener('pointerdown', (e) => {
  try { pad.setPointerCapture(e.pointerId); } catch (h) {}
  x0 = e.clientX; y0 = e.clientY; bitti = false;
  const k = bolge(e);
  clearTimeout(uzunZ);
  if (k === 23) uzunZ = setTimeout(() => { bitti = true; yonGonder(23, true); }, 550);
  else tekrarla(() => { bitti = true; yak(k); return tusBekle(k); });
});
pad.addEventListener('pointermove', (e) => {
  if (!e.buttons && e.pointerType === 'mouse') return;
  const dx = e.clientX - x0, dy = e.clientY - y0;
  if (Math.max(Math.abs(dx), Math.abs(dy)) < 36) return;
  clearTimeout(uzunZ);
  tekrarDur();
  bitti = true;
  yonGonder(Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 22 : 21) : (dy > 0 ? 20 : 19));
  x0 = e.clientX; y0 = e.clientY;
});
pad.addEventListener('pointerup', (e) => {
  clearTimeout(uzunZ);
  if (!bitti) yonGonder(bolge(e));
  bitti = true;
});
pad.addEventListener('pointercancel', () => { clearTimeout(uzunZ); bitti = true; });

// ---- Bilgisayar klavyesi ----
const KLAVYE = { ArrowUp: 19, ArrowDown: 20, ArrowLeft: 21, ArrowRight: 22, Enter: 23, Escape: 4 };
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && panel) { panelKapat(); return; }
  if (e.target.closest('input') || $('#pinEkran').classList.contains('on')) return;
  const b = e.target.closest('button');
  if (b && (e.key === 'Enter' || e.key === ' ')) {
    // Klavyeyle odaklanan tus dugmesi: dokunma olayi olusmadigi icin burada gonderilir.
    if (b.dataset.k) { e.preventDefault(); if (!e.repeat) tus(b.dataset.k); }
    return;
  }
  if (KLAVYE[e.key]) { e.preventDefault(); yonGonderKlavye(KLAVYE[e.key]); }
});
function yonGonderKlavye(k) { if (k === 4) tus(4); else yonGonder(k); }

// ---- Guc ----
$('#kapatDugme').addEventListener('click', () => { titre(); panelAc('p-kapat'); });
$('#kapatEvet').addEventListener('click', () => { titre(); panelKapat(); gonder('kapat', '', 'TV kapatılıyor'); });

// ---- Kaynaklar ve uygulamalar ----
function dugme(sinif, ad, cocuklar, tik) {
  const b = document.createElement('button');
  b.className = sinif;
  b.setAttribute('aria-label', ad);
  b.append(...cocuklar);
  b.addEventListener('click', () => { titre(); tik(); });
  return b;
}
function ikon(p) {
  const i = document.createElement('img');
  i.alt = '';
  i.src = '/api/ikon?p=' + encodeURIComponent(p) + '&k=' + encodeURIComponent(pin);
  return i;
}
function yazi(m) {
  const s = document.createElement('span');
  s.textContent = m;
  return s;
}
let sonListe = '';
function listeleriAl() {
  Promise.all([api('kaynaklar'), api('uygulamalar')]).then(([kaynak, uyg]) => {
    const imza = JSON.stringify([kaynak, uyg]);
    if (imza === sonListe) return; // degismediyse yeniden cizip titretme
    sonListe = imza;
    const kAc = (k) => () => gonder('kaynak?id=' + encodeURIComponent(k.id), '', k.a + ' açılıyor');
    const uAc = (u) => () => gonder('ac?p=' + encodeURIComponent(u.p), '', u.a + ' açılıyor');
    const kSimge = (k) => simge(k.id === 'uydu' ? 'i-uydu' : /^HDMI/i.test(k.a) ? 'i-hdmi' : 'i-giris');
    $('#kaynakBaslik').hidden = !kaynak.length;
    $('#kaynakListe').replaceChildren(...kaynak.map((k) => dugme('btn' + (k.id === 'uydu' ? ' uydu' : ''), k.a,
      [kSimge(k), yazi(k.a)], kAc(k))));
    $('#uygListe').replaceChildren(...uyg.map((u) => dugme('uyg', u.a, [ikon(u.p), yazi(u.a)], uAc(u))));
    $('#hizli').replaceChildren(
      ...kaynak.filter((k) => k.id === 'uydu').map((k) => dugme('uydu', k.a, [kSimge(k), yazi(k.a)], kAc(k))),
      ...uyg.slice(0, 10).map((u) => dugme('', u.a, [ikon(u.p)], uAc(u))));
  }).catch(() => {});
}

// ---- Yazi ----
function yaziGonder() {
  const m = $('#yazi').value;
  if (!m.trim()) return;
  titre();
  api('yazi', { method: 'POST', body: m }).then(() => { $('#yazi').value = ''; toast('Yazı gönderildi'); })
    .catch((e) => { if (e.message !== 'pin') toast('Yazı gönderilemedi'); }); // yazi kutuda kalir
}
$('#yaziGonder').addEventListener('click', yaziGonder);
$('#yazi').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); yaziGonder(); } });

// ---- Rakamlar ----
[1, 2, 3, 4, 5, 6, 7, 8, 9, 'Bilgi', 0, 'OK'].forEach((n) => {
  const b = document.createElement('button');
  b.className = 'btn' + (n === 'OK' ? ' yesil kucuk' : n === 'Bilgi' ? ' kucuk' : '');
  b.textContent = n;
  b.dataset.k = n === 'Bilgi' ? 165 : n === 'OK' ? 23 : 7 + n; // KEYCODE_0 = 7
  $('#rakamlar').appendChild(b);
});

// ---- Uyku ----
[[0, 'Kapalı'], [15, '15 dk'], [30, '30 dk'], [60, '1 saat'], [90, '1,5 saat'], [120, '2 saat']].forEach(([dk, ad]) => {
  const b = document.createElement('button');
  b.className = 'btn';
  b.textContent = ad;
  b.addEventListener('click', () => {
    titre();
    api('uyku?m=' + dk, { method: 'POST' }).then((d) => {
      durumYaz(d);
      toast(dk ? 'TV ' + ad + ' sonra kapanacak' : 'Uyku zamanlayıcı kapatıldı');
    }).catch(() => {});
  });
  $('#uykuListe').appendChild(b);
});

// ---- Mac gunu karti ----
function macYaz(d) {
  $('#macRakip').value = d.rakip;
  $('#macTarih').value = d.tarih;
  $('#macSaat').value = d.saat;
  $('#macSil').disabled = !d.rakip;
  $('#macBilgi').textContent = (d.sirada ? "TV'deki maç: " + d.sirada + '. ' : '')
    + (d.rakip ? 'Silerseniz sıradaki maç kendiliğinden gelir.' : 'Maçlar kendiliğinden gelir. Başka bir maç göstermek isterseniz yazın.');
  $('#duvarSil').disabled = !d.duvar;
}
function macAl() { api('mac').then(macYaz).catch(() => {}); }
function macGonder(m, mesaj) {
  titre();
  api('mac', { method: 'POST', body: JSON.stringify(m) }).then((d) => { macYaz(d); toast(mesaj); })
    .catch((e) => { if (e.message !== 'pin' && e.message !== 'bekle') toast('Kaydedilemedi'); });
}
$('#macKaydet').addEventListener('click', () => {
  const rakip = $('#macRakip').value.trim();
  if (!rakip) { toast('Rakibi yazın'); $('#macRakip').focus(); return; }
  macGonder({ rakip, tarih: $('#macTarih').value, saat: $('#macSaat').value }, "Maç kartı TV'de");
});
$('#macSil').addEventListener('click', () => macGonder({ rakip: '' }, 'Maç silindi'));

// ---- Duvar kagidi: resim telefonda 1920x1080'e sigacak kadar kucultulup JPEG olarak gonderilir ----
function kucult(dosya) {
  return new Promise((tamam, olmadi) => {
    const r = new Image(), adres = URL.createObjectURL(dosya);
    r.onload = () => {
      URL.revokeObjectURL(adres);
      const o = Math.min(1, Math.max(1920 / r.naturalWidth, 1080 / r.naturalHeight));
      const g = Math.round(r.naturalWidth * o), y = Math.round(r.naturalHeight * o);
      // Ekrani dolduran orta bolum yeter; cok uzun resimler gereksiz buyumesin.
      const t = document.createElement('canvas');
      t.width = Math.min(g, 1920);
      t.height = Math.min(y, 1080);
      t.getContext('2d').drawImage(r, (t.width - g) / 2, (t.height - y) / 2, g, y);
      t.toBlob((b) => (b ? tamam(b) : olmadi(new Error('resim'))), 'image/jpeg', 0.88);
    };
    r.onerror = () => { URL.revokeObjectURL(adres); olmadi(new Error('resim')); };
    r.src = adres;
  });
}
$('#duvarSec').addEventListener('click', () => { titre(); $('#duvarDosya').click(); });
$('#duvarDosya').addEventListener('change', () => {
  const d = $('#duvarDosya').files[0];
  $('#duvarDosya').value = '';
  if (!d) return;
  toast('Gönderiliyor');
  $('#duvarSec').disabled = true;
  kucult(d).then((b) => api('duvar', { method: 'POST', body: b, sure: 30000 }))
    .then(() => { $('#duvarSil').disabled = false; toast('Duvar kağıdı değişti'); })
    .catch((e) => {
      if (e.message === 'pin' || e.message === 'bekle') return;
      toast(e.message === 'resim' || e.message === 'ret' ? 'Bu resim açılamadı, başka bir tane deneyin' : 'Gönderilemedi, yeniden deneyin');
    })
    .finally(() => { $('#duvarSec').disabled = false; });
});
$('#duvarSil').addEventListener('click', () => {
  titre();
  gonder('duvar-sil', '', 'Kartal geri geldi').then(macAl);
});

// ---- Durum ----
// TV'den gelen kalan sure yerelde saniye saniye geri sayilir; her durum sorgusunda yeniden esitlenir.
let uykuBitis = 0, bagli = null, kopus = 0;
function sureYaz(sn) {
  const sa = Math.floor(sn / 3600), dk = Math.floor(sn % 3600 / 60), s = sn % 60;
  const iki = (n) => String(n).padStart(2, '0');
  return sa > 0 ? sa + ':' + iki(dk) + ':' + iki(s) : dk + ':' + iki(s);
}
function altYazi() {
  const y = $('#altYazi'), kalan = uykuBitis ? Math.ceil((uykuBitis - Date.now()) / 1000) : 0;
  y.className = bagli === null ? '' : bagli ? 'on' : 'yok';
  y.textContent = bagli === null ? 'Bağlanıyor' : !bagli ? 'Bağlantı yok' : kalan > 0 ? 'Uyku ' + sureYaz(kalan) : 'Bağlı';
  $('#uykuDurum').textContent = kalan > 0 ? 'TV ' + sureYaz(kalan) + ' sonra kapanacak.' : 'Seçtiğiniz süre dolunca TV kapanır.';
}
setInterval(altYazi, 1000);

function uyar(m) {
  $('#uyari').textContent = m || '';
  $('#uyari').classList.toggle('on', !!m);
}
function baglanti(var_) {
  if (var_) {
    if (bagli === false) uyar('');
    bagli = true;
    kopus = 0;
  } else if (++kopus >= 2 || bagli === null) { // tek seferlik gecikmede telaslandirma
    bagli = false;
    uyar("TV'ye ulaşılamıyor. TV kapalı olabilir. Açıksa adresi değişmiştir: TV'de Telefon düğmesine basıp QR kodu yeniden okutun.");
  }
  altYazi();
}

function durumYaz(d) {
  if (typeof d.uykuSn === 'number') uykuBitis = d.uykuSn > 0 ? Date.now() + d.uykuSn * 1000 : 0;
  altYazi();
  if (d.tema && d.tema !== tema) temaUygula(d.tema);
  if (!d.adb) return;
  uyar(d.adb === 'hazir' ? '' : d.adb === 'onay-bekliyor'
    ? 'TV ekranında "USB hata ayıklamaya izin verilsin mi?" sorusu çıktı. "Her zaman izin ver"i işaretleyip onaylayın.'
    : d.adb === 'adb-yok'
      ? "TV'de ağ hata ayıklaması kapalı; yön tuşları çalışmaz. Uygulama ve kaynak açma yine çalışır."
      : 'Tuş bağlantısı: ' + d.adbMetin);
}

function durumSor() {
  if (!pin) { pinIste(); return; }
  if ($('#pinEkran').classList.contains('on')) return;
  api('durum').then((d) => { durumYaz(d); if (!sonListe) listeleriAl(); }).catch(() => {});
}
durumSor();
setInterval(() => { if (!document.hidden) durumSor(); }, 8000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) durumSor(); });
