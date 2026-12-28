package com.korkmaz.tvlauncher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Internet varsa GitHub'daki son surumun surum.json dosyasina bakar, yeni surum varsa indirip kurar.
 * Android yalnizca ayni anahtarla imzali APK'yi eskisinin uzerine kurar; ayrica dosya
 * surum.json'daki SHA-256 ozetiyle karsilastirilir.
 */
final class Guncelleme {
    static final String ADRES = BuildConfig.GUNCELLEME_ADRESI;
    /** Ana ekran her acildiginda, en fazla yarim saatte bir bakilir. */
    private static final long ARALIK = 30 * 60 * 1000L;
    /** Internet yokken tekrar deneme araligi. */
    private static final long AGSIZ_TEKRAR = 2 * 60 * 1000L;
    private static final int AZAMI_BOYUT = 30 * 1024 * 1024;

    static final class Bilgi {
        int kod;
        String ad, apk, sha256, notlar;
    }

    interface Sonuc<T> {
        void al(T deger);
    }

    private static final Handler ANA = new Handler(Looper.getMainLooper());
    private static volatile Bilgi bekleyen;
    private static volatile long sonKontrol;

    private Guncelleme() {}

    static Bilgi bekleyen() {
        return bekleyen;
    }

    /** Sonuc ana is parcaciginda doner: yeni surum varsa Bilgi, yoksa null. */
    static void denetle(Context c, boolean zorla, final Sonuc<Bilgi> sonuc) {
        long simdi = SystemClock.elapsedRealtime();
        if (!zorla && sonKontrol != 0 && simdi - sonKontrol < ARALIK) {
            sonuc.al(bekleyen);
            return;
        }
        sonKontrol = simdi;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                if (Fikstur.yenile(app)) MainActivity.gorunumDegisti();
            } catch (Exception ignored) {
                // Mac listesi alinamazsa eldekiyle devam; guncelleme denetimini etkilemez.
            }
            try {
                JSONObject j = new JSONObject(new String(indir(ADRES), StandardCharsets.UTF_8));
                Bilgi b = null;
                if (j.getInt("kod") > surumKodu(app)) {
                    b = new Bilgi();
                    b.kod = j.getInt("kod");
                    b.ad = j.optString("ad", String.valueOf(b.kod));
                    b.apk = j.getString("apk");
                    b.sha256 = j.getString("sha256");
                    b.notlar = j.optString("notlar", "");
                }
                bekleyen = b;
            } catch (Exception e) {
                // Internet yoksa ya da site acilmadiysa bir sure sonra yeniden denenir.
                sonKontrol = SystemClock.elapsedRealtime() - ARALIK + AGSIZ_TEKRAR;
            }
            final Bilgi s = bekleyen;
            ANA.post(() -> sonuc.al(s));
        }, "guncelleme-denetle").start();
    }

    /** Indirir, dogrular ve kurar. Durum iletileri ana is parcacigina gelir. */
    static void kur(Context c, final Bilgi b, final Sonuc<String> ileti) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                yaz(ileti, "Güncelleme indiriliyor…");
                byte[] veri = indir(b.apk);
                if (!ozet(veri).equalsIgnoreCase(b.sha256)) throw new IOException("dosya doğrulanamadı");
                File dosya = new File(app.getExternalFilesDir(null), "guncelleme.apk");
                try (FileOutputStream o = new FileOutputStream(dosya)) {
                    o.write(veri);
                }

                // Once TV'nin ADB'si ile sessiz kurulum; olmazsa Android'in kurulum onayi.
                RemoteService s = RemoteService.ornek();
                if (s != null && !Adb.ADB_YOK.equals(s.adb.durum)) {
                    yaz(ileti, "Kuruluyor… Ekran birkaç saniye kararabilir.");
                    // Sistem uygulamanin Android/data klasorunu okuyamiyor ("APK cozumlenemedi");
                    // dosyayi kabuk okuyup pm'e standart girdiden aktariyor. TV'de denendi.
                    String cikti = s.adb.calistirBekle("cat '" + dosya.getAbsolutePath() + "' | pm install -r -S "
                            + dosya.length(), 180000);
                    if (cikti != null && cikti.contains("Success")) return;
                }
                yaz(ileti, "Kurulum onayı açılıyor…");
                paketKurucuyla(app, dosya);
            } catch (Exception e) {
                yaz(ileti, "Güncelleme başarısız: " + e.getMessage());
            }
        }, "guncelleme-kur").start();
    }

    private static void paketKurucuyla(Context c, File dosya) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        int id = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
        try (PackageInstaller.Session oturum = pi.openSession(id)) {
            try (OutputStream o = oturum.openWrite("korkmaz-tv", 0, dosya.length());
                 InputStream in = new java.io.FileInputStream(dosya)) {
                byte[] tampon = new byte[65536];
                int r;
                while ((r = in.read(tampon)) > 0) o.write(tampon, 0, r);
                oturum.fsync(o);
            }
            Intent i = new Intent(c, GuncellemeAlici.class);
            PendingIntent pi2 = PendingIntent.getBroadcast(c, id, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            oturum.commit(pi2.getIntentSender());
        }
    }

    static int surumKodu(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static byte[] indir(String adres) throws IOException {
        HttpURLConnection b = (HttpURLConnection) new URL(adres).openConnection();
        b.setConnectTimeout(10000);
        b.setReadTimeout(30000);
        b.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (b.getResponseCode() != 200) throw new IOException("sunucu yanıtı " + b.getResponseCode());
            try (InputStream in = b.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] tampon = new byte[16384];
                int r;
                while ((r = in.read(tampon)) > 0) {
                    o.write(tampon, 0, r);
                    if (o.size() > AZAMI_BOYUT) throw new IOException("dosya çok büyük");
                }
                return o.toByteArray();
            }
        } finally {
            b.disconnect();
        }
    }

    private static String ozet(byte[] veri) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(veri)) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void yaz(Sonuc<String> ileti, String m) {
        ANA.post(() -> ileti.al(m));
    }
}
