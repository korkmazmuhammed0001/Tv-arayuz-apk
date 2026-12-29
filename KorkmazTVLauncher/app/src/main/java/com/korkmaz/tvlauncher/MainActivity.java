package com.korkmaz.tvlauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * KORKMAZ TV ana ekrani: kaynaklar, uygulamalar ve ayarlar.
 * Olculer tasarim taslagindaki piksel degerleridir (bkz. Ui.px).
 */
public class MainActivity extends Activity {
    /** Listede gosterilmeyenler: kendimiz ve zaten dugmesi olan ayarlar. */
    static final Set<String> HARIC = new HashSet<>(Arrays.asList(
            BuildConfig.APPLICATION_ID, Sources.CANLI_TV, "com.android.tv.settings"));

    private static final int SUTUN = 5;
    /** Telefon temayi degistirince on plandaki ana ekrana haber vermek icin. */
    private static volatile MainActivity onPlanda;
    /** Mac karti ya da duvar kagidi telefondan degistikce artar; ekran geride kaldiysa yeniden kurulur. */
    private static volatile int gorunumSurumu;
    private static volatile boolean slaytIstendi;
    private static final Locale TR = new Locale("tr", "TR");

    private Prefs prefs;
    private TextView saat, tarih, bilgi, uykuYazi;
    private LinearLayout eylemler, kaynaklar, saatKutusu, macKutusu, favoriKutusu;
    private View favoriBolumu;
    private TextView macSayaci;
    /** Karttaki mac; siradaki maca gecince kart yeniden cizilir. */
    private String macKimligi;
    /** Kaynak kartlari gosteriliyorsa mac ince bir satirdir; yoksa ustteki uc buyuk karttan biridir. */
    private boolean kaynakVar;
    private Slayt slayt;
    /** Ekran koruyucuyu kapatan tusun birakilmasi da yutulur, yoksa secili karti acardi. */
    private int yutulanTus = -1;
    private int gorunum = gorunumSurumu;
    /** Ust cubuktaki dugmelerin son hali; degismediyse yeniden cizilmez. */
    private String eylemDurumu;
    /** Baska uygulamaya gidilirken secili olan kart; geri donulunce secim orada kalir. */
    private Object sonSecim;
    private GridLayout izgara;
    private LinearLayout altSatir;
    private ScrollView kaydir;
    private boolean listeEski = true, ilkPencere = true;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable saatGorevi = new Runnable() {
        @Override
        public void run() {
            // Uyku zamanlayicisi calisirken geri sayim saniye saniye guncellenir.
            boolean uykuVar = saatiGuncelle();
            h.postDelayed(this, uykuVar ? 1000 : 15000);
        }
    };
    private final Runnable slaytGorevi = this::slaytDene;
    private final BroadcastReceiver paketAlici = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            listeEski = true;
            // Art arda gelen degisiklikler (guncelleme, cokup acilan uygulama) tek seferde islenir.
            h.removeCallbacks(listeGorevi);
            h.postDelayed(listeGorevi, 1500);
        }
    };
    private final Runnable listeGorevi = new Runnable() {
        @Override
        public void run() {
            // Ekranda degilken onResume zaten yeniler.
            if (listeEski && onPlanda == MainActivity.this) listeyiYenile();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        Ui.temaYukle(prefs);
        setContentView(arayuz());

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(paketAlici, f);

        RemoteService.baslat(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        onPlanda = this;
        // Tema baska yerden (telefondan) degismis olabilir.
        if (!Ui.t().ad.equals(prefs.tema()) || gorunum != gorunumSurumu) temaUygula();
        kaynaklariDoldur();
        macDoldur();
        if (listeEski) uygulamalariDoldur();
        eylemleriDoldur();
        secimiGeriVer();
        h.removeCallbacks(saatGorevi);
        h.post(saatGorevi);
        slaytSayaci();
        if (slaytIstendi) {
            slaytIstendi = false;
            h.post(slayt::baslat);
        }
        Guncelleme.denetle(this, false, b -> eylemleriDoldur());
    }

    @Override
    public void onWindowFocusChanged(boolean odak) {
        super.onWindowFocusChanged(odak);
        // Ilk acilista Android secimi ust cubuga verir; kartlardan baslasin.
        if (odak && ilkPencere) {
            ilkPencere = false;
            ilkKartaOdaklan();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (onPlanda == this) onPlanda = null;
        View o = getCurrentFocus();
        if (o != null) sonSecim = o.getTag();
        h.removeCallbacks(saatGorevi);
        h.removeCallbacks(slaytGorevi);
        slayt.durdur();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Ana ekran gorunmezken uygulama afislerini birakiyoruz; RAM baska uygulamalara kalsin.
        // Geri donuldugunde liste onResume'da hizlica yeniden kurulur.
        izgara.removeAllViews();
        favoriKutusu.removeAllViews();
        listeEski = true;
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(paketAlici);
        h.removeCallbacks(listeGorevi);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Ana ekrandan cikilacak bir yer yok; geri tusu yalnizca basa doner.
        kaydir.smoothScrollTo(0, 0);
        ilkKartaOdaklan();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        slayt.durdur();
        slaytSayaci();
        kaydir.scrollTo(0, 0);
        sonSecim = null;
        ilkKartaOdaklan();
    }

    // ---- Ekran koruyucu ----

    /** Her tusta sifirlanir; sure dolunca slayt baslar. */
    private void slaytSayaci() {
        h.removeCallbacks(slaytGorevi);
        int dk = prefs.slaytDakika();
        if (dk > 0) h.postDelayed(slaytGorevi, dk * 60000L);
    }

    private void slaytDene() {
        // Acik bir pencere varken baslamaz, sayac yeniden kurulur.
        if (hasWindowFocus()) slayt.baslat();
        else slaytSayaci();
    }

    /** Telefondan slayt: ana ekran acik degilse once o acilir. */
    static void slaytIste(Context c) {
        MainActivity a = onPlanda;
        if (a != null) {
            a.runOnUiThread(() -> a.slayt.baslat());
            return;
        }
        slaytIstendi = true;
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void slaytAyari() {
        final int[] dakika = {-1, 3, 5, 10, 0};
        String[] adlar = {"Şimdi başlat", "3 dakika sonra", "5 dakika sonra", "10 dakika sonra", "Kapalı"};
        for (int i = 1; i < adlar.length; i++) if (dakika[i] == prefs.slaytDakika()) adlar[i] += "  (seçili)";
        new Pencere(this, R.drawable.s_resim, "Ekran koruyucu").liste(adlar, w -> {
            if (w == 0) {
                h.removeCallbacks(slaytGorevi);
                slayt.baslat();
                return;
            }
            prefs.slaytAyarla(dakika[w]);
            slaytSayaci();
        }).goster();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            slaytSayaci();
            yutulanTus = -1;
            boolean ses = e.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP || e.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN
                    || e.getKeyCode() == KeyEvent.KEYCODE_VOLUME_MUTE;
            if (slayt.acikMi() && !ses) {
                slayt.durdur();
                yutulanTus = e.getKeyCode();
                return true;
            }
        } else if (e.getKeyCode() == yutulanTus) {
            yutulanTus = -1;
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        slaytSayaci();
        if (slayt.acikMi()) {
            // Kapatan dokunus alttaki karta gitmesin: parmak kalkinca kapanir.
            if (e.getActionMasked() == MotionEvent.ACTION_UP) slayt.durdur();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    // ---- Arayuz ----

    private int px(float taslakPx) {
        return Ui.px(this, taslakPx);
    }

    /**
     * Ustte marka ve eylemler; altinda buyuk canli yayin karti, diger girisler ve saat;
     * en altta uygulamalar. Zeminde kartal.
     */
    private View arayuz() {
        Ui.Tema t = Ui.t();
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL);
        kok.setPadding(px(48), px(20), px(48), 0);
        kok.setBackground(new ZeminResmi(this, !t.koyu, t.perde, true));
        kok.addView(ustCubuk(t), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(64)));

        // Kaydirma alani kendi sinirinda kesilir; secim halkasi kartin kendi payinda oldugu icin kesilmez.
        kaydir = new ScrollView(this);
        kaydir.setFocusable(false);
        kaydir.setClipToPadding(false);
        kaydir.setVerticalScrollBarEnabled(false);
        kaydir.setPadding(0, px(6), 0, px(16));

        LinearLayout icerik = new LinearLayout(this);
        icerik.setOrientation(LinearLayout.VERTICAL);
        icerik.setClipChildren(false);

        LinearLayout sahne = new LinearLayout(this);
        sahne.setClipChildren(false);
        kaynaklar = new LinearLayout(this);
        kaynaklar.setClipChildren(false);
        sahne.addView(kaynaklar);
        // WRAP_CONTENT sart: giris yoksa satirin yuksekligini yalnizca saat belirler.
        sahne.setGravity(Gravity.CENTER_VERTICAL);
        sahne.addView(saatBlogu(t), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        icerik.addView(sahne);

        macKutusu = new LinearLayout(this);
        macKutusu.setClipChildren(false);
        icerik.addView(macKutusu);
        favoriBolumu = favoriSeridi(t);
        icerik.addView(favoriBolumu);

        LinearLayout baslik = new LinearLayout(this);
        baslik.setGravity(Gravity.BOTTOM);
        baslik.setPadding(px(8), px(14), px(8), px(4));
        baslik.addView(Ui.yazi(this, "Uygulamalar", 24, t.vurgu, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        baslik.addView(Ui.yazi(this, "Seçenekler için OK'a basılı tutun", 15, t.soluk, false));

        // Alt bolum: solda kucuk uygulama kartlari, sag kosede Claude.
        altSatir = new LinearLayout(this);
        altSatir.setClipChildren(false);
        LinearLayout sol = new LinearLayout(this);
        sol.setOrientation(LinearLayout.VERTICAL);
        sol.setClipChildren(false);
        sol.addView(baslik);

        izgara = new GridLayout(this);
        izgara.setColumnCount(SUTUN);
        izgara.setClipChildren(false);
        sol.addView(izgara);
        altSatir.addView(sol, new LinearLayout.LayoutParams(SUTUN * Ui.disOlcu(this, 130),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        altSatir.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.disOlcu(this, 390), Ui.disOlcu(this, 180));
        clp.topMargin = px(48);
        altSatir.addView(claudeKarti(t), clp);
        icerik.addView(altSatir);

        kaydir.addView(icerik);
        kok.addView(kaydir, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout tum = new FrameLayout(this);
        tum.addView(kok);
        slayt = new Slayt(this);
        tum.addView(slayt);
        return tum;
    }

    /** Sag alt kose: TV icinde Claude sohbetini acar. */
    private View claudeKarti(Ui.Tema t) {
        FrameLayout k = Ui.kart(this, false, 16);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(28), 0, px(24), 0);
        l.addView(Ui.yazi(this, "Claude", 36, t.metin, true));
        TextView alt = Ui.yazi(this, "Sohbet etmek için OK'a basın", 18, t.soluk, false);
        alt.setPadding(0, px(10), 0, 0);
        l.addView(alt);
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        k.setTag("claude");
        k.setContentDescription("Claude ile sohbet");
        k.setOnClickListener(v -> startActivity(new Intent(this, SohbetActivity.class)));
        return k;
    }

    private View ustCubuk(Ui.Tema t) {
        LinearLayout ust = new LinearLayout(this);
        ust.setGravity(Gravity.CENTER_VERTICAL);
        ust.setClipChildren(false);
        ust.setPadding(px(8), 0, 0, 0);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ikon);
        ust.addView(logo, new LinearLayout.LayoutParams(px(46), px(46)));
        TextView ad = Ui.yazi(this, "KORKMAZ", 25, t.koyu ? t.metin : t.vurgu, true);
        ad.setPadding(px(10), 0, 0, 0);
        ust.addView(ad);
        TextView tv = Ui.yazi(this, "TV", 25, Ui.ONAY, true);
        tv.setPadding(px(8), 0, 0, 0);
        ust.addView(tv);
        ust.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        eylemler = new LinearLayout(this);
        eylemler.setClipChildren(false);
        ust.addView(eylemler);
        eylemDurumu = null;
        return ust;
    }

    /** Buyuk saat, tarih ve telefon kumandasinin adresi. */
    private View saatBlogu(Ui.Tema t) {
        saatKutusu = new LinearLayout(this);
        saatKutusu.setOrientation(LinearLayout.VERTICAL);
        saatKutusu.setPadding(px(8), 0, px(8), 0);
        saat = Ui.yazi(this, "", 98, t.koyu ? t.metin : t.vurgu, true);
        saat.setLetterSpacing(-0.03f);
        saat.setFontFeatureSettings("tnum");
        tarih = Ui.yazi(this, "", 22, t.metin, false);
        tarih.setPadding(0, px(6), 0, 0);
        bilgi = Ui.yazi(this, "", 16, t.soluk, false);
        bilgi.setPadding(0, px(12), 0, 0);
        for (TextView y : new TextView[]{saat, tarih, bilgi}) y.setGravity(Gravity.END);
        saatKutusu.addView(saat);
        saatKutusu.addView(tarih);
        saatKutusu.addView(bilgi);
        return saatKutusu;
    }

    // ---- Ust cubuk eylemleri ----

    /** Guncelleme ve kurulum dugmeleri yalnizca gerektiginde gorunur. */
    private void eylemleriDoldur() {
        if (isFinishing()) return;
        final Guncelleme.Bilgi b = Guncelleme.bekleyen();
        boolean varsayilan = varsayilanAnaEkran();
        String durum = (b == null ? "" : b.ad) + "|" + varsayilan + "|" + Ui.t().ad;
        if (durum.equals(eylemDurumu)) return;
        eylemDurumu = durum;
        View odak = eylemler.getFocusedChild();
        Object secili = odak == null ? null : odak.getTag();

        eylemler.removeAllViews();
        if (b != null) {
            eylem("guncelle", R.drawable.s_system_update, "Güncelle: " + b.ad, true, () -> guncellemeSor(b));
        }
        // Ikisi birden sigmaz; guncelleme bitince bu dugme geri gelir.
        if (!varsayilan && b == null) {
            eylem("anaekran", R.drawable.s_home, "Ana ekran yap", false, this::anaEkranYap);
        }
        eylem("telefon", R.drawable.s_smartphone, "Telefon", false, this::kumandaBilgisi);
        uykuYazi = eylem("uyku", R.drawable.s_bedtime, "Uyku", false, this::uykuSec);
        eylem("hiz", R.drawable.s_hiz, "Hızlandır", false, this::hizlandir);
        eylem("tema", R.drawable.s_dark_mode, "Tema", false, this::temaSec);
        eylem("ayarlar", R.drawable.s_settings, "Ayarlar", false, this::ayarlarPaneli);
        saatiGuncelle();
        if (secili != null) {
            View v = eylemler.findViewWithTag(secili);
            (v == null ? eylemler.getChildAt(0) : v).requestFocus();
        }
    }

    private TextView eylem(String kimlik, int simge, String ad, boolean yesil, Runnable tik) {
        Ui.Tema t = Ui.t();
        FrameLayout k = Ui.kart(this, yesil, 22);
        k.setTag(kimlik);
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(14), 0, px(17), 0);
        l.addView(Ui.simge(this, simge, yesil ? Color.WHITE : t.vurgu), new LinearLayout.LayoutParams(px(22), px(22)));
        TextView y = Ui.yazi(this, ad, 17, yesil ? Color.WHITE : t.metin, true);
        y.setPadding(px(9), 0, 0, 0);
        l.addView(y);
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        k.setContentDescription(ad);
        k.setOnClickListener(v -> tik.run());
        eylemler.addView(k, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.disOlcu(this, 44)));
        return y;
    }

    /** Seyrek kullanilan ayarlar: sagdan acilan panel. */
    private void ayarlarPaneli() {
        int gizli = prefs.gizliler().size(), silinen = prefs.kaldirilanlar().size(), dk = prefs.slaytDakika();
        final Mac m = Fikstur.goster(this, prefs);
        new Pencere(this, R.drawable.s_settings, "Ayarlar").yanda()
                .satir(R.drawable.s_delete, "Yerleşik uygulamalar", "Netflix, Prime Video gibi silinmeyenleri kapat",
                        this::yerlesikler)
                .satir(R.drawable.s_home, "Kapatılanları geri aç",
                        silinen == 0 ? "Kapatılan yok" : silinen + " uygulama", this::kaldirilanlar)
                .satir(R.drawable.s_visibility_off, "Gizlenen uygulamalar",
                        gizli == 0 ? "Gizlenen yok" : gizli + " uygulama, geri getirmek için seçin", this::gizlenenler)
                .satir(R.drawable.s_takvim, "Maç günü kartı", m == null ? "Sıradaki maçı ekle" : m.baslik(), this::maclar)
                .satir(R.drawable.s_resim, "Ekran koruyucu", dk == 0 ? "Kapalı" : dk + " dakika dokunulmayınca başlar",
                        this::slaytAyari)
                .satir(R.drawable.s_resim, "Duvar kağıdı", Duvar.var(this) ? "Telefondan yüklenen resim" : "Kartal",
                        this::duvarAyari)
                .satir(R.drawable.s_tv, "Kaynak kartları",
                        prefs.kaynaklarAcik() ? "Açık: Canlı TV, HDMI, AV" : "Kapalı", this::kaynakAyari)
                .satir(R.drawable.s_tv, "TV ayarları", "Görüntü, ses, kanallar",
                        () -> ac(new Intent(Settings.ACTION_SETTINGS)))
                .satir(R.drawable.s_wifi, "Wi-Fi", "Ağ seç veya değiştir",
                        () -> ac(new Intent(Settings.ACTION_WIFI_SETTINGS)))
                .altNot("Sürüm " + surumAdi() + "\nKORKMAZ TV'yi kaldırmak için TV ayarları, Uygulamalar.")
                .goster();
    }

    // ---- Kaynaklar ----

    private void kaynakAyari() {
        boolean acik = !prefs.kaynaklarAcik();
        prefs.kaynaklarAyarla(acik);
        kaynaklariDoldur();
        macDoldur();
        if (getCurrentFocus() == null) ilkKartaOdaklan();
        Toast.makeText(this, !acik ? "Kaynak kartları kapatıldı"
                : Sources.liste(this).isEmpty() ? "Bu TV'de gösterilecek kaynak bulunamadı"
                : "Kaynak kartları açıldı", Toast.LENGTH_LONG).show();
    }

    private void kaynaklariDoldur() {
        View odak = getCurrentFocus();
        if (odak != null && String.valueOf(odak.getTag()).startsWith("k:")) sonSecim = odak.getTag();
        List<Sources.Kaynak> hepsi = Sources.liste(this);
        boolean vardi = kaynakVar;
        kaynakVar = !hepsi.isEmpty();
        if (!kaynakVar && !vardi) return; // yeri macDoldur() doldurur
        kaynaklar.removeAllViews();
        List<Sources.Kaynak> kalan = new ArrayList<>(hepsi);
        if (!hepsi.isEmpty() && hepsi.get(0).yayin) {
            kaynaklar.addView(yayinKarti(kalan.remove(0)),
                    new LinearLayout.LayoutParams(Ui.disOlcu(this, 420), Ui.disOlcu(this, 196)));
        }
        if (!kalan.isEmpty()) {
            GridLayout g = new GridLayout(this);
            g.setClipChildren(false);
            g.setColumnCount((kalan.size() + 1) / 2);
            for (Sources.Kaynak k : kalan) {
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = Ui.disOlcu(this, 176);
                lp.height = Ui.disOlcu(this, 90);
                g.addView(girisKarti(k), lp);
            }
            kaynaklar.addView(g);
        }
    }

    /** Ekranin ana eylemi: canli yayina don. */
    private FrameLayout yayinKarti(final Sources.Kaynak k) {
        Ui.Tema t = Ui.t();
        FrameLayout kart = Ui.kart(this, 0xFF090A0C, t.koyu ? t.kenar : 0xFF090A0C, 18);
        FrameLayout ic = Ui.ic(kart);
        View resim = new View(this);
        resim.setBackground(new ZeminResmi(this, false, t.sahne, false));
        ic.addView(resim);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(26), px(24), px(24), px(22));
        l.addView(Ui.simge(this, R.drawable.s_satellite_alt, Color.WHITE), new LinearLayout.LayoutParams(px(44), px(44)));
        l.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView ad = Ui.yazi(this, k.ad, 42, Color.WHITE, true);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(ad);
        TextView alt = Ui.yazi(this, "Canlı yayına geç", 19, 0xE6FFFFFF, false);
        alt.setPadding(0, px(6), 0, 0);
        l.addView(alt);
        ic.addView(l);
        kaynakBagla(kart, k);
        return kart;
    }

    private FrameLayout girisKarti(final Sources.Kaynak k) {
        Ui.Tema t = Ui.t();
        FrameLayout kart = Ui.kart(this, false, 16);
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(16), 0, px(12), 0);
        l.addView(Ui.simge(this, k.ad.startsWith("HDMI") ? R.drawable.s_settings_input_hdmi
                : k.yayin ? R.drawable.s_satellite_alt : R.drawable.s_input, t.vurgu),
                new LinearLayout.LayoutParams(px(34), px(34)));
        TextView ad = Ui.yazi(this, k.ad, 22, t.metin, true);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        ad.setPadding(px(13), 0, 0, 0);
        l.addView(ad);
        Ui.ic(kart).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        kaynakBagla(kart, k);
        return kart;
    }

    private void kaynakBagla(FrameLayout kart, final Sources.Kaynak k) {
        kart.setTag("k:" + k.id);
        kart.setContentDescription(k.ad);
        kart.setOnClickListener(v -> {
            if (!Sources.ac(this, k)) Toast.makeText(this, "Kaynak açılamadı", Toast.LENGTH_SHORT).show();
        });
    }

    // ---- Mac gunu karti ----

    /** Mac girilmemisse kart, siradaki maci eklemeye cagirir. */
    private void macDoldur() {
        View odak = getCurrentFocus();
        Object secili = odak == null ? null : odak.getTag();
        macKutusu.removeAllViews();
        macSayaci = null;
        final Mac m = Fikstur.goster(this, prefs);
        macKimligi = kimlik(m);
        if (kaynakVar) {
            macSatiri(m);
        } else {
            kaynaklar.removeAllViews();
            kaynaklar.addView(macKarti(m), new LinearLayout.LayoutParams(Ui.disOlcu(this, 480), Ui.disOlcu(this, 196)));
            LinearLayout yan = new LinearLayout(this);
            yan.setOrientation(LinearLayout.VERTICAL);
            yan.setClipChildren(false);
            yan.addView(sonAcilanKarti(), new LinearLayout.LayoutParams(Ui.disOlcu(this, 270), Ui.disOlcu(this, 90)));
            yan.addView(yanKart("slayt", R.drawable.s_resim, null, "Ekran koruyucu", "Slaytı başlat", slayt::baslat),
                    new LinearLayout.LayoutParams(Ui.disOlcu(this, 270), Ui.disOlcu(this, 90)));
            kaynaklar.addView(yan);
        }
        if ("mac".equals(secili) || "son".equals(secili) || "slayt".equals(secili)) {
            View v = getWindow().getDecorView().findViewWithTag(secili);
            if (v != null) v.requestFocus();
        }
    }

    /** Ustteki buyuk kart: siradaki mac ve geri sayim. */
    private FrameLayout macKarti(Mac m) {
        Ui.Tema t = Ui.t();
        FrameLayout kart = Ui.kart(this, 0xFF090A0C, t.koyu ? t.kenar : 0xFF090A0C, 18);
        FrameLayout ic = Ui.ic(kart);
        View resim = new View(this);
        resim.setBackground(new ZeminResmi(this, false, t.sahne, false));
        ic.addView(resim);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(24), px(18), px(24), px(18));
        LinearLayout ust = new LinearLayout(this);
        ust.setGravity(Gravity.CENTER_VERTICAL);
        ust.addView(Ui.simge(this, R.drawable.s_takvim, Color.WHITE), new LinearLayout.LayoutParams(px(26), px(26)));
        TextView tur = Ui.yazi(this, m == null || m.tur.isEmpty() ? "Sıradaki maç" : m.tur, 18, 0xE6FFFFFF, false);
        tur.setPadding(px(10), 0, 0, 0);
        ust.addView(tur);
        l.addView(ust);
        l.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView ad = Ui.yazi(this, m == null ? "BEŞİKTAŞ" : m.baslik(), 27, Color.WHITE, true);
        ad.setMaxLines(2);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(ad);
        TextView zaman = Ui.yazi(this, m == null ? "Maçı eklemek için OK'a basın" : m.zamanYazi(), 18, 0xE6FFFFFF, false);
        zaman.setPadding(0, px(3), 0, 0);
        l.addView(zaman);
        if (m != null) {
            macSayaci = Ui.yazi(this, m.geriSayim(), 22, Color.WHITE, true);
            macSayaci.setPadding(0, px(3), 0, 0);
            l.addView(macSayaci);
        }
        ic.addView(l);
        macBagla(kart, m);
        return kart;
    }

    private FrameLayout sonAcilanKarti() {
        android.content.pm.ApplicationInfo a = Apps.sonAcilan(this, prefs);
        if (a == null) return yanKart("son", R.drawable.s_tv, null, "En son açılan", "Henüz yok",
                () -> Toast.makeText(this, "Açtığınız son uygulama burada durur", Toast.LENGTH_SHORT).show());
        String ad = getPackageManager().getApplicationLabel(a).toString();
        return yanKart("son", 0, getPackageManager().getApplicationIcon(a), "En son açılan", ad, () -> {
            if (!Apps.ac(this, a.packageName)) Toast.makeText(this, ad + " açılamadı", Toast.LENGTH_SHORT).show();
        });
    }

    private FrameLayout yanKart(String etiket, int simge, android.graphics.drawable.Drawable ikon, String ust, String alt, Runnable is) {
        Ui.Tema t = Ui.t();
        FrameLayout k = Ui.kart(this, false, 16);
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(16), 0, px(14), 0);
        ImageView resim = ikon == null ? null : new ImageView(this);
        if (resim != null) resim.setImageDrawable(ikon);
        l.addView(resim != null ? resim : Ui.simge(this, simge, t.vurgu), new LinearLayout.LayoutParams(px(42), px(42)));
        LinearLayout y = new LinearLayout(this);
        y.setOrientation(LinearLayout.VERTICAL);
        y.setPadding(px(14), 0, 0, 0);
        y.addView(Ui.yazi(this, ust, 15, t.soluk, false));
        TextView ad = Ui.yazi(this, alt, 20, t.metin, true);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        y.addView(ad);
        l.addView(y, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        k.setTag(etiket);
        k.setContentDescription(ust + ": " + alt);
        k.setOnClickListener(v -> is.run());
        return k;
    }

    private void macBagla(FrameLayout k, Mac m) {
        k.setTag("mac");
        k.setContentDescription(m == null ? "Sıradaki maçı ekle" : m.baslik());
        k.setOnClickListener(v -> maclar());
    }

    /** Kaynak kartlari acikken mac altta ince bir satirdir. */
    private void macSatiri(Mac m) {
        String baslik = m == null ? "BEŞİKTAŞ" : m.baslik();
        Ui.Tema t = Ui.t();
        FrameLayout k = Ui.kart(this, false, 16);
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(18), 0, px(20), 0);
        l.addView(Ui.simge(this, R.drawable.s_takvim, t.vurgu), new LinearLayout.LayoutParams(px(28), px(28)));
        TextView ad = Ui.yazi(this, baslik, 22, t.metin, true);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        ad.setPadding(px(14), 0, px(18), 0);
        l.addView(ad);
        l.addView(Ui.yazi(this, m == null ? "Sıradaki maçı eklemek için OK'a basın" : m.ayrinti(), 18, t.soluk, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (m != null) {
            macSayaci = Ui.yazi(this, m.geriSayim(), 22, t.vurgu, true);
            l.addView(macSayaci);
        }
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        macBagla(k, m);
        macKutusu.addView(k, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.disOlcu(this, 58)));
    }

    private static String kimlik(Mac m) {
        return m == null ? "" : m.baslik() + m.zaman;
    }

    /** Siradaki maclar; liste bossa dogrudan elle giris acilir. */
    private void maclar() {
        List<Mac> l = Fikstur.kalan(this);
        final Mac elle = prefs.elleMac();
        if (l.isEmpty()) {
            macDuzenle();
            return;
        }
        Ui.Tema t = Ui.t();
        LinearLayout satirlar = new LinearLayout(this);
        satirlar.setOrientation(LinearLayout.VERTICAL);
        for (Mac m : l.subList(0, Math.min(6, l.size()))) {
            TextView b = Ui.yazi(this, m.baslik(), 19, t.metin, true);
            b.setPadding(0, px(10), 0, px(3));
            satirlar.addView(b);
            satirlar.addView(Ui.yazi(this, m.ayrinti(), 16, t.soluk, false));
        }
        Pencere p = new Pencere(this, R.drawable.s_takvim, "Beşiktaş maçları");
        if (elle != null) p.mesaj("Kartta elle girdiğiniz maç duruyor: " + elle.baslik());
        p.icerik(satirlar).dugme("Elle maç gir", false, this::macDuzenle).dugme("Kapat", true, null).goster();
    }

    private void macDuzenle() {
        Mac m = prefs.elleMac();
        macDuzenle(m == null ? "" : m.rakip, m == null ? "" : m.yaz("dd.MM.yyyy"), m == null ? "" : m.yaz("HH:mm"));
    }

    private void macDuzenle(String rakip, String tarih, String saat) {
        final EditText r = giris("Rakip (örn. Fenerbahçe)", rakip, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText g = giris("Tarih: gün.ay.yıl (örn. 04.01.2027)", tarih, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        final EditText s = giris("Saat (örn. 20:00)", saat, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        for (EditText e : new EditText[]{r, g, s}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(10);
            l.addView(e, lp);
        }
        Pencere p = new Pencere(this, R.drawable.s_takvim, "Maç günü kartı")
                .mesaj("Telefon kumandasında Daha fazla bölümünden de girebilirsiniz.")
                .icerik(l)
                .dugme("Vazgeç", false, null);
        if (prefs.elleMac() != null) p.dugme("Maçı sil", false, () -> {
            prefs.macAyarla("", 0);
            macDoldur();
            if (getCurrentFocus() == null) ilkKartaOdaklan();
        });
        p.dugme("Kaydet", true, () -> {
            String ad = Mac.temizle(r.getText().toString());
            long zaman = Mac.coz(g.getText().toString(), s.getText().toString(), "dd.MM.yyyy");
            if (ad.isEmpty() || zaman < 0) {
                Toast.makeText(this, ad.isEmpty() ? "Rakibi yazın" : "Tarih ya da saat anlaşılmadı", Toast.LENGTH_LONG).show();
                macDuzenle(r.getText().toString(), g.getText().toString(), s.getText().toString());
                return;
            }
            prefs.macAyarla(ad, zaman);
            macDoldur();
        }).goster();
        r.requestFocus();
    }

    private EditText giris(String ipucu, String metin, int tur) {
        Ui.Tema t = Ui.t();
        EditText e = new EditText(this);
        e.setInputType(tur);
        e.setSingleLine(true);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(21));
        e.setTextColor(t.metin);
        e.setHintTextColor(t.soluk);
        e.setHint(ipucu);
        e.setText(metin);
        e.setPadding(px(16), px(11), px(16), px(11));
        e.setBackground(Ui.yuvarlak(t.yuzey2, px(12), Math.max(2, px(2)), t.kenar));
        e.setOnFocusChangeListener((v, odak) -> v.setBackground(
                Ui.yuvarlak(t.yuzey2, px(12), odak ? px(4) : Math.max(2, px(2)), odak ? t.halka : t.kenar)));
        return e;
    }

    // ---- Duvar kagidi ----

    private void duvarAyari() {
        Pencere p = new Pencere(this, R.drawable.s_resim, "Duvar kağıdı")
                .mesaj("Telefon kumandasını açın, Daha fazla bölümünde \"Fotoğraf seç\"e dokunun. "
                        + "Seçtiğiniz resim hemen ana ekrana gelir, ekran koruyucuda da döner.")
                .dugme("Kapat", false, null);
        if (Duvar.var(this)) p.dugme("Kartala dön", false, () -> {
            Duvar.sil(this);
            temaUygula();
        });
        p.dugme("Telefonu bağla", true, this::kumandaBilgisi).goster();
    }

    // ---- Favoriler ----

    private View favoriSeridi(Ui.Tema t) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        TextView b = Ui.yazi(this, "Favoriler", 24, t.vurgu, true);
        b.setPadding(px(8), px(12), px(8), px(2));
        l.addView(b);
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setFocusable(false);
        s.setHorizontalScrollBarEnabled(false);
        favoriKutusu = new LinearLayout(this);
        s.addView(favoriKutusu);
        l.addView(s);
        return l;
    }

    private void favorileriDoldur(List<Apps.Uygulama> hepsi) {
        favoriKutusu.removeAllViews();
        final List<Apps.Uygulama> l = new ArrayList<>();
        for (String p : prefs.favoriler()) for (Apps.Uygulama u : hepsi) if (u.paket.equals(p)) l.add(u);
        favoriBolumu.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < l.size(); i++) {
            final int sira = i;
            FrameLayout k = favoriKarti(l.get(i));
            uygulamaBagla(k, "f:", l.get(i), () -> favoriSecenekleri(l, sira));
            Ui.odakta(k, secili -> {
                if (secili) kaydir.post(() -> kaydir.smoothScrollTo(0, 0));
            });
            favoriKutusu.addView(k, new LinearLayout.LayoutParams(Ui.disOlcu(this, 150), Ui.disOlcu(this, 84)));
        }
    }

    /** Afis varsa yalnizca afis; yoksa simge ve ad. */
    private FrameLayout favoriKarti(Apps.Uygulama u) {
        Ui.Tema t = Ui.t();
        FrameLayout k = Ui.kart(this, false);
        ImageView iv = new ImageView(this);
        if (u.banner != null) {
            iv.setImageDrawable(kopya(u.banner));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.ic(k).addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            return k;
        }
        iv.setImageDrawable(kopya(u.ikon));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.addView(iv, new LinearLayout.LayoutParams(px(38), px(38)));
        TextView ad = Ui.yazi(this, u.ad, 15, t.metin, false);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        ad.setGravity(Gravity.CENTER);
        ad.setPadding(px(8), px(6), px(8), 0);
        l.addView(ad);
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return k;
    }

    /** Ayni resim iki kartta farkli boyda cizildigi icin kopyasi alinir. */
    private Drawable kopya(Drawable d) {
        return d == null || d.getConstantState() == null ? d : d.getConstantState().newDrawable(getResources());
    }

    private void favoriSecenekleri(final List<Apps.Uygulama> l, final int sira) {
        final Apps.Uygulama u = l.get(sira);
        List<String> adlar = new ArrayList<>();
        final List<Runnable> isler = new ArrayList<>();
        if (sira > 0) {
            adlar.add("Sola taşı");
            isler.add(() -> prefs.favoriDegistir(u.paket, l.get(sira - 1).paket));
        }
        if (sira < l.size() - 1) {
            adlar.add("Sağa taşı");
            isler.add(() -> prefs.favoriDegistir(u.paket, l.get(sira + 1).paket));
        }
        adlar.add("Favorilerden çıkar");
        isler.add(() -> prefs.favori(u.paket, false));
        new Pencere(this, R.drawable.s_yildiz, u.ad).liste(adlar.toArray(new String[0]), w -> {
            isler.get(w).run();
            uygulamalariDoldur();
            odaklan("f:" + u.paket);
        }).goster();
    }

    // ---- Secim ----

    private void odaklan(String etiket) {
        View v = getWindow().getDecorView().findViewWithTag(etiket);
        if (v != null) v.requestFocus();
        else ilkKartaOdaklan();
    }

    /** Ilk kaynak; kaynak yoksa ilk favori, o da yoksa ilk uygulama. */
    private void ilkKartaOdaklan() {
        View ilk = kaynaklar.getChildAt(0);
        if (ilk instanceof GridLayout) ilk = ((GridLayout) ilk).getChildAt(0);
        if (ilk == null) ilk = favoriKutusu.getChildAt(0);
        if (ilk == null && izgara.getChildCount() > 0) ilk = ((ViewGroup) izgara.getChildAt(0)).getChildAt(0);
        if (ilk != null) ilk.requestFocus();
    }

    private void secimiGeriVer() {
        View v = sonSecim == null ? null : getWindow().getDecorView().findViewWithTag(sonSecim);
        if (v != null) v.requestFocus();
        else if (getCurrentFocus() == null) ilkKartaOdaklan();
    }

    // ---- Uygulamalar ----

    /** Secili kart yeniden kurulan listede de secili kalir. */
    private void listeyiYenile() {
        View o = getCurrentFocus();
        Object secili = o == null ? null : o.getTag();
        uygulamalariDoldur();
        if (getCurrentFocus() != null && getCurrentFocus().getTag() == secili) return;
        if (secili instanceof String) odaklan((String) secili);
        if (getCurrentFocus() == null) ilkKartaOdaklan();
    }

    private void uygulamalariDoldur() {
        listeEski = false;
        izgara.removeAllViews();
        List<Apps.Uygulama> hepsi = Apps.yukle(this, prefs, HARIC, true);
        favorileriDoldur(hepsi);
        for (final Apps.Uygulama u : hepsi) {
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = Ui.disOlcu(this, 130);
            glp.bottomMargin = px(6);
            izgara.addView(uygulamaOgesi(u), glp);
        }
    }

    /** Afisli kart ve altinda uygulamanin adi. Afis yoksa simge ortada durur. */
    private View uygulamaOgesi(final Apps.Uygulama u) {
        Ui.Tema t = Ui.t();
        LinearLayout oge = new LinearLayout(this);
        oge.setOrientation(LinearLayout.VERTICAL);
        oge.setClipChildren(false);
        oge.setClipToPadding(false);

        FrameLayout k = Ui.kart(this, false);
        FrameLayout ic = Ui.ic(k);
        if (u.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(u.banner);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ic.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            ic.setBackground(Ui.yuvarlak(t.yuzey2, px(14), 0, 0));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(u.ikon);
            ic.addView(iv, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
        }
        uygulamaBagla(k, "u:", u, () -> secenekler(u));
        oge.addView(k, new LinearLayout.LayoutParams(Ui.disOlcu(this, 130), Ui.disOlcu(this, 73)));

        final TextView ad = Ui.yazi(this, u.ad, 13, t.soluk, false);
        ad.setSingleLine(true);
        ad.setEllipsize(TextUtils.TruncateAt.END);
        ad.setPadding(px(10), 0, px(10), 0);
        Ui.odakta(k, secili -> {
            ad.setTextColor(secili ? t.metin : t.soluk);
            // Ilk siraya donunce, kart ekrana sigiyorsa saat ve adres de gorunsun.
            int sira = izgara.indexOfChild(oge);
            if (secili && sira >= 0 && sira < SUTUN && altSatir.getTop() + izgara.getTop() + oge.getBottom() <= kaydir.getHeight()) {
                kaydir.post(() -> kaydir.smoothScrollTo(0, 0));
            }
        });
        oge.addView(ad);
        return oge;
    }

    /** OK acar; OK'a basili tutmak ya da menu tusu secenekleri gosterir. */
    private void uygulamaBagla(View k, String onek, final Apps.Uygulama u, final Runnable menu) {
        k.setTag(onek + u.paket);
        k.setContentDescription(u.ad);
        k.setOnClickListener(v -> {
            if (!Apps.ac(this, u.paket)) Toast.makeText(this, u.ad + " açılamadı", Toast.LENGTH_SHORT).show();
        });
        k.setOnLongClickListener(v -> {
            menu.run();
            return true;
        });
        k.setOnKeyListener((v, kod, e) -> {
            if (kod == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                menu.run();
                return true;
            }
            return false;
        });
    }

    // ---- Tema ----

    /** Temayi yeniden okuyup ekrani bastan kurar; secim oldugu yerde kalir. */
    private void temaUygula() {
        View o = getCurrentFocus();
        if (o != null) sonSecim = o.getTag();
        gorunum = gorunumSurumu;
        slayt.durdur();
        Ui.temaYukle(prefs);
        setContentView(arayuz());
        kaynaklariDoldur();
        macDoldur();
        uygulamalariDoldur();
        eylemleriDoldur();
        secimiGeriVer();
    }

    /** Telefon temayi degistirince HttpServer cagirir; herhangi bir is parcacigindan cagrilabilir. */
    static void temaDegisti() {
        final MainActivity a = onPlanda;
        if (a == null) return;
        a.runOnUiThread(() -> {
            if (!a.isFinishing() && !Ui.t().ad.equals(a.prefs.tema())) a.temaUygula();
        });
    }

    /** Telefon mac kartini ya da duvar kagidini degistirince; ana ekran arkadaysa donuste yenilenir. */
    static void gorunumDegisti() {
        gorunumSurumu++;
        final MainActivity a = onPlanda;
        if (a != null) a.runOnUiThread(() -> {
            if (!a.isFinishing() && a.gorunum != gorunumSurumu) a.temaUygula();
        });
    }

    // ---- Guncelleme ----

    private void guncellemeSor(final Guncelleme.Bilgi b) {
        Ui.Tema t = Ui.t();
        LinearLayout surumler = new LinearLayout(this);
        surumler.addView(hap("Yüklü: " + surumAdi(), t.metin));
        View bosluk = new View(this);
        surumler.addView(bosluk, new LinearLayout.LayoutParams(px(10), 1));
        surumler.addView(hap("Yeni: " + b.ad, Ui.ONAY));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = px(12);
        Pencere p = new Pencere(this, R.drawable.s_system_update, "Güncelleme hazır")
                .mesaj(b.notlar.isEmpty() ? "Yeni sürüm kurulmaya hazır." : b.notlar);
        p.icerik(surumler);
        surumler.setLayoutParams(slp);
        p.mesaj("Birkaç saniye sürer, ana ekran yeniden açılır.")
                .dugme("Sonra", false, null)
                .dugme("Güncelle", true, () -> Guncelleme.kur(this, b,
                        m -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()))
                .goster();
    }

    private TextView hap(String metin, int renk) {
        Ui.Tema t = Ui.t();
        TextView h = Ui.yazi(this, metin, 18, renk, false);
        h.setPadding(px(15), px(7), px(15), px(7));
        h.setBackground(Ui.yuvarlak(Color.TRANSPARENT, px(18), Math.max(2, px(2)), t.kenar));
        return h;
    }

    // ---- Varsayilan ana ekran, hizlandirma ve yerlesik uygulamalar ----

    private boolean varsayilanAnaEkran() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void anaEkranYap() {
        adbCalistir("cmd package set-home-activity " + getPackageName() + "/" + MainActivity.class.getName(), cikti -> {
            eylemleriDoldur();
            // Bazi Google TV'ler secimi geri aliyor; komuta degil sonuca bakiyoruz.
            Toast.makeText(this, varsayilanAnaEkran() ? "KORKMAZ TV artık ana ekran"
                    : "TV bu değişikliği kabul etmedi", Toast.LENGTH_LONG).show();
        });
    }

    private void temaSec() {
        String[] adlar = new String[Ui.TEMALAR.length];
        for (int i = 0; i < adlar.length; i++) adlar[i] = Ui.TEMALAR[i].baslik;
        new Pencere(this, R.drawable.s_dark_mode, "Tema").liste(adlar, w -> {
            prefs.temaAyarla(Ui.TEMALAR[w].ad);
            temaUygula();
        }).goster();
    }

    /** Arka planda bekleyen islemleri kapatir ve gercekten bosalan RAM'i yazar. */
    private void hizlandir() {
        final long once = bosRam();
        adbCalistir("am kill-all", cikti -> h.postDelayed(() -> {
            if (isFinishing()) return;
            long acilan = bosRam() - once;
            saatiGuncelle();
            Toast.makeText(this, acilan >= 5L << 20 ? boyut(acilan) + " RAM boşaldı"
                    : "Kapatılacak bir şey yok, TV zaten rahat", Toast.LENGTH_LONG).show();
        }, 1500));
    }

    /** Silinmeyen (sistem) uygulamalarin listesi; gizlenenler de gorunur. */
    private void yerlesikler() {
        Pencere p = new Pencere(this, R.drawable.s_delete, "Yerleşik uygulamalar").yanda()
                .mesaj("Kapatmak istediğinizi seçin. İstediğiniz an geri açabilirsiniz.");
        int n = 0;
        for (final Apps.Uygulama u : Apps.yukle(this, prefs, HARIC, true, true)) {
            if (!Kaldirma.sistemMi(this, u.paket) || Kaldirma.korunuyor(this, u.paket)) continue;
            p.satir(u.ikon != null ? u.ikon : u.banner, u.ad,
                    prefs.gizliler().contains(u.paket) ? "Gizli" : "Açık",
                    () -> kaldirSor(u.paket, u.ad));
            n++;
        }
        if (n == 0) p.mesaj("Kapatılabilecek yerleşik uygulama yok.");
        p.goster();
    }

    private void kaldirSor(final String paket, final String ad) {
        if (!Kaldirma.sistemMi(this, paket)) {
            // Kullanicinin kurdugu uygulama: Android'in kendi kaldirma onayi yeterli.
            ac(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + paket)));
            return;
        }
        if (Kaldirma.korunuyor(this, paket)) {
            new Pencere(this, R.drawable.s_delete, ad + " kapatılamaz")
                    .mesaj("TV'nin çalışması için gerekli. İsterseniz ana ekrandan gizleyebilirsiniz.")
                    .dugme("Tamam", true, null).goster();
            return;
        }
        new Pencere(this, R.drawable.s_delete, ad)
                .mesaj("Gizle: Yalnızca bu ekrandan kalkar, TV'nin sistemine dokunulmaz. Önerilen budur.\n\n"
                        + "Kapat: Uygulama hiç çalışmaz. Silinmez, Ayarlar'dan geri açabilirsiniz. "
                        + "Tanımadığınız uygulamaları kapatmayın.")
                .dugme("Vazgeç", false, null)
                .dugme("Kapat", false, () -> kapat(paket, ad))
                .dugme("Gizle", true, () -> gizle(paket, ad))
                .goster();
    }

    private void gizle(String paket, String ad) {
        prefs.gizle(paket, true);
        prefs.favori(paket, false);
        uygulamalariDoldur();
        ilkKartaOdaklan();
        Toast.makeText(this, ad + " gizlendi. Ayarlar'dan geri getirebilirsiniz.", Toast.LENGTH_LONG).show();
    }

    private void kapat(final String paket, final String ad) {
        final RemoteService s = hazirServis();
        if (s == null) return;
        Toast.makeText(this, ad + " kapatılıyor…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final int sonuc = Kaldirma.kapat(this, s.adb, paket);
            // Pencere kapanmis olsa da kayit tutulmali, yoksa uygulama geri acilamaz.
            if (sonuc == Kaldirma.KAPATILDI) prefs.kaldirildi(paket, ad);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (sonuc == Kaldirma.IZIN_YOK) {
                    adbYardim(s, paket);
                } else if (sonuc == Kaldirma.OLMADI) {
                    new Pencere(this, R.drawable.s_delete, ad + " kapatılamadı")
                            .mesaj("TV buna izin vermedi. Uygulama bilgisi ekranından \"Devre dışı bırak\"ı "
                                    + "deneyin ya da ana ekrandan gizleyin.")
                            .dugme("Kapat", false, null)
                            .dugme("Uygulama bilgisi", true, () -> uygulamaBilgisi(paket)).goster();
                } else {
                    uygulamalariDoldur();
                    if (getCurrentFocus() == null) ilkKartaOdaklan();
                    Toast.makeText(this, ad + " kapatıldı. Ayarlar'dan geri açabilirsiniz.", Toast.LENGTH_LONG).show();
                }
            });
        }, "kapat").start();
    }

    private void kaldirilanlar() {
        final List<String> l = new ArrayList<>(prefs.kaldirilanlar());
        if (l.isEmpty()) {
            Toast.makeText(this, "Kapatılan uygulama yok", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] adlar = new String[l.size()];
        for (int i = 0; i < adlar.length; i++) adlar[i] = l.get(i).substring(l.get(i).indexOf('|') + 1);
        new Pencere(this, R.drawable.s_home, "Geri açmak için seçin").liste(adlar, w -> {
            final RemoteService s = hazirServis();
            if (s == null) return;
            final String paket = l.get(w).substring(0, l.get(w).indexOf('|'));
            new Thread(() -> {
                final int sonuc = Kaldirma.geriGetir(this, s.adb, paket);
                if (sonuc == Kaldirma.ACILDI) prefs.geriGeldi(paket);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    if (sonuc == Kaldirma.IZIN_YOK) {
                        adbYardim(s, null);
                        return;
                    }
                    uygulamalariDoldur();
                    if (getCurrentFocus() == null) ilkKartaOdaklan();
                    Toast.makeText(this, adlar[w] + (sonuc == Kaldirma.ACILDI ? " geri açıldı"
                            : " geri açılamadı, Play Store'dan kurun"), Toast.LENGTH_LONG).show();
                });
            }, "geri-getir").start();
        }).goster();
    }

    private void uygulamaBilgisi(String paket) {
        ac(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + paket)));
    }

    /** Servis calisiyorsa dondurur; TV izin soracaksa kullaniciyi uyarir. */
    private RemoteService hazirServis() {
        RemoteService s = RemoteService.ornek();
        if (s == null) {
            Toast.makeText(this, "Servis henüz başlamadı, biraz sonra deneyin", Toast.LENGTH_SHORT).show();
        } else if (!Adb.HAZIR.equals(s.adb.durum) && !Adb.ADB_YOK.equals(s.adb.durum)) {
            Toast.makeText(this, "Ekranda izin sorusu çıkarsa \"Her zaman izin ver\"i işaretleyip onaylayın",
                    Toast.LENGTH_LONG).show();
        }
        return s;
    }

    /**
     * Normal uygulamanin yapamadigi islemleri TV'nin kendi ADB'si ile yapar.
     * Ilk seferde TV ekraninda izin sorusu cikar; bilgisayar gerekmez.
     */
    private void adbCalistir(final String komut, final java.util.function.Consumer<String> bitince) {
        final RemoteService s = hazirServis();
        if (s == null) return;
        new Thread(() -> {
            final String cikti = s.adb.calistirBekle(komut, 20000);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (cikti == null) adbYardim(s, null);
                else bitince.accept(cikti);
            });
        }, "adb-islem").start();
    }

    /** paket verilirse, izin acilamayan TV'ler icin elle devre disi birakma yolu da sunulur. */
    private void adbYardim(RemoteService s, final String paket) {
        Pencere p = new Pencere(this, R.drawable.s_settings, "Bir kez izin gerekiyor")
                .genislik(820)
                .mesaj("TV'nin hata ayıklama izni açılmalı (" + s.adb.durumMetni() + ").\n\n"
                        + "1. TV ayarlarında Hakkında bölümündeki \"Android TV OS derlemesi\" (ya da \"Yapı\") satırına 7 kez basın.\n"
                        + "2. Geliştirici seçenekleri'nde \"USB hata ayıklama\"yı açın. \"Ağ üzerinden\" seçeneği varsa onu da açın.\n"
                        + "3. Buraya dönüp yeniden deneyin. Çıkan soruda \"Her zaman izin ver\"i işaretleyip onaylayın.")
                .dugme("Kapat", false, null);
        if (paket != null) p.dugme("Uygulama bilgisi", false, () -> uygulamaBilgisi(paket));
        p.dugme("Geliştirici seçenekleri", true,
                () -> ac(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))).goster();
    }

    // ---- Diger pencereler ----

    private void secenekler(final Apps.Uygulama u) {
        final boolean favori = prefs.favoriler().contains(u.paket), sistem = Kaldirma.sistemMi(this, u.paket);
        new Pencere(this, R.drawable.s_tv, u.ad)
                .liste(new String[]{favori ? "Favorilerden çıkar" : "Favorilere ekle",
                        "Başa taşı", "Gizle", sistem ? "Kapat" : "Kaldır", "Uygulama bilgisi"}, w -> {
                    if (w == 0) {
                        prefs.favori(u.paket, !favori);
                        uygulamalariDoldur();
                        odaklan("u:" + u.paket);
                    } else if (w == 1) {
                        prefs.basaTasi(u.paket);
                        uygulamalariDoldur();
                        View ilk = izgara.getChildAt(0);
                        if (ilk != null) ((ViewGroup) ilk).getChildAt(0).requestFocus();
                    } else if (w == 2) {
                        gizle(u.paket, u.ad);
                    } else if (w == 3) {
                        kaldirSor(u.paket, u.ad);
                    } else {
                        uygulamaBilgisi(u.paket);
                    }
                })
                .goster();
    }

    private void gizlenenler() {
        final List<String> paketler = new ArrayList<>(prefs.gizliler());
        if (paketler.isEmpty()) {
            Toast.makeText(this, "Gizlenen uygulama yok", Toast.LENGTH_SHORT).show();
            return;
        }
        PackageManager pm = getPackageManager();
        String[] adlar = new String[paketler.size()];
        for (int i = 0; i < adlar.length; i++) {
            try {
                adlar[i] = pm.getApplicationLabel(pm.getApplicationInfo(paketler.get(i), 0)).toString();
            } catch (PackageManager.NameNotFoundException e) {
                adlar[i] = paketler.get(i);
            }
        }
        new Pencere(this, R.drawable.s_visibility_off, "Geri getirmek için seçin")
                .liste(adlar, w -> {
                    prefs.gizle(paketler.get(w), false);
                    uygulamalariDoldur();
                })
                .goster();
    }

    private void kumandaBilgisi() {
        final RemoteService s = RemoteService.ornek();
        Ui.Tema t = Ui.t();
        String ip = RemoteService.ip();
        String adres = ip == null ? "(ağ bağlantısı yok)" : "http://" + ip + ":" + RemoteService.PORT;

        LinearLayout icerik = new LinearLayout(this);
        icerik.setGravity(Gravity.CENTER_VERTICAL);
        if (ip != null) {
            // #'den sonrasi (PIN) ag uzerinden gonderilmez; sayfa okuyup adresten siler.
            FrameLayout cerceve = new FrameLayout(this);
            int ic = px(8);
            cerceve.setPadding(ic, ic, ic, ic);
            cerceve.setBackground(Ui.yuvarlak(Color.WHITE, px(12), Math.max(2, px(2)), t.kenar));
            ImageView qr = new ImageView(this);
            qr.setImageBitmap(Qr.bitmap(adres + "/#p=" + prefs.pin(), px(230)));
            qr.setContentDescription("Telefon kumandası QR kodu");
            cerceve.addView(qr, new FrameLayout.LayoutParams(px(230), px(230)));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.rightMargin = px(24);
            icerik.addView(cerceve, qlp);
        }
        TextView metin = Ui.yazi(this, "Telefon TV ile aynı Wi-Fi'da olsun. Kamerayla QR kodu okutun, kumanda açılır. "
                + "Tarayıcı menüsünden \"Ana ekrana ekle\"yi seçerseniz uygulama gibi açılır.\n\n"
                + "Elle: " + adres + "\nPIN: " + prefs.pin()
                + "\n\nTuş izni: " + (s == null ? "servis çalışmıyor" : s.adb.durumMetni()), 18, t.soluk, false);
        metin.setLineSpacing(0, 1.3f);
        icerik.addView(metin, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        new Pencere(this, R.drawable.s_qr_code_2, "Telefon kumandası")
                .genislik(860)
                .icerik(icerik)
                .dugme("Tuş iznini iste", false, () -> {
                    if (s != null) s.adb.calistir("true");
                    Toast.makeText(this, "Ekrandaki soruda \"Her zaman izin ver\"i işaretleyip onaylayın",
                            Toast.LENGTH_LONG).show();
                })
                .dugme("PIN'i değiştir", false, this::pinDegistir)
                .dugme("Kapat", true, null)
                .goster();
    }

    private void pinDegistir() {
        Ui.Tema t = Ui.t();
        final EditText giris = new EditText(this);
        giris.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        giris.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        giris.setGravity(Gravity.CENTER);
        giris.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(30));
        giris.setTypeface(Ui.baslik(this));
        giris.setLetterSpacing(0.4f);
        giris.setTextColor(t.metin);
        giris.setHintTextColor(t.soluk);
        giris.setHint("····");
        giris.setBackground(Ui.yuvarlak(t.yuzey2, px(12), Math.max(2, px(2)), t.kenar));
        giris.setPadding(0, px(10), 0, px(10));

        new Pencere(this, R.drawable.s_qr_code_2, "Yeni PIN")
                .mesaj("Telefon kumandasında kullanılacak 4 haneli PIN'i girin.")
                .icerik(giris)
                .dugme("Vazgeç", false, null)
                .dugme("Kaydet", true, () -> {
                    if (prefs.pinAyarla(giris.getText().toString())) {
                        saatiGuncelle();
                        Toast.makeText(this, "PIN değişti. Telefonda yeni PIN'i girin.", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "PIN 4 rakam olmalı", Toast.LENGTH_SHORT).show();
                    }
                })
                .goster();
        giris.requestFocus();
    }

    private void uykuSec() {
        final int[] dakika = {0, 15, 30, 60, 90, 120};
        final String[] adlar = {"Kapalı", "15 dakika", "30 dakika", "1 saat", "1,5 saat", "2 saat"};
        new Pencere(this, R.drawable.s_bedtime, "Uyku zamanlayıcı")
                .liste(adlar, w -> {
                    RemoteService s = RemoteService.ornek();
                    if (s == null) return;
                    s.uyku(dakika[w]);
                    h.removeCallbacks(saatGorevi);
                    h.post(saatGorevi);
                    Toast.makeText(this, w == 0 ? "Uyku zamanlayıcı kapatıldı" : "TV " + adlar[w] + " sonra kapanacak",
                            Toast.LENGTH_SHORT).show();
                })
                .goster();
    }

    // ---- Yardimcilar ----

    private String surumAdi() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Ust cubugu yeniler; uyku zamanlayicisi calisiyorsa true doner. */
    private boolean saatiGuncelle() {
        Date simdi = new Date();
        saat.setText(new SimpleDateFormat("HH:mm", TR).format(simdi));
        tarih.setText(new SimpleDateFormat("d MMMM EEEE", TR).format(simdi));
        Mac m = Fikstur.goster(this, prefs);
        if (macKimligi != null && !macKimligi.equals(kimlik(m))) macDoldur();
        else if (m != null && macSayaci != null) macSayaci.setText(m.geriSayim());
        slayt.yaz(saat.getText().toString(), tarih.getText().toString(),
                m == null ? "" : m.baslik() + "  ·  " + m.geriSayim());
        String ip = RemoteService.ip();
        StringBuilder sb = new StringBuilder();
        sb.append(ip == null ? "Ağ bağlantısı yok" : "Telefon  " + ip + ":" + RemoteService.PORT + "  ·  PIN " + prefs.pin());
        RemoteService s = RemoteService.ornek();
        long kalan = s == null ? 0 : s.uykuKalanMs();
        if (uykuYazi != null) uykuYazi.setText(kalan > 0 ? "Uyku " + RemoteService.sureYaz(kalan) : "Uyku");
        sb.append("\nBoş RAM ").append(boyut(bosRam())).append("  ·  Boş alan ").append(boyut(bosAlan()));
        bilgi.setText(sb);
        return kalan > 0;
    }

    private long bosRam() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        return m.availMem;
    }

    private static long bosAlan() {
        return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
    }

    private static String boyut(long b) {
        return b >= 1L << 30 ? String.format(TR, "%.1f GB", b / (double) (1L << 30)) : (b >> 20) + " MB";
    }

    private void ac(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Bu ekran bu TV'de yok", Toast.LENGTH_SHORT).show();
        }
    }
}
