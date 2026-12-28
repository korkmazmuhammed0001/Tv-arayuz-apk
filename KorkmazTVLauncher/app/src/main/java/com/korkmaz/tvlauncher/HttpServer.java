package com.korkmaz.tvlauncher;

import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Telefon kumandasi icin kucuk HTTP sunucusu. Sayfa herkese acik, /api/ altindaki
 * her istek TV ekraninda gorunen PIN'i ister.
 */
final class HttpServer {
    private static final class Yanit {
        final int kod;
        final String tur;
        final byte[] veri;
        final boolean onbellek;

        Yanit(int kod, String tur, byte[] veri, boolean onbellek) {
            this.kod = kod;
            this.tur = tur;
            this.veri = veri;
            this.onbellek = onbellek;
        }
    }

    private final RemoteService s;
    private final Prefs prefs;
    private final ExecutorService havuz = Executors.newFixedThreadPool(3);
    private final Map<String, byte[]> ikonlar = new ConcurrentHashMap<>();
    private final Set<String> guvenliler = new HashSet<>();
    private int yanlis;
    private long kilitBitis;
    private volatile boolean calisiyor;
    private volatile ServerSocket ss;

    HttpServer(RemoteService s) {
        this.s = s;
        this.prefs = new Prefs(s);
    }

    void baslat() {
        calisiyor = true;
        Thread t = new Thread(this::dinle, "kumanda-http");
        t.setDaemon(true);
        t.start();
    }

    void durdur() {
        calisiyor = false;
        try {
            if (ss != null) ss.close();
        } catch (IOException ignored) {
        }
        havuz.shutdownNow();
    }

    private void dinle() {
        while (calisiyor) {
            try (ServerSocket sock = new ServerSocket()) {
                sock.setReuseAddress(true);
                sock.bind(new InetSocketAddress(RemoteService.PORT));
                ss = sock;
                while (calisiyor) {
                    final Socket c = sock.accept();
                    havuz.execute(() -> isle(c));
                }
            } catch (IOException e) {
                if (calisiyor) SystemClock.sleep(3000);
            }
        }
    }

    private void isle(Socket c) {
        try (Socket sk = c) {
            sk.setSoTimeout(10000);
            InputStream in = new BufferedInputStream(sk.getInputStream());
            String ilk = satir(in);
            if (ilk == null) return;
            String[] p = ilk.split(" ");
            if (p.length < 2) return;
            Map<String, String> basliklar = new HashMap<>();
            String l;
            while ((l = satir(in)) != null && !l.isEmpty()) {
                int i = l.indexOf(':');
                if (i > 0) basliklar.put(l.substring(0, i).trim().toLowerCase(Locale.US), l.substring(i + 1).trim());
            }
            int uzunluk = sayi(basliklar.get("content-length"), 0);
            if (p[0].equals("POST") && p[1].equals("/api/duvar")) {
                yaz(sk.getOutputStream(), duvarAl(sk.getInetAddress().getHostAddress(), basliklar.get("x-pin"), in, uzunluk));
                return;
            }
            if (uzunluk < 0 || uzunluk > 8192) {
                yaz(sk.getOutputStream(), metin(400, "Çok büyük istek"));
                return;
            }
            byte[] govde = new byte[uzunluk];
            int n = 0;
            while (n < uzunluk) {
                int r = in.read(govde, n, uzunluk - n);
                if (r < 0) break;
                n += r;
            }
            String hedef = p[1], yol = hedef;
            Map<String, String> sorgu = new HashMap<>();
            int soru = hedef.indexOf('?');
            if (soru >= 0) {
                yol = hedef.substring(0, soru);
                for (String parca : hedef.substring(soru + 1).split("&")) {
                    int e = parca.indexOf('=');
                    if (e > 0) sorgu.put(coz(parca.substring(0, e)), coz(parca.substring(e + 1)));
                }
            }
            yaz(sk.getOutputStream(), yonlendir(sk.getInetAddress().getHostAddress(), yol, sorgu, basliklar, new String(govde, 0, n, StandardCharsets.UTF_8)));
        } catch (Exception ignored) {
        }
    }

    /** Duvar kagidi yukleme: govde ancak PIN dogruysa okunur. */
    private Yanit duvarAl(String istemci, String pin, InputStream in, int uzunluk) throws IOException, JSONException {
        int red = pinDenetle(istemci, pin);
        if (red != 0) return pinReddi(red);
        if (uzunluk <= 0 || uzunluk > Duvar.EN_COK) return metin(400, "Resim çok büyük");
        if (!Duvar.kaydet(s, in, uzunluk)) return metin(400, "Resim açılamadı");
        MainActivity.gorunumDegisti();
        return tamam();
    }

