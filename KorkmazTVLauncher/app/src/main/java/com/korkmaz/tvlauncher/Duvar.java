package com.korkmaz.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Telefondan yuklenen duvar kagidi. Telefon resmi kucultup gonderir; burada yine de denetlenir. */
final class Duvar {
    static final int EN_COK = 6 << 20;
    private static final int EN_GENIS = 1920;

    private static Bitmap onbellek;
    private static long onbellekTarihi;

    private Duvar() {}

    private static File dosya(Context c) {
        return new File(c.getFilesDir(), "duvar.jpg");
    }

    static boolean var(Context c) {
        return dosya(c).exists();
    }

    /** Dosya eksik ya da bozuksa eskisi yerinde kalir ve false doner. */
    static synchronized boolean kaydet(Context c, InputStream in, int uzunluk) throws IOException {
        File gecici = new File(c.getFilesDir(), "duvar.tmp");
        try {
            int kalan = uzunluk;
            try (OutputStream o = new FileOutputStream(gecici)) {
                byte[] t = new byte[16384];
                int r;
                while (kalan > 0 && (r = in.read(t, 0, Math.min(t.length, kalan))) > 0) {
                    o.write(t, 0, r);
                    kalan -= r;
                }
            }
            if (kalan > 0) return false;
            Bitmap b = coz(gecici);
            if (b == null) return false;
            b.recycle();
            return gecici.renameTo(dosya(c));
        } finally {
            gecici.delete();
        }
    }

    static synchronized void sil(Context c) {
        dosya(c).delete();
        onbellek = null;
    }

    /** Yuklenen resim yoksa ya da acilamiyorsa null. */
    static synchronized Bitmap resim(Context c) {
        File f = dosya(c);
        if (!f.exists()) return null;
        if (onbellek == null || onbellekTarihi != f.lastModified()) {
            onbellek = coz(f);
            onbellekTarihi = f.lastModified();
        }
        return onbellek;
    }

    /** Cok buyuk resimler bellegi doldurmasin diye kucultulerek acilir. */
    private static Bitmap coz(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > EN_GENIS) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }
}
