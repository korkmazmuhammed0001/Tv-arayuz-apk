package com.korkmaz.tvlauncher;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Mac gunu karti: rakip, mac saati ve geri sayim. zaman 0 ise tarih henuz belli degildir. */
final class Mac {
    private static final Locale TR = new Locale("tr", "TR");
    private static final long SAAT = 3600000L;
    /** Tarih girilip saat bos birakilirsa. */
    private static final String VARSAYILAN_SAAT = "20:00";

    final String rakip;
    final long zaman;
    final boolean ev;
    /** Orn. Süper Lig; elle girilen macta bostur. */
    final String tur;

    Mac(String rakip, long zaman, boolean ev, String tur) {
        this.rakip = rakip;
        this.zaman = zaman;
        this.ev = ev;
        this.tur = tur;
    }

    /** Rakip adini tek satira indirir, uzunsa kisaltir. */
    static String temizle(String rakip) {
        String r = rakip == null ? "" : rakip.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return r.length() > 30 ? r.substring(0, 30).trim() : r;
    }

    /** Bos tarih 0 verir; anlasilmayan tarih ya da saat -1 verir. */
    static long coz(String tarih, String saat, String tarihBicimi) {
        String t = tarih == null ? "" : tarih.trim(), s = saat == null ? "" : saat.trim();
        if (t.isEmpty()) return 0;
        if (s.isEmpty()) s = VARSAYILAN_SAAT;
        SimpleDateFormat f = new SimpleDateFormat(tarihBicimi + " HH:mm", Locale.US);
        f.setLenient(false);
        try {
            Date d = f.parse(t + " " + s);
            return d == null || d.getTime() <= 0 ? -1 : d.getTime();
        } catch (ParseException e) {
            return -1;
        }
    }

    String yaz(String bicim) {
        return zaman == 0 ? "" : new SimpleDateFormat(bicim, TR).format(new Date(zaman));
    }

    String baslik() {
        String r = rakip.toUpperCase(TR);
        return ev ? "BEŞİKTAŞ - " + r : r + " - BEŞİKTAŞ";
    }

    String zamanYazi() {
        return zaman == 0 ? "Tarih belli değil" : yaz("d MMMM EEEE, HH:mm");
    }

    String ayrinti() {
        String t = zamanYazi();
        return tur.isEmpty() ? t : t + "  ·  " + tur;
    }

    /** Mactan yarim gun sonra kart kendiliginden kalkar. */
    boolean gecti() {
        return zaman != 0 && System.currentTimeMillis() - zaman > 12 * SAAT;
    }

    String geriSayim() {
        if (zaman == 0) return "Yakında";
        long fark = zaman - System.currentTimeMillis();
        if (fark <= -2 * SAAT) return "Maç bitti";
        if (fark <= 0) return "Maç başladı";
        long dk = (fark + 59999) / 60000, gun = dk / 1440, sa = dk % 1440 / 60;
        if (gun > 0) return gun + " gün " + sa + " saat kaldı";
        if (sa > 0) return sa + " saat " + dk % 60 + " dk kaldı";
        return dk + " dk kaldı";
    }
}
