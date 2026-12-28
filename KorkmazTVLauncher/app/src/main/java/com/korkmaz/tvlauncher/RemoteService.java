package com.korkmaz.tvlauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/** Telefon kumandasini (web sunucusu + tus gonderimi) ve uyku zamanlayicisini calistirir. */
public class RemoteService extends Service {
    static final int PORT = 8080;
    private static final int UYKU_TUSU = 223; // KEYCODE_SLEEP

    private static volatile RemoteService ornek;

    Adb adb;
    Fare fare;
    private Prefs prefs;
    private HttpServer sunucu;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable uykuGorevi = () -> {
        prefs.uykuBitisAyarla(0);
        adb.tus(UYKU_TUSU, false);
    };

    static void baslat(Context c) {
        c.startForegroundService(new Intent(c, RemoteService.class));
    }

    static RemoteService ornek() {
        return ornek;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("kumanda", "Telefon kumandası",
                NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "kumanda")
                .setSmallIcon(R.drawable.ic_korkmaz_mark)
                .setContentTitle("Telefon kumandası açık")
                .build();
        startForeground(1, n);

        prefs = new Prefs(this);
        adb = new Adb(this);
        fare = new Fare(this, adb);
        // Android servisi bellek icin kapatip yeniden baslatmis olabilir; kurulu zamanlayici kaybolmasin.
        uykuPlanla();
        // Telefondan uygulama/kaynak acarken arka plan engeline takilmamak icin
        // kendimize ust katman izni veriyoruz. Ilk seferde TV'de ADB izni sorulur.
        adb.calistir("appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        // Yedek guncelleme yolu (Android kurulum ekrani) "bilinmeyen kaynak" engeline takilmasin.
        adb.calistir("appops set " + getPackageName() + " REQUEST_INSTALL_PACKAGES allow");
        sunucu = new HttpServer(this);
        sunucu.baslat();
        ornek = this;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        ornek = null;
        h.removeCallbacks(uykuGorevi);
        sunucu.durdur();
        fare.kapat();
        adb.kapat();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    /** dakika 0 ise zamanlayici iptal edilir. Bitis ani kalici kaydedilir. */
    void uyku(int dakika) {
        prefs.uykuBitisAyarla(dakika > 0 ? System.currentTimeMillis() + dakika * 60000L : 0);
        uykuPlanla();
    }

    private void uykuPlanla() {
        h.removeCallbacks(uykuGorevi);
        long kalan = uykuKalanMs();
        if (kalan > 0) {
            h.postDelayed(uykuGorevi, kalan);
        } else if (prefs.uykuBitis() != 0) {
            // TV kapali/yeniden baslatilmisken suresi dolmus; acilir acilmaz uyutmuyoruz.
            prefs.uykuBitisAyarla(0);
        }
    }

    long uykuKalanMs() {
        long bitis = prefs.uykuBitis();
        return bitis == 0 ? 0 : Math.max(0, bitis - System.currentTimeMillis());
    }

    /** Kalan sure, yukari yuvarlanmis dakika olarak (0 = kapali). */
    int uykuKalan() {
        long ms = uykuKalanMs();
        return ms == 0 ? 0 : (int) ((ms + 59999) / 60000);
    }

    /** "1:59:42" ya da "4:05" bicimi. */
    static String sureYaz(long ms) {
        long sn = (ms + 999) / 1000;
        long sa = sn / 3600, dk = sn % 3600 / 60, s = sn % 60;
        return sa > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", sa, dk, s)
                : String.format(java.util.Locale.US, "%d:%02d", dk, s);
    }

    /** TV'nin yerel agdaki IPv4 adresi; once Wi-Fi/Ethernet arayuzune bakar. */
    static String ip() {
        try {
            String yedek = null;
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    String ad = ni.getName();
                    if (ad.startsWith("wlan") || ad.startsWith("eth")) return a.getHostAddress();
                    if (yedek == null) yedek = a.getHostAddress();
                }
            }
            return yedek;
        } catch (Exception e) {
            return null;
        }
    }
}
