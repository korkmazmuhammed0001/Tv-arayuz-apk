package com.korkmaz.tvlauncher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/**
 * Temaya uyan kendi penceremiz (sistemin AlertDialog'u bu TV'de acik temada da koyu cikiyor).
 * Kirmizi yalnizca onay (birincil) dugmesinde ve guncelleme simgesinde.
 */
final class Pencere {
    private final Activity a;
    private final Dialog d;
    private final LinearLayout panel, govde, dugmeler;
    private View odaklanacak;
    private int genislik;
    private boolean yanda;

    Pencere(Activity a, int simge, String baslik) {
        this.a = a;
        Ui.Tema t = Ui.t();
        genislik = Ui.px(a, 660);
        d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.px(a, 30), Ui.px(a, 26), Ui.px(a, 30), Ui.px(a, 24));
        panel.setBackground(Ui.yuvarlak(t.yuzey, Ui.px(a, 18), Math.max(2, Ui.px(a, 2)), t.kenar));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);

        LinearLayout ust = new LinearLayout(a);
        ust.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout cip = new FrameLayout(a);
        boolean yesil = simge == R.drawable.s_system_update;
        cip.setBackground(Ui.yuvarlak(yesil ? Ui.karistir(Ui.ONAY, t.yuzey, t.koyu ? 0.22f : 0.14f) : t.simgeZemin,
                Ui.px(a, 12), 0, 0));
        int s = Ui.px(a, 24);
        cip.addView(Ui.simge(a, simge, yesil ? Ui.ONAY : t.vurgu), new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        ust.addView(cip, new LinearLayout.LayoutParams(Ui.px(a, 44), Ui.px(a, 44)));
        TextView b = Ui.yazi(a, baslik, 27, t.metin, true);
        b.setPadding(Ui.px(a, 14), 0, 0, 0);
        ust.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(ust);

        govde = new LinearLayout(a);
        govde.setOrientation(LinearLayout.VERTICAL);
        govde.setClipChildren(false);
        govde.setClipToPadding(false);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = Ui.px(a, 14);
        panel.addView(govde, glp);

        dugmeler = new LinearLayout(a);
        dugmeler.setGravity(Gravity.END);
        dugmeler.setClipChildren(false);
        dugmeler.setClipToPadding(false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.px(a, 14);
        panel.addView(dugmeler, dlp);

        // Uzun liste/metin ekrana sigmazsa kaydirilir.
        ScrollView kaydir = new ScrollView(a);
        kaydir.setClipChildren(false);
        kaydir.setClipToPadding(false);
        kaydir.setVerticalScrollBarEnabled(false);
        kaydir.setFocusable(false); // secim kaydirma alanina degil dugmelere gitsin
        kaydir.setFillViewport(true);
        kaydir.addView(panel);
        d.setContentView(kaydir);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.45f);
        }
    }

    Pencere genislik(float taslakPx) {
        genislik = Ui.px(a, taslakPx);
        return this;
    }

    Pencere mesaj(String m) {
        TextView t = Ui.yazi(a, m, 19, Ui.t().soluk, false);
        t.setLineSpacing(0, 1.3f);
        govde.addView(t);
        return this;
    }

    Pencere icerik(View v) {
        govde.addView(v);
        return this;
    }

    /** Hap seklinde dugme; birincil olan kirmizi ve pencere acilinca secili gelir. */
    Pencere dugme(String ad, boolean birincil, Runnable tik) {
        FrameLayout k = Ui.kart(a, birincil, 26);
        TextView t = Ui.yazi(a, ad, 19, birincil ? Color.WHITE : Ui.t().metin, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.px(a, 24), 0, Ui.px(a, 24), 0);
        Ui.ic(k).addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        k.setOnClickListener(v -> {
            d.dismiss();
            if (tik != null) tik.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                Ui.disOlcu(a, 52));
        dugmeler.addView(k, lp);
        if (birincil || odaklanacak == null) odaklanacak = k;
        return this;
    }

    /** Alt alta secenekler; secilince pencere kapanir ve sira numarasi bildirilir. */
    Pencere liste(String[] ogeler, IntConsumer secim) {
        for (int i = 0; i < ogeler.length; i++) {
            final int sira = i;
            FrameLayout k = Ui.kart(a, false, 12);
            TextView t = Ui.yazi(a, ogeler[i], 20, Ui.t().metin, false);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Ui.px(a, 18), 0, Ui.px(a, 18), 0);
            Ui.ic(k).addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            k.setOnClickListener(v -> {
                d.dismiss();
                secim.accept(sira);
            });
            govde.addView(k, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.disOlcu(a, 54)));
            if (odaklanacak == null) odaklanacak = k;
        }
        return this;
    }

    /** Ekranin sagina yaslanan, boydan boya panel. */
    Pencere yanda() {
        yanda = true;
        genislik = Ui.px(a, 500);
        panel.setBackgroundColor(Ui.t().yuzey);
        panel.setPadding(Ui.px(a, 28), Ui.px(a, 40), Ui.px(a, 28), Ui.px(a, 28));
        dugmeler.setVisibility(View.GONE);
        return this;
    }

    /** Simge, baslik ve altinda durumu olan satir (ayarlar paneli). */
    Pencere satir(int simge, String ad, String durum, Runnable tik) {
        return satir(Ui.simge(a, simge, Ui.t().vurgu), 26, ad, durum, tik);
    }

    /** Uygulama simgeli satir. */
    Pencere satir(Drawable ikon, String ad, String durum, Runnable tik) {
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(ikon);
        return satir(iv, 38, ad, durum, tik);
    }

    private Pencere satir(ImageView simge, float simgePx, String ad, String durum, Runnable tik) {
        Ui.Tema t = Ui.t();
        FrameLayout k = Ui.kart(a, t.yuzey, t.yuzey, 14);
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(Ui.px(a, 14), 0, Ui.px(a, 14), 0);
        FrameLayout cip = new FrameLayout(a);
        cip.setBackground(Ui.yuvarlak(t.simgeZemin, Ui.px(a, 12), 0, 0));
        int s = Ui.px(a, simgePx);
        cip.addView(simge, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        l.addView(cip, new LinearLayout.LayoutParams(Ui.px(a, 48), Ui.px(a, 48)));
        LinearLayout yazi = new LinearLayout(a);
        yazi.setOrientation(LinearLayout.VERTICAL);
        yazi.setPadding(Ui.px(a, 16), 0, 0, 0);
        yazi.addView(Ui.yazi(a, ad, 20, t.metin, true));
        TextView alt = Ui.yazi(a, durum, 16, t.soluk, false);
        alt.setPadding(0, Ui.px(a, 5), 0, 0);
        yazi.addView(alt);
        l.addView(yazi, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.ic(k).addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        k.setContentDescription(ad + ", " + durum);
        k.setOnClickListener(v -> {
            d.dismiss();
            tik.run();
        });
        govde.addView(k, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.disOlcu(a, 70)));
        if (odaklanacak == null) odaklanacak = k;
        return this;
    }

    /** Panelin en altinda kucuk not. */
    Pencere altNot(String m) {
        govde.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
        ((LinearLayout.LayoutParams) govde.getLayoutParams()).height = 0;
        ((LinearLayout.LayoutParams) govde.getLayoutParams()).weight = 1f;
        TextView t = Ui.yazi(a, m, 16, Ui.t().soluk, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(Ui.px(a, 8), Ui.px(a, 16), Ui.px(a, 8), 0);
        govde.addView(t);
        return this;
    }

    void goster() {
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            if (yanda) w.setGravity(Gravity.END);
            w.setLayout(genislik, yanda ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (odaklanacak != null) odaklanacak.requestFocus();
    }

    void kapat() {
        d.dismiss();
    }
}
