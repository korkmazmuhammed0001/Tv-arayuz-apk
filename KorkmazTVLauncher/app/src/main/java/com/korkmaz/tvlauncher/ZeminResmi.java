package com.korkmaz.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Duvar kagidi: alani kirparak doldurur, uzerine tema perdesi ceker. Kartal acik temada ters cevrilir;
 * telefondan yuklenen resim (ozel) oldugu gibi, ortalanarak cizilir.
 */
final class ZeminResmi extends Drawable {
    private static Bitmap kartal;

    private final Paint boya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect kaynak = new Rect();
    private final int perde;
    private final Bitmap resim;
    private final boolean ozel;

    ZeminResmi(Context c, boolean ters, int perde, boolean ozelOlabilir) {
        Bitmap yuklenen = ozelOlabilir ? Duvar.resim(c) : null;
        ozel = yuklenen != null;
        if (!ozel && kartal == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            kartal = BitmapFactory.decodeResource(c.getResources(), R.drawable.wallpaper_bjk, o);
        }
        resim = ozel ? yuklenen : kartal;
        this.perde = perde;
        if (ters && !ozel) {
            boya.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    -1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0})));
        }
    }

    @Override
    public void draw(Canvas c) {
        RectF hedef = new RectF(getBounds());
        if (hedef.isEmpty()) return;
        // Kartal sagda: dikeyde ortalanir, yatayda saga yaslanir.
        float oran = Math.max(hedef.width() / resim.getWidth(), hedef.height() / resim.getHeight());
        int g = Math.round(hedef.width() / oran), y = Math.round(hedef.height() / oran);
        int ust = (resim.getHeight() - y) / 2;
        int sol = ozel ? (resim.getWidth() - g) / 2 : resim.getWidth() - g;
        kaynak.set(sol, ust, sol + g, ust + y);
        c.drawBitmap(resim, kaynak, hedef, boya);
        c.drawColor(perde);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter f) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
