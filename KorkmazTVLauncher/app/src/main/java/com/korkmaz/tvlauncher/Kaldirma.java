package com.korkmaz.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Netflix, Prime Video gibi yerlesik (sistem) uygulamalari kapatir ve geri acar.
 *
 * Kapatma, Android ayarlarindaki "Devre disi birak" ile ayni istir: uygulama calismaz ve gorunmez
 * ama yerinde durur. 2.3'e kadar uygulamalar kullanicidan siliniyordu; TV'lerde sorun cikarma
 * ihtimaline karsi birakildi. Eskiden silinenler de buradan geri getirilir.
 */
final class Kaldirma {
    static final int ACILDI = 1, KAPATILDI = 2, IZIN_YOK = 3, OLMADI = 4;

    /** Kapatilirsa TV'yi kullanilamaz hale getirebilecek paketler. */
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

    /** Ana ekranlar, klavyeler, ayarlar ve Play hizmetleri kapatilamaz. */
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

    /** Arka planda cagrilir. */
    static int kapat(Context c, Adb adb, String paket) {
        if (!gecerli(paket) || korunuyor(c, paket)) return OLMADI;
        if (adb.calistirBekle("pm disable-user --user 0 " + paket, 20000) == null) return IZIN_YOK;
        // Komut ciktisina degil gercek duruma bakilir; ciktilar markadan markaya degisiyor.
        return acikMi(c, paket) ? OLMADI : KAPATILDI;
    }

    /** Arka planda cagrilir. */
    static int geriGetir(Context c, Adb adb, String paket) {
        if (!gecerli(paket)) return OLMADI;
        if (adb.calistirBekle("cmd package install-existing --user 0 " + paket, 60000) == null) return IZIN_YOK;
        adb.calistirBekle("pm enable --user 0 " + paket, 20000);
        return acikMi(c, paket) ? ACILDI : OLMADI;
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
