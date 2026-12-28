package com.korkmaz.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Besiktas'in kesinlesmis maclari. Liste uygulamayla gelir, repodaki maclar.json degisince
 * internetten yenilenir; yeni mac icin yeni surum gerekmez. Saatler Turkiye saatidir.
 */
final class Fikstur {
    private static final long BITIS = 3 * 3600000L;

    private static final class Liste {
        String guncel = "";
        final List<Mac> maclar = new ArrayList<>();
    }

    private static volatile Liste liste;

    private Fikstur() {}

    /** Elle girilen mac onceliklidir; yoksa listedeki siradaki mac, o da yoksa null. */
    static Mac goster(Context c, Prefs p) {
        Mac elle = p.elleMac();
        if (elle != null) return elle;
        List<Mac> l = kalan(c);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Henuz bitmemis maclar, yakindan uzaga. */
    static List<Mac> kalan(Context c) {
        List<Mac> l = new ArrayList<>();
        for (Mac m : yukle(c).maclar) if (System.currentTimeMillis() - m.zaman < BITIS) l.add(m);
        return l;
    }

    /** Arka planda cagrilir; liste degistiyse true. Bozuk ya da daha eski liste yok sayilir. */
    static boolean yenile(Context c) throws IOException, JSONException, ParseException {
        byte[] veri = Guncelleme.indir(BuildConfig.FIKSTUR_ADRESI);
        String yeni = new String(veri, StandardCharsets.UTF_8);
        Liste l = coz(yeni);
        if (l.guncel.compareTo(yukle(c).guncel) < 0 || imza(l).equals(imza(yukle(c)))) return false;
        File gecici = new File(c.getFilesDir(), "maclar.tmp");
        try (OutputStream o = new FileOutputStream(gecici)) {
            o.write(veri);
        }
        if (!gecici.renameTo(dosya(c))) return false;
        liste = l;
        return true;
    }

    private static File dosya(Context c) {
        return new File(c.getFilesDir(), "maclar.json");
    }

    /** Indirilen ile uygulamayla gelenden daha guncel olani. */
    private static synchronized Liste yukle(Context c) {
        if (liste != null) return liste;
        Liste gomulu = new Liste(), inen = new Liste();
        try (InputStream in = c.getAssets().open("maclar.json")) {
            gomulu = coz(oku(in));
        } catch (IOException | JSONException | ParseException ignored) {
        }
        if (dosya(c).exists()) try (InputStream in = new FileInputStream(dosya(c))) {
            inen = coz(oku(in));
        } catch (IOException | JSONException | ParseException ignored) {
        }
        liste = inen.guncel.compareTo(gomulu.guncel) >= 0 ? inen : gomulu;
        return liste;
    }

    private static Liste coz(String s) throws JSONException, ParseException {
        JSONObject j = new JSONObject(s);
        Liste l = new Liste();
        l.guncel = j.getString("guncel");
        JSONArray a = j.getJSONArray("maclar");
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm Z", Locale.US);
        f.setLenient(false);
        for (int i = 0; i < a.length(); i++) {
            JSONObject m = a.getJSONObject(i);
            l.maclar.add(new Mac(Mac.temizle(m.getString("rakip")), f.parse(m.getString("zaman") + " +0300").getTime(),
                    m.getBoolean("ev"), Mac.temizle(m.optString("tur"))));
        }
        l.maclar.sort((x, y) -> Long.compare(x.zaman, y.zaman));
        return l;
    }

    private static String imza(Liste l) {
        StringBuilder sb = new StringBuilder(l.guncel);
        for (Mac m : l.maclar) sb.append('|').append(m.baslik()).append(m.zaman).append(m.tur);
        return sb.toString();
    }

    private static String oku(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] t = new byte[4096];
        int r;
        while ((r = in.read(t)) > 0) o.write(t, 0, r);
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }
}
