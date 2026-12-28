package com.korkmaz.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Netflix, Prime Video gibi yerlesik (sistem) uygulamalari kaldirir ve geri getirir.
 *
 * Android bunlari normal yoldan sildirmez; TV'nin kendi ADB servisi uzerinden su sira izlenir:
 * 1. Sonradan inen guncellemeler silinir (asil bosalan yer budur).
 * 2. Uygulama bu kullanici icin kaldirilir, verileri de silinir.
 * 3. TV buna izin vermezse uygulama kapatilir (devre disi).
 * Fabrika kopyasi TV'nin salt okunur bolumunde kalir; o yer geri kazanilamaz ama uygulama da
 * bu sayede internetsiz geri getirilebilir.
 */
final class Kaldirma {
    static final int KALDIRILDI = 1, KAPATILDI = 2, IZIN_YOK = 3, OLMADI = 4;

    /** Kaldirilirsa TV'yi kullanilamaz hale getirebilecek paketler. */
    private static final Set<String> KORUNAN = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", "com.android.tv.settings",
            "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.google.android.webview", "com.android.webview",
            "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher",
            "com.google.android.tungsten.setupwraith",
            "com.mitv.tvhome.atv", // Xiaomi'nin ana ekrani
            Sources.CANLI_TV));

    private Kaldirma() {}

    static boolean sistemMi(Context c, String paket) {
        ApplicationInfo a = bilgi(c, paket);
        return a != null && (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
    }

    /** Ana ekranlar, klavyeler, ayarlar ve Play hizmetleri silinemez. */
    static boolean korunuyor(Context c, String paket) {
        if (KORUNAN.contains(paket) || paket.equals(c.getPackageName())) return true;
        Intent ana = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(ana, 0)) {
            if (paket.equals(r.activityInfo.packageName)) return true;
        }
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(android.provider.Settings.ACTION_SETTINGS), 0)) {
            if (paket.equals(r.activityInfo.packageName)) return true;
        }
        InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) for (InputMethodInfo i : imm.getInputMethodList()) if (paket.equals(i.getPackageName())) return true;
        return false;
    }

    /** Sonradan inen guncellemenin APK boyutu; guncelleme yoksa 0. Uygulama verisi buna dahil degildir. */
    static long guncellemeBoyutu(Context c, String paket) {
        ApplicationInfo a = bilgi(c, paket);
        if (a == null || (a.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) return 0;
        long t = new File(a.sourceDir).length();
        if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) t += new File(s).length();
        return t;
    }

    /** Arka planda cagrilir. */
    static int kaldir(Context c, Adb adb, String paket) {
        if (!gecerli(paket) || korunuyor(c, paket)) return OLMADI;
        if (adb.calistirBekle("pm uninstall-system-updates " + paket, 60000) == null) return IZIN_YOK;
        adb.calistirBekle("pm uninstall --user 0 " + paket, 60000);
        // Komut ciktisina degil gercek duruma bakilir; ciktilar markadan markaya degisiyor.
        if (bilgi(c, paket) == null) return KALDIRILDI;
        adb.calistirBekle("pm disable-user --user 0 " + paket, 20000);
        return acikMi(c, paket) ? OLMADI : KAPATILDI;
    }

    /** Arka planda cagrilir. */
    static int geriGetir(Context c, Adb adb, String paket) {
        if (!gecerli(paket)) return OLMADI;
        if (adb.calistirBekle("cmd package install-existing --user 0 " + paket, 60000) == null) return IZIN_YOK;
        adb.calistirBekle("pm enable --user 0 " + paket, 20000);
        return acikMi(c, paket) ? KALDIRILDI : OLMADI;
    }

    private static boolean acikMi(Context c, String paket) {
        ApplicationInfo a = bilgi(c, paket);
        return a != null && a.enabled;
    }

    private static ApplicationInfo bilgi(Context c, String paket) {
        try {
            return c.getPackageManager().getApplicationInfo(paket, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Paket adi kabuk komutuna girdigi icin denetlenir. */
    private static boolean gecerli(String paket) {
        return paket != null && paket.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+");
    }
}
