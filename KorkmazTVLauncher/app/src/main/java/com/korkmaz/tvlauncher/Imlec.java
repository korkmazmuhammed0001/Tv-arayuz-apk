package com.korkmaz.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.view.PointerIcon;

/**
 * Koyu temada farenin siyah oku yerine beyaz ok gosterir. Android bunun icin acik bir yol sunmuyor;
 * sistemin "input" servisine dogrudan soyleniyor. Cagri numarasi Android surumune gore degistigi icin
 * bir kez ADB kabugunda okunup saklanir. Desteklenmeyen TV'de sistemin kendi imleci kalir.
 */
final class Imlec {
    private static final String ARAYUZ = "android.hardware.input.IInputManager";
    private static final long ARALIK = 100;

    private final Context c;
    private final Prefs prefs;
    private volatile IBinder girdi;
    private int ozelKod, turKod;
    private PointerIcon beyaz;
    private long son;
    private boolean beyazVerildi, denendi;

    Imlec(Context c) {
        this.c = c;
        prefs = new Prefs(c);
    }

    /** ADB kabugunda calisir: CLASSPATH=apk app_process / com.korkmaz.tvlauncher.Imlec */
    public static void main(String[] a) throws Exception {
        Class<?> s = Class.forName(ARAYUZ + "$Stub");
        System.out.println("KOD " + kod(s, "TRANSACTION_setCustomPointerIcon") + " " + kod(s, "TRANSACTION_setPointerIconType"));
        System.out.flush();
        System.exit(0);
    }

    private static int kod(Class<?> s, String ad) {
        try {
            java.lang.reflect.Field f = s.getDeclaredField(ad);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Fare acilirken cagrilir. Ilk seferi TV'de birkac saniye surer; fare beklemesin diye arka planda yapilir. */
    void hazirla(Adb adb) {
        if (denendi) return;
        denendi = true;
        Thread t = new Thread(() -> kur(adb), "imlec");
        t.setDaemon(true);
        t.start();
    }

    private void kur(Adb adb) {
        try {
            SharedPreferences p = c.getSharedPreferences("imlec", Context.MODE_PRIVATE);
            if (!Build.FINGERPRINT.equals(p.getString("sistem", ""))) {
                String s = adb.calistirBekle("CLASSPATH=" + c.getPackageCodePath() + " app_process / "
                        + Imlec.class.getName(), 15000);
                int i = s == null ? -1 : s.indexOf("KOD ");
                if (i < 0) return;
                String[] k = s.substring(i).trim().split("\\s+");
                p.edit().putInt("ozel", Integer.parseInt(k[1])).putInt("tur", Integer.parseInt(k[2]))
                        .putString("sistem", Build.FINGERPRINT).apply();
            }
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class)
                    .invoke(null, "input");
            ozelKod = p.getInt("ozel", 0);
            turKod = p.getInt("tur", 0);
            if (ozelKod == 0 || turKod == 0) return;
            beyaz = ciz(Math.max(1f, c.getResources().getDisplayMetrics().heightPixels / 720f));
            girdi = b; // en son: uygula() bundan sonra calisir
        } catch (Exception | LinkageError e) {
            girdi = null;
        }
    }

    /**
     * Uygulamalar imleci degistirebildigi icin (baglanti ustunde el gibi) hareket surdukce yinelenir.
     * zorla: hareket durunca son kez.
     */
    void uygula(boolean zorla) {
        if (girdi == null) return;
        boolean koyu = Ui.bul(prefs.tema()).koyu;
        long simdi = SystemClock.uptimeMillis();
        if (koyu ? !zorla && simdi - son < ARALIK : !beyazVerildi) return;
        son = simdi;
        Parcel p = Parcel.obtain(), y = Parcel.obtain();
        try {
            p.writeInterfaceToken(ARAYUZ);
            if (koyu) {
                p.writeInt(1);
                beyaz.writeToParcel(p, 0);
            } else {
                p.writeInt(PointerIcon.TYPE_ARROW);
            }
            girdi.transact(koyu ? ozelKod : turKod, p, y, 0);
            y.readException();
            beyazVerildi = koyu;
        } catch (Exception e) {
            girdi = null;
        } finally {
            p.recycle();
            y.recycle();
        }
    }

    private static PointerIcon ciz(float k) {
        // Klasik ok; ucu (2,2) noktasinda.
        float[] n = {2, 2, 2, 27, 8, 21.5f, 12, 31, 16.5f, 29, 12.5f, 20, 21, 20};
        Path yol = new Path();
        yol.moveTo(n[0] * k, n[1] * k);
        for (int i = 2; i < n.length; i += 2) yol.lineTo(n[i] * k, n[i + 1] * k);
        yol.close();
        Bitmap b = Bitmap.createBitmap(Math.round(26 * k), Math.round(36 * k), Bitmap.Config.ARGB_8888);
        Canvas t = new Canvas(b);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStrokeJoin(Paint.Join.ROUND);
        f.setStyle(Paint.Style.STROKE);
        f.setStrokeWidth(3f * k);
        f.setColor(0xFF12080B);
        t.drawPath(yol, f);
        f.setStyle(Paint.Style.FILL);
        f.setColor(0xFFFFFFFF);
        t.drawPath(yol, f);
        return PointerIcon.create(b, 2 * k, 2 * k);
    }
}
