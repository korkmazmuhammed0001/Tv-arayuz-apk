package com.korkmaz.tvlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * TV acilista ana ekran yerine dogrudan Canli TV'ye gecebiliyor; telefon kumandasi
 * ana ekran hic acilmasa da calissin diye servis burada baslatilir.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            RemoteService.baslat(c);
        }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            // Guncelleme ana ekrandaki karttan baslatilir; bitince arkadaki son uygulama yerine
            // yine ana ekran acilsin. (Arka plandan baslatma izni ust katman izniyle verildi.)
            Intent ana = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                c.startActivity(ana);
            } catch (RuntimeException ignored) {
            }
        }
    }
}
