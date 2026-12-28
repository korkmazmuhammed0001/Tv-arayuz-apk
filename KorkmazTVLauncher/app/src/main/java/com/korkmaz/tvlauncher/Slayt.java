package com.korkmaz.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ekran koruyucu: duvar kagitlari (varsa telefondan yuklenen de) buyuk saatle doner.
 * Saat her resimde yer degistirir, ekranda iz birakmaz.
 */
final class Slayt extends FrameLayout {
    private static final int SURE = 10000, GECIS = 900;
    private static final int[] RESIMLER = {
            R.drawable.wallpaper_bjk, R.drawable.wallpaper_bjk_2, R.drawable.wallpaper_bjk_3};
    private static final int[] KOSELER = {
            Gravity.BOTTOM | Gravity.START, Gravity.TOP | Gravity.END,
            Gravity.BOTTOM | Gravity.END, Gravity.TOP | Gravity.START};

    private final ImageView[] kat = new ImageView[2];
    private final LinearLayout yazi;
    private final TextView saat, tarih, mac;
    private int sira, ust;
    private boolean acik;
    private final Runnable sonraki = this::sonrakiResim;

    Slayt(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        setVisibility(GONE);
        for (int i = 0; i < 2; i++) {
            kat[i] = new ImageView(c);
            kat[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(kat[i], new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        View perde = new View(c);
        perde.setBackgroundColor(0x4D000000);
        addView(perde);
        yazi = new LinearLayout(c);
        yazi.setOrientation(LinearLayout.VERTICAL);
        saat = Ui.yazi(c, "", 120, Color.WHITE, true);
        saat.setLetterSpacing(-0.03f);
        saat.setFontFeatureSettings("tnum");
        tarih = Ui.yazi(c, "", 28, Color.WHITE, false);
        mac = Ui.yazi(c, "", 22, 0xE6FFFFFF, false);
        mac.setPadding(0, Ui.px(c, 14), 0, 0);
        yazi.addView(saat);
        yazi.addView(tarih);
        yazi.addView(mac);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.px(c, 64), Ui.px(c, 52), Ui.px(c, 64), Ui.px(c, 52));
        addView(yazi, lp);
    }

    boolean acikMi() {
        return acik;
    }

    void baslat() {
        if (acik) return;
        acik = true;
        kat[0].setAlpha(0f);
        kat[1].setAlpha(0f);
        setAlpha(0f);
        setVisibility(VISIBLE);
        animate().alpha(1f).setDuration(400);
        sonrakiResim();
    }

    void durdur() {
        if (!acik) return;
        acik = false;
        removeCallbacks(sonraki);
        animate().cancel();
        setVisibility(GONE);
        for (ImageView k : kat) {
            k.animate().cancel();
            k.setImageDrawable(null); // resimler bellekte kalmasin
        }
    }

    void yaz(String s, String t, String m) {
        saat.setText(s);
        tarih.setText(t);
        mac.setText(m);
        mac.setVisibility(m.isEmpty() ? GONE : VISIBLE);
    }

    private void sonrakiResim() {
        if (!acik) return;
        final int no = sira++;
        final Context c = getContext().getApplicationContext();
        new Thread(() -> {
            int toplam = RESIMLER.length + (Duvar.var(c) ? 1 : 0), i = no % toplam;
            Bitmap b = i == RESIMLER.length ? Duvar.resim(c) : null;
            if (b == null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = false;
                b = BitmapFactory.decodeResource(c.getResources(), RESIMLER[i % RESIMLER.length], o);
            }
            final Bitmap resim = b;
            post(() -> goster(resim, no));
        }, "slayt").start();
    }

    private void goster(Bitmap b, int no) {
        if (!acik) return;
        ust = 1 - ust;
        kat[ust].setImageBitmap(b);
        kat[ust].animate().alpha(1f).setDuration(GECIS);
        kat[1 - ust].animate().alpha(0f).setDuration(GECIS);
        LayoutParams lp = (LayoutParams) yazi.getLayoutParams();
        lp.gravity = KOSELER[no % KOSELER.length];
        yazi.setLayoutParams(lp);
        int yasla = (lp.gravity & Gravity.END) == Gravity.END ? Gravity.END : Gravity.START;
        for (TextView t : new TextView[]{saat, tarih, mac}) t.setGravity(yasla);
        removeCallbacks(sonraki);
        postDelayed(sonraki, SURE);
    }
}
