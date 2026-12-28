package com.korkmaz.tvlauncher;

import android.graphics.Bitmap;
import android.graphics.Color;

import io.nayuki.qrcodegen.QrCode;

/** Metni QR koda cevirir (Nayuki QR kutuphanesi, MIT). Zemin hep beyaz: koyu temada da okunur. */
final class Qr {
    private static final int KENAR = 2; // QR cevresindeki bos alan, modul cinsinden

    private Qr() {}

    static Bitmap bitmap(String metin, int boyutPx) {
        QrCode qr = QrCode.encodeText(metin, QrCode.Ecc.MEDIUM);
        int moduller = qr.size + KENAR * 2;
        int olcek = Math.max(1, boyutPx / moduller);
        int kenar = moduller * olcek;
        int[] pikseller = new int[kenar * kenar];
        for (int y = 0; y < kenar; y++) {
            for (int x = 0; x < kenar; x++) {
                int mx = x / olcek - KENAR, my = y / olcek - KENAR;
                boolean koyu = mx >= 0 && my >= 0 && mx < qr.size && my < qr.size && qr.getModule(mx, my);
                pikseller[y * kenar + x] = koyu ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pikseller, kenar, kenar, Bitmap.Config.ARGB_8888);
    }
}
