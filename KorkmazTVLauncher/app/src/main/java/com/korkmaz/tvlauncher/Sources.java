package com.korkmaz.tvlauncher;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * TV kaynaklari (Uydu/anten, HDMI, AV).
 *
 * Whale OS'ta gecisi Whale'in Canli TV uygulamasi yapar: HDMI/AV icin SETUP_INPUTS + giris
 * kimligi, uydu icin kendi "izle" eylemi. Ikisi de Onvo TV'de denenip dogrulandi.
 *
 * Whale'in Canli TV uygulamasi yoksa (Xiaomi, TCL, Sony gibi baska Android TV'ler) Android'in
 * standart yolu denenir: HDMI/AV icin dogrudan giris (passthrough) adresi, anten/uydu icin
 * TV'nin kendi Canli TV uygulamasi. Bu yol baska marka bir TV'de henuz denenmedi.
 */
final class Sources {
    static final String CANLI_TV = "com.zeasn.livetv";
    private static final String UYDU = "uydu", CANLI = "canli";

    static final class Kaynak {
        final String id, ad;
        final boolean yayin;
        /** true: Android'in standart yolu; false: Whale'in Canli TV komutlari. */
        final boolean standart;

        Kaynak(String id, String ad, boolean yayin, boolean standart) {
            this.id = id;
            this.ad = ad;
            this.yayin = yayin;
            this.standart = standart;
        }
    }

    /** TV giris listesi okunamazsa kullanilan, Onvo Whale TV'de gorulen kimlikler. */
    private static final String[][] WHALE_VARSAYILAN = {
            {"com.droidlogic.tvinput/.services.Hdmi1InputService/HW5", "HDMI 1"},
            {"com.droidlogic.tvinput/.services.Hdmi2InputService/HW6", "HDMI 2"},
            {"com.droidlogic.tvinput/.services.Hdmi3InputService/HW7", "HDMI 3"},
            {"com.droidlogic.tvinput/.services.AV1InputService/HW1", "AV"},
    };

    private Sources() {}

    static boolean whaleCanliTv(Context c) {
        try {
            c.getPackageManager().getPackageInfo(CANLI_TV, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static List<Kaynak> liste(Context c) {
        if (!new Prefs(c).kaynaklarAcik()) return new ArrayList<>();
        boolean whale = whaleCanliTv(c);
        String anten = null;
        List<Kaynak> harici = new ArrayList<>();
        TvInputManager tim = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
        if (tim != null) {
            try {
                for (TvInputInfo t : tim.getTvInputList()) {
                    int tur = t.getType();
                    if (tur == TvInputInfo.TYPE_TUNER) {
                        // Play Filmler gibi uygulamalar da kendini yayin girisi diye tanitir; onlar atlanir.
                        if (anten == null && donanim(t.getId())) anten = t.getId();
                    } else if (tur != TvInputInfo.TYPE_OTHER) {
                        harici.add(new Kaynak(t.getId(), isim(c, t), false, !whale));
                    }
                }
            } catch (RuntimeException ignored) {
                harici.clear();
                anten = null;
            }
        }
        if (harici.isEmpty() && whale) {
            for (String[] v : WHALE_VARSAYILAN) harici.add(new Kaynak(v[0], v[1], false, false));
        }
        // HDMI'lar numara sirasiyla, AV en sonda.
        Collections.sort(harici, (a, b) -> {
            boolean ha = a.ad.startsWith("HDMI"), hb = b.ad.startsWith("HDMI");
            if (ha != hb) return ha ? -1 : 1;
            return a.ad.compareTo(b.ad);
        });
        List<Kaynak> l = new ArrayList<>();
        if (whale) l.add(new Kaynak(UYDU, "Uydu", true, false));
        else if (anten != null) l.add(new Kaynak(anten, "Canlı TV", true, true)); // hepsi ayni uygulamayi acar
        else if (!harici.isEmpty() && canliTvPaketi(c) != null) l.add(new Kaynak(CANLI, "Canlı TV", true, true));
        l.addAll(harici);
        return l;
    }

    private static String isim(Context c, TvInputInfo t) {
        CharSequence s = t.loadLabel(c);
        String ad = s == null ? "" : s.toString().trim();
        ad = ad.replaceAll("(?i)^hdmi\\s*(\\d)$", "HDMI $1");
        if (ad.equalsIgnoreCase("AV1")) ad = "AV";
        if (ad.isEmpty()) ad = t.getType() == TvInputInfo.TYPE_HDMI ? "HDMI" : "AV";
        return ad;
    }

    /** Android, TV'nin gercek girislerine "paket/.Servis/HW5" bicimli kimlik verir; uygulamalarinkinde HW yoktur. */
    static boolean donanim(String id) {
        return id != null && id.matches(".+/HW\\d+");
    }

    static Kaynak bul(Context c, String id) {
        if (id == null) return null;
        for (Kaynak k : liste(c)) if (k.id.equals(id)) return k;
        return null;
    }

    static boolean ac(Context c, Kaynak k) {
        return k.standart ? standartAc(c, k) : whaleAc(c, k);
    }

    private static boolean whaleAc(Context c, Kaynak k) {
        Intent i;
        if (k.yayin) {
            i = new Intent("action.dvb.satellite.watch");
        } else {
            i = new Intent("android.media.tv.action.SETUP_INPUTS");
            i.putExtra("android.media.tv.extra.INPUT_ID", k.id);
        }
        i.setPackage(CANLI_TV);
        // Canli TV acikken yeni istegi yok sayiyor; gorevini sifirdan baslatinca isliyor.
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return baslat(c, i);
    }

    /** Android TV'nin standart yolu; Google'in Canli TV uygulamasi ve turevleri bunu isler. */
    private static boolean standartAc(Context c, Kaynak k) {
        if (!k.yayin) {
            Intent i = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(k.id));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (baslat(c, i)) return true;
        }
        // Anten/uydu ya da passthrough'u islemeyen TV: TV'nin Canli TV uygulamasini ac.
        String paket = canliTvPaketi(c);
        if (paket == null) return false;
        Intent i = c.getPackageManager().getLeanbackLaunchIntentForPackage(paket);
        if (i == null) i = c.getPackageManager().getLaunchIntentForPackage(paket);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return baslat(c, i);
    }

    /** Dogrudan giris adresini isleyen uygulama, yani TV'nin Canli TV uygulamasi. */
    private static String canliTvPaketi(Context c) {
        Intent i = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput("x/.y/z"));
        ResolveInfo r = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        if (r == null || r.activityInfo == null || "android".equals(r.activityInfo.packageName)) return null;
        return r.activityInfo.packageName;
    }

    private static boolean baslat(Context c, Intent i) {
        try {
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
