package com.korkmaz.tvlauncher;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Yuklu uygulamalari listeler ve acar. */
final class Apps {
    static final class Uygulama {
        String paket, ad;
        Drawable banner, ikon;
        boolean tv;
    }

    private Apps() {}

    /**
     * Once TV uygulamalari (afisli), sonra digerleri gelir. One alinanlar en basta durur.
     * gorsel=false ise afis ve ikon yuklenmez; telefon icin yalnizca isim lazim.
     */
    static List<Uygulama> yukle(Context c, Prefs prefs, Set<String> haric, boolean gorsel) {
        return yukle(c, prefs, haric, gorsel, false);
    }

    static List<Uygulama> yukle(Context c, Prefs prefs, Set<String> haric, boolean gorsel, boolean gizliDahil) {
        PackageManager pm = c.getPackageManager();
        Map<String, Uygulama> m = new LinkedHashMap<>();
        ekle(pm, m, Intent.CATEGORY_LEANBACK_LAUNCHER, true, haric, gorsel);
        ekle(pm, m, Intent.CATEGORY_LAUNCHER, false, haric, gorsel);

        Set<String> gizli = prefs.gizliler();
        List<Uygulama> l = new ArrayList<>();
        for (Uygulama u : m.values()) if (gizliDahil || !gizli.contains(u.paket)) l.add(u);

        final List<String> sira = prefs.sira();
        final Collator tr = Collator.getInstance(new Locale("tr", "TR"));
        Collections.sort(l, (a, b) -> {
            int ia = sira.indexOf(a.paket), ib = sira.indexOf(b.paket);
            if (ia >= 0 || ib >= 0) {
                if (ia < 0) return 1;
                if (ib < 0) return -1;
                return ia - ib;
            }
            if (a.tv != b.tv) return a.tv ? -1 : 1;
            return tr.compare(a.ad, b.ad);
        });
        return l;
    }

    private static void ekle(PackageManager pm, Map<String, Uygulama> m, String kategori,
                             boolean tv, Set<String> haric, boolean gorsel) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(kategori);
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            String paket = r.activityInfo.packageName;
            if (haric.contains(paket) || m.containsKey(paket)) continue;
            Uygulama u = new Uygulama();
            u.paket = paket;
            u.ad = r.loadLabel(pm).toString();
            u.tv = tv;
            if (gorsel) {
                if (tv) {
                    u.banner = r.activityInfo.loadBanner(pm);
                    if (u.banner == null) u.banner = r.activityInfo.applicationInfo.loadBanner(pm);
                }
                if (u.banner == null) u.ikon = r.loadIcon(pm);
            }
            m.put(paket, u);
        }
    }

    /** Son acilan uygulama; hic acilmadiysa, silindiyse, kapatildiysa ya da gizlendiyse null. */
    static ApplicationInfo sonAcilan(Context c, Prefs prefs) {
        String paket = prefs.sonAcilan();
        try {
            ApplicationInfo a = c.getPackageManager().getApplicationInfo(paket, 0);
            return a.enabled && !prefs.gizliler().contains(paket) ? a : null;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static boolean ac(Context c, String paket) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(paket);
        if (i == null) i = pm.getLaunchIntentForPackage(paket);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            new Prefs(c).sonAcilanAyarla(paket);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
