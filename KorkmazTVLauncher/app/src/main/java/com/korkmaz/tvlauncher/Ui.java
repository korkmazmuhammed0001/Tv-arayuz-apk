package com.korkmaz.tvlauncher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Tasarim sistemi: renkler, yazi tipleri, olculer, kart ve simgeler.
 * Olculer taslaktaki gibi 1280x720 piksel uzerinden verilir ve ekran genisligine olceklenir.
 */
final class Ui {
    static final class Tema {
        /** ad: ayarlarda ve telefonda kullanilan kimlik. */
        final String ad, baslik;
        final boolean koyu;
        final int zemin, yuzey, yuzey2, kenar, metin, soluk, vurgu, vurgu2, simgeZemin;
        /** halka: secili kartin cercevesi; perde: duvar kagidinin, sahne: buyuk yayin kartinin ustundeki renk. */
        final int halka, perde, sahne;

        Tema(String ad, String baslik, boolean koyu, int zemin, int yuzey, int yuzey2, int kenar, int metin,
             int soluk, int vurgu, int vurgu2, int simgeZemin, int halka, int perde, int sahne) {
            this.ad = ad;
            this.baslik = baslik;
            this.koyu = koyu;
            this.zemin = zemin;
            this.yuzey = yuzey;
            this.yuzey2 = yuzey2;
            this.kenar = kenar;
            this.metin = metin;
            this.soluk = soluk;
            this.vurgu = vurgu;
            this.vurgu2 = vurgu2;
            this.simgeZemin = simgeZemin;
            this.halka = halka;
            this.perde = perde;
            this.sahne = sahne;
        }
    }

    static final Tema[] TEMALAR = {
            new Tema("siyah", "Siyah Beyaz", true, 0xFF090A0C, 0xFF14161A, 0xFF1B1E23, 0xFF4A4F58,
                    0xFFFFFFFF, 0xFFB5BBC4, 0xFFFFFFFF, 0xFFB5BBC4, 0xFF2A2E35,
                    0xFFFFFFFF, 0x99090A0C, 0x33000000),
            new Tema("beyaz", "Beyaz Siyah", false, 0xFFF4F4F5, 0xFFFFFFFF, 0xFFF7F7F8, 0xFFC4C7CC,
                    0xFF0B0C0E, 0xFF50555E, 0xFF0B0C0E, 0xFF50555E, 0xFFE9EAEC,
                    0xFF0B0C0E, 0xCCF4F4F5, 0x33000000),
            new Tema("kirmizi", "Kartal Kırmızısı", true, 0xFF0C0507, 0xFF1A0D11, 0xFF231318, 0xFF7A2234,
                    0xFFFFFFFF, 0xFFD0B8BD, 0xFFFF6B7D, 0xFFFF6B7D, 0xFF3A1520,
                    0xFFFF3B55, 0xA61A0207, 0x99C8102E),
    };

    /** Onay (birincil) dugmesi ve guncelleme rengi. */
    static final int ONAY = 0xFFC8102E;

    private static Tema tema = TEMALAR[0];
    private static Typeface baslik;

    private Ui() {}

    static Tema t() {
        return tema;
    }

    static void temaYukle(Prefs p) {
        tema = bul(p.tema());
    }

    static Tema bul(String ad) {
        for (Tema x : TEMALAR) if (x.ad.equals(ad)) return x;
        return TEMALAR[0];
    }

    /** Taslak pikselini (1280 genislik) bu ekranin pikseline cevirir. */
    static int px(Context c, float taslakPx) {
        int genislik = Resources.getSystem().getDisplayMetrics().widthPixels;
        int yukseklik = Resources.getSystem().getDisplayMetrics().heightPixels;
        return Math.round(taslakPx * Math.max(genislik, yukseklik) / 1280f);
    }

    /** Basliklar Geist (marka yazisi), metinler TV'nin kendi sans-serif yazi tipi. */
    static Typeface baslik(Context c) {
        if (baslik == null) baslik = Typeface.createFromAsset(c.getAssets(), "Geist-600.ttf");
        return baslik;
    }