    private static Yanit pinReddi(int kod) throws JSONException {
        return json(kod, new JSONObject().put("hata", kod == 429 ? "bekle" : "pin"));
    }

    private Yanit yonlendir(String istemci, String yol, Map<String, String> q, Map<String, String> basliklar, String govde)
            throws IOException, JSONException {
        switch (yol) {
            case "/":
            case "/index.html": {
                // Stil ve betik adresine surum kodu eklenir: telefon her guncellemede yenisini indirir,
                // onbellekteki eski dosyayi kullanmaz.
                Yanit y = varlik("remote.html", "text/html; charset=utf-8");
                String sayfa = new String(y.veri, StandardCharsets.UTF_8)
                        .replace("{{SURUM}}", String.valueOf(Guncelleme.surumKodu(s)));
                return new Yanit(200, y.tur, sayfa.getBytes(StandardCharsets.UTF_8), false);
            }
            case "/manifest.json":
                return varlik("manifest.json", "application/manifest+json");
            case "/logo.png":
                return varlik("logo.png", "image/png");
            case "/font.ttf":
                return varlik("Geist-600.ttf", "font/ttf");
            case "/stil.css":
                return varlik("stil.css", "text/css; charset=utf-8");
            case "/kumanda.js":
                return varlik("kumanda.js", "text/javascript; charset=utf-8");
        }
        if (!yol.startsWith("/api/")) return metin(404, "Bulunamadı");

        String pin = basliklar.containsKey("x-pin") ? basliklar.get("x-pin") : q.get("k");
        int red = pinDenetle(istemci, pin);
        if (red != 0) return pinReddi(red);

        switch (yol) {
            case "/api/durum":
                return json(200, new JSONObject()
                        .put("adb", s.adb.durum)
                        .put("adbMetin", s.adb.durumMetni())
                        .put("uyku", s.uykuKalan())
                        .put("uykuSn", s.uykuKalanMs() / 1000)
                        .put("tema", prefs.tema()));
            case "/api/tema": {
                // TV ile telefon ayni temayi kullanir; telefon degistirirse TV ekrani da aninda degisir.
                String t = q.get("t");
                if (!Ui.bul(t).ad.equals(t)) return metin(400, "Geçersiz tema");
                prefs.temaAyarla(t);
                MainActivity.temaDegisti();
                return json(200, new JSONObject().put("tema", t));
            }
            case "/api/mac": {
                if (!govde.isEmpty()) {
                    JSONObject g;
                    try {
                        g = new JSONObject(govde);
                    } catch (JSONException e) {
                        return metin(400, "Geçersiz istek");
                    }
                    String rakip = Mac.temizle(g.optString("rakip"));
                    long zaman = Mac.coz(g.optString("tarih"), g.optString("saat"), "yyyy-MM-dd");
                    if (zaman < 0) return metin(400, "Tarih geçersiz");
                    prefs.macAyarla(rakip, rakip.isEmpty() ? 0 : zaman);
                    MainActivity.gorunumDegisti();
                }
                Mac m = prefs.elleMac(), sirada = Fikstur.goster(s, prefs);
                return json(200, new JSONObject()
                        .put("rakip", m == null ? "" : m.rakip)
                        .put("tarih", m == null ? "" : m.yaz("yyyy-MM-dd"))
                        .put("saat", m == null ? "" : m.yaz("HH:mm"))
                        .put("sirada", sirada == null ? "" : sirada.baslik() + ", " + sirada.ayrinti())
                        .put("duvar", Duvar.var(s)));
            }
            case "/api/duvar-sil":
                Duvar.sil(s);
                MainActivity.gorunumDegisti();
                return tamam();
            case "/api/uygulamalar": {
                JSONArray a = new JSONArray();
                for (Apps.Uygulama u : Apps.yukle(s, prefs, MainActivity.HARIC, false)) {
                    a.put(new JSONObject().put("p", u.paket).put("a", u.ad));
                }
                return json(200, a);
            }
            case "/api/ikon": {
                byte[] png = ikon(q.get("p"));
                return png == null ? metin(404, "Yok") : new Yanit(200, "image/png", png, true);
            }
            case "/api/kaynaklar": {
                JSONArray a = new JSONArray();
                for (Sources.Kaynak k : Sources.liste(s)) a.put(new JSONObject().put("id", k.id).put("a", k.ad));
                return json(200, a);
            }
            case "/api/tus": {
                int kod = sayi(q.get("k"), -1);
                if (kod < 1 || kod > 300) return metin(400, "Geçersiz tuş");
                if ("1".equals(q.get("bekle"))) s.adb.tusBekle(kod);
                else s.adb.tus(kod, "1".equals(q.get("uzun")));
                return tamam();
            }
            case "/api/ac":
                return Apps.ac(s, String.valueOf(q.get("p"))) ? tamam() : metin(404, "Açılamadı");
            case "/api/kaynak": {
                Sources.Kaynak k = Sources.bul(s, q.get("id"));
                return k != null && Sources.ac(s, k) ? tamam() : metin(404, "Kaynak yok");
            }
            case "/api/yazi":
                s.adb.yazi(govde);
                return tamam();
            case "/api/uyku":
                s.uyku(Math.max(0, Math.min(600, sayi(q.get("m"), 0))));
                return json(200, new JSONObject().put("uyku", s.uykuKalan()).put("uykuSn", s.uykuKalanMs() / 1000));
            case "/api/kapat":
                s.adb.tus(223, false);
                return tamam();
            case "/api/pin":
                // Mevcut PIN'le dogrulanmis istekle yeni PIN belirlenir.
                return prefs.pinAyarla(q.get("yeni")) ? tamam() : metin(400, "PIN 4 haneli olmalı");
            default:
                return metin(404, "Bulunamadı");
        }
    }

