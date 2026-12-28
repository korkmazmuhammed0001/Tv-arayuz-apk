package com.korkmaz.tvlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Android'in kurulum oturumundan gelen sonucu isler; onay gerekiyorsa onay ekranini acar. */
public class GuncellemeAlici extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        int durum = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (durum == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent onay = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (onay != null) {
                onay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(onay);
            }
        } else if (durum != PackageInstaller.STATUS_SUCCESS) {
            String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(c, "Güncelleme kurulamadı" + (m == null ? "" : ": " + m), Toast.LENGTH_LONG).show();
        }
    }
}