    static TextView yazi(Context c, String metin, float taslakPx, int renk, boolean baslikMi) {
        TextView t = new TextView(c);
        t.setText(metin);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(c, taslakPx));
        t.setTextColor(renk);
        t.setTypeface(baslikMi ? baslik(c) : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    static ImageView simge(Context c, int kaynak, int renk) {
        ImageView iv = new ImageView(c);
        Drawable d = c.getDrawable(kaynak).mutate();
        d.setTint(renk);
        iv.setImageDrawable(d);
        return iv;
    }

    static GradientDrawable yuvarlak(int dolgu, float yaricap, int kenarKalinlik, int kenarRengi) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(dolgu);
        g.setCornerRadius(yaricap);
        if (kenarKalinlik > 0) g.setStroke(kenarKalinlik, kenarRengi);
        return g;
    }

    /** Kartin dis bosluk payi: secim halkasi bu alana cizilir. */
    static int halkaPayi(Context c) {
        return px(c, 8);
    }

    /**
     * Kart: dista secim halkasi icin bos pay, icte kenarlikli yuzey.
     * Kenarlik icerigin (afis resmi dahil) ustune cizilir, boylece beyaz afisler zeminde kaybolmaz.
     * Secilince olceklenmez (afisler bulaniklasmasin), yalnizca halka gorunur.
     * Icerik {@link #ic(View)} ile alinan ic katmana eklenir.
     */
    static FrameLayout kart(Context c, boolean birincil, float yaricapPx) {
        return kart(c, birincil ? ONAY : tema.yuzey, birincil ? ONAY : tema.kenar, yaricapPx);
    }

    static FrameLayout kart(Context c, int dolgu, int kenar, float yaricapPx) {
        final int pay = halkaPayi(c);
        final float r = px(c, yaricapPx);
        FrameLayout dis = new FrameLayout(c);
        dis.setPadding(pay, pay, pay, pay);
        dis.setClipToPadding(false);
        final GradientDrawable halka = yuvarlak(Color.TRANSPARENT, r + pay, px(c, 4), tema.halka);
        halka.setAlpha(0);
        dis.setBackground(halka);

        FrameLayout ic = new FrameLayout(c);
        ic.setBackground(yuvarlak(dolgu, r, 0, 0));
        ic.setForeground(yuvarlak(Color.TRANSPARENT, r, Math.max(2, px(c, 2)), kenar));
        ic.setClipToOutline(true);
        dis.addView(ic, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Android secili ogenin ustune gri perde cekiyor; renkleri solduruyor, halkamiz yeterli.
        dis.setDefaultFocusHighlightEnabled(false);
        dis.setFocusable(true);
        dis.setClickable(true);
        dis.setOnFocusChangeListener((v, odak) -> {
            halka.setAlpha(odak ? 255 : 0);
            v.invalidate();
            Object dinleyen = v.getTag(R.id.odak_dinleyen);
            if (dinleyen != null) ((OdakDinleyen) dinleyen).odak(odak);
        });
        return dis;
    }

    static FrameLayout kart(Context c, boolean birincil) {
        return kart(c, birincil, 14);
    }

    interface OdakDinleyen {
        void odak(boolean var);
    }

    /** Kart secilince ya da secim gidince haber verir (orn. altindaki adi belirginlestirmek icin). */
    static void odakta(View kart, OdakDinleyen d) {
        kart.setTag(R.id.odak_dinleyen, d);
    }

    static FrameLayout ic(View kart) {
        return (FrameLayout) ((FrameLayout) kart).getChildAt(0);
    }

    /** Taslak boyutundaki ic alana halka payini ekler: kartin toplam olcusu. */
    static int disOlcu(Context c, float icTaslakPx) {
        return px(c, icTaslakPx) + 2 * halkaPayi(c);
    }

    /** a rengini b'nin uzerine oran kadar karistirir (simge zeminleri icin). */
    static int karistir(int a, int b, float oran) {
        int r = Math.round(Color.red(a) * oran + Color.red(b) * (1 - oran));
        int g = Math.round(Color.green(a) * oran + Color.green(b) * (1 - oran));
        int bl = Math.round(Color.blue(a) * oran + Color.blue(b) * (1 - oran));
        return Color.rgb(r, g, bl);
    }
}
