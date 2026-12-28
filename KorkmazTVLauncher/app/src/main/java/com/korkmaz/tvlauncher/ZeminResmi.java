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

/** Kartalli duvar kagidi: alani kirparak doldurur, uzerine tema perdesi ceker. Acik temada renkler ters cevrilir. */
final class ZeminResmi extends Drawable {
    private static Bitmap resim;

    private final Paint boya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect kaynak = new Rect();
    private final int perde;

    ZeminResmi(Context c, boolean ters, int perde) {
        if (resim == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            resim = BitmapFactory.decodeResource(c.getResources(), R.drawable.wallpaper_bjk, o);
        }
        this.perde = perde;
        if (ters) {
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
        kaynak.set(resim.getWidth() - g, ust, resim.getWidth(), ust + y);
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