    /**
     * 0: dogru, 401: yanlis, 429: cok fazla yanlis deneme. 5 yanlistan sonra dogru PIN'i daha once
     * girmemis telefonlar bekletilir; sure her yanlista ikiye katlanir (1 dakikadan 16 dakikaya).
     */
    private synchronized int pinDenetle(String istemci, String pin) {
        if (pin == null || pin.isEmpty()) return 401;
        boolean guvenli = guvenliler.contains(istemci);
        if (!guvenli && SystemClock.elapsedRealtime() < kilitBitis) return 429;
        if (prefs.pin().equals(pin)) {
            if (!guvenli) {
                guvenliler.add(istemci);
                yanlis = 0;
            }
            return 0;
        }
        guvenliler.remove(istemci);
        if (++yanlis >= 5) kilitBitis = SystemClock.elapsedRealtime() + (60000L << Math.min(4, yanlis - 5));
        return 401;
    }

    private byte[] ikon(String paket) {
        if (paket == null) return null;
        byte[] onbellek = ikonlar.get(paket);
        if (onbellek != null) return onbellek;
        try {
            Drawable d = s.getPackageManager().getApplicationIcon(paket);
            Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 96, 96);
            d.draw(new Canvas(b));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            b.recycle();
            byte[] png = o.toByteArray();
            ikonlar.put(paket, png);
            return png;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    // ---- Yanit yardimcilari ----

    private Yanit varlik(String ad, String tur) throws IOException {
        try (InputStream in = s.getAssets().open(ad)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] tampon = new byte[8192];
            int r;
            while ((r = in.read(tampon)) > 0) o.write(tampon, 0, r);
            // Sayfa, stil ve betik guncellemeleri hemen gorulsun diye onbelleklenmez.
            boolean onbellek = ad.endsWith(".png") || ad.endsWith(".ttf") || ad.endsWith(".bin");
            return new Yanit(200, tur, o.toByteArray(), onbellek);
        }
    }

    private static Yanit json(int kod, Object o) {
        return new Yanit(kod, "application/json; charset=utf-8", o.toString().getBytes(StandardCharsets.UTF_8), false);
    }

    private static Yanit tamam() {
        return new Yanit(200, "application/json; charset=utf-8", "{\"ok\":true}".getBytes(StandardCharsets.UTF_8), false);
    }

    private static Yanit metin(int kod, String m) {
        return json(kod, "{\"hata\":" + JSONObject.quote(m) + "}");
    }

    private static void yaz(OutputStream o, Yanit y) throws IOException {
        String durum = y.kod == 200 ? "OK" : y.kod == 401 ? "Unauthorized" : y.kod == 429 ? "Too Many Requests" : y.kod == 404 ? "Not Found" : "Bad Request";
        String baslik = "HTTP/1.1 " + y.kod + " " + durum + "\r\n"
                + "Content-Type: " + y.tur + "\r\n"
                + "Content-Length: " + y.veri.length + "\r\n"
                + "Cache-Control: " + (y.onbellek ? "max-age=86400" : "no-store") + "\r\n"
                + "Connection: close\r\n\r\n";
        o.write(baslik.getBytes(StandardCharsets.US_ASCII));
        o.write(y.veri);
        o.flush();
    }

    private static String satir(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0) {
            if (b == '\n') break;
            if (b != '\r') sb.append((char) b);
            if (sb.length() > 4096) throw new IOException("satir cok uzun");
        }
        return b < 0 && sb.length() == 0 ? null : sb.toString();
    }

    private static String coz(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static int sayi(String s, int varsayilan) {
        try {
            return s == null ? varsayilan : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return varsayilan;
        }
    }
}
