package com.korkmaz.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Kalici ayarlar: telefon PIN'i, gizlenen uygulamalar ve one alinan uygulamalarin sirasi. */
final class Prefs {
    private final SharedPreferences sp;

    /** Ilk acilista one alinan uygulamalar (yuklu olanlar). */
    private static final String VARSAYILAN_SIRA = "com.google.android.youtube.tv,com.netflix.ninja";

    Prefs(Context c) {
        sp = c.getSharedPreferences("ayarlar", Context.MODE_PRIVATE);
        if (!sp.getBoolean("hazirlandi", false)) {
            // PIN her kurulumda rastgele: sabit PIN, agdaki herkese TV'yi actirirdi.
            sp.edit().putString("pin", String.format(Locale.US, "%04d", new SecureRandom().nextInt(10000)))
                    .putString("sira", VARSAYILAN_SIRA).putBoolean("hazirlandi", true).commit();
        }
    }

    String pin() {
        return sp.getString("pin", "");
    }

    /** Kullanicinin sectigi 4 haneli PIN'i kaydeder; gecersizse false doner. */
    boolean pinAyarla(String p) {
        if (p == null || !p.matches("\\d{4}")) return false;
        sp.edit().putString("pin", p).apply();
        return true;
    }

    /** Tema TV ile telefon arasinda ortaktir; ikisi de buradan okur. */
    String tema() {
        return sp.getString("tema", Ui.TEMALAR[0].ad);
    }

    void temaAyarla(String ad) {
        sp.edit().putString("tema", ad).apply();
    }

    /** Uyku zamanlayicisinin bitis ani (duvar saati, ms); 0 ise kapali. */
    long uykuBitis() {
        return sp.getLong("uykuBitis", 0);
    }

    void uykuBitisAyarla(long ms) {
        sp.edit().putLong("uykuBitis", ms).apply();
    }

    /** Ana ekrandan ya da telefondan son acilan uygulama; yoksa bos. */
    String sonAcilan() {
        return sp.getString("sonAcilan", "");
    }

    void sonAcilanAyarla(String paket) {
        sp.edit().putString("sonAcilan", paket).apply();
    }

    /** Canli TV, HDMI ve AV kartlari; istenmedikce gosterilmez. */
    boolean kaynaklarAcik() {
        return sp.getBoolean("kaynaklar", false);
    }

    void kaynaklarAyarla(boolean acik) {
        sp.edit().putBoolean("kaynaklar", acik).apply();
    }

    Set<String> gizliler() {
        return new HashSet<>(sp.getStringSet("gizli", Collections.<String>emptySet()));
    }

    void gizle(String paket, boolean gizli) {
        Set<String> s = gizliler();
        if (gizli) s.add(paket); else s.remove(paket);
        sp.edit().putStringSet("gizli", s).apply();
    }

    /** Kaldirilan yerlesik uygulamalar, "paket|ad" bicimiyle; geri getirme listesi buradan kurulur. */
    Set<String> kaldirilanlar() {
        return new HashSet<>(sp.getStringSet("kaldirilan", Collections.<String>emptySet()));
    }

    void kaldirildi(String paket, String ad) {
        Set<String> s = kaldirilanlar();
        s.add(paket + "|" + ad);
        sp.edit().putStringSet("kaldirilan", s).apply();
    }

    void geriGeldi(String paket) {
        Set<String> s = kaldirilanlar();
        s.removeIf(x -> x.startsWith(paket + "|"));
        sp.edit().putStringSet("kaldirilan", s).apply();
    }

    /** Elle girilen mac; girilmemisse ya da mac coktan gectiyse null. */
    Mac elleMac() {
        String r = sp.getString("macRakip", "");
        if (r.isEmpty()) return null;
        Mac m = new Mac(r, sp.getLong("macZaman", 0), true, "");
        return m.gecti() ? null : m;
    }

    /** Bos rakip karti kaldirir. */
    void macAyarla(String rakip, long zaman) {
        sp.edit().putString("macRakip", rakip).putLong("macZaman", zaman).apply();
    }

    /** Ekran koruyucunun kac dakika sonra baslayacagi; 0 ise kapali. */
    int slaytDakika() {
        return sp.getInt("slayt", 3);
    }

    void slaytAyarla(int dakika) {
        sp.edit().putInt("slayt", dakika).apply();
    }

    List<String> favoriler() {
        String s = sp.getString("favori", "");
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    private void favoriYaz(List<String> l) {
        sp.edit().putString("favori", TextUtils.join(",", l)).apply();
    }

    void favori(String paket, boolean ekle) {
        List<String> l = favoriler();
        l.remove(paket);
        if (ekle) l.add(paket);
        favoriYaz(l);
    }

    /** Iki favorinin yerini degistirir (saga/sola tasima). */
    void favoriDegistir(String a, String b) {
        List<String> l = favoriler();
        int ia = l.indexOf(a), ib = l.indexOf(b);
        if (ia < 0 || ib < 0) return;
        Collections.swap(l, ia, ib);
        favoriYaz(l);
    }

    List<String> sira() {
        String s = sp.getString("sira", "");
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    void basaTasi(String paket) {
        List<String> l = sira();
        l.remove(paket);
        l.add(0, paket);
        sp.edit().putString("sira", TextUtils.join(",", l)).apply();
    }
}
