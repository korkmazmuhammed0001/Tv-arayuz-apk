package com.korkmaz.tvlauncher;

import android.content.Context;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/**
 * Telefondaki dokunmatik alani TV'ye gercek bir USB fare gibi tanitir (Linux /dev/uhid).
 * Imleci Android'in kendisi cizer; bu yuzden tarayici dahil her uygulamada calisir.
 * Aygit yalnizca kullanilirken acik kalir, bosta kapanir.
 */
final class Fare {
    static final String KAPALI = "kapali", HAZIR = "hazir", YOK = "yok";

    private static final int PAKET = 512; // dd blok boyu: her yazma tam bir uhid olayi olmali
    private static final long BOSTA_KAPAT = 3 * 60 * 1000L;
    private static final int AZAMI_BEKLEYEN = 64;

    /** HID rapor tanimi: 3 dugme, X, Y ve tekerlek (hepsi goreli, 1 bayt). */
    private static final int[] TANIM = {
            0x05, 0x01, 0x09, 0x02, 0xa1, 0x01, 0x09, 0x01, 0xa1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7f, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
            0xc0, 0xc0};

    private static final class Olay {
        final int dugme;
        int x, y, teker;

        Olay(int dugme) {
            this.dugme = dugme;
        }
    }

    volatile String durum = KAPALI;

    private final Adb adb, komut;
    private final Imlec imlec;
    private final ArrayDeque<Olay> kuyruk = new ArrayDeque<>();
    private int dugme;
    private boolean ac, kapandi;
    private Thread is;

    Fare(Context c, Adb komut) {
        this.komut = komut;
        imlec = new Imlec(c);
        adb = new Adb(c); // tuslardan ayri baglanti: uzun suren bir komut fareyi bekletmesin
    }

    String adbDurumu() {
        return adb.durum;
    }

    /** Telefon fare modunu acinca cagrilir; aygit ilk harekete hazir olsun. */
    synchronized void hazirla() {
        if (kapandi) return;
        ac = true;
        if (is == null) {
            is = new Thread(this::calis, "fare");
            is.setDaemon(true);
            is.start();
        }
        notifyAll();
    }

    synchronized void hareket(int x, int y, int teker) {
        Olay o = kuyruk.peekLast();
        // Islenmemis hareketler birlesir: TV yavaslasa da imlec geriden gelmez.
        if (o == null || o.dugme != dugme) o = ekle();
        o.x += x;
        o.y += y;
        o.teker += teker;
        hazirla();
    }

    synchronized void dugme(int d) {
        if (d == dugme) return;
        dugme = d;
        ekle();
        hazirla();
    }

    private Olay ekle() {
        Olay o = new Olay(dugme);
        if (kuyruk.size() >= AZAMI_BEKLEYEN) kuyruk.removeFirst();
        kuyruk.addLast(o);
        return o;
    }

    synchronized void kapat() {
        kapandi = true;
        notifyAll();
        adb.kapat();
    }

    private Olay sonraki() throws InterruptedException {
        // Hareket durduktan az sonra imlec rengi bir kez daha uygulanir: uygulama son anda degistirmis olabilir.
        Olay o = bekle(150);
        if (o != null) return o;
        imlec.uygula(true);
        return bekle(BOSTA_KAPAT);
    }

    private synchronized Olay bekle(long ms) throws InterruptedException {
        long son = SystemClock.elapsedRealtime() + ms;
        while (kuyruk.isEmpty() && !kapandi) {
            long kalan = son - SystemClock.elapsedRealtime();
            if (kalan <= 0) return null;
            wait(kalan);
        }
        return kapandi ? null : kuyruk.pollFirst();
    }

    private void calis() {
        while (true) {
            synchronized (this) {
                while (!ac && !kapandi) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (kapandi) return;
                ac = false;
            }
            try {
                adb.akisAc("exec:dd bs=" + PAKET + " of=/dev/uhid 2>/dev/null");
                adb.akisYaz(olustur());
                SystemClock.sleep(600); // Android yeni aygiti tanisin; o arada gelenler birikir
                adb.akisYaz(rapor(0, 0, 0, 0)); // yazma izni yoksa akis burada kapanmis olur
                durum = HAZIR;
                imlec.hazirla(komut);
                Olay o;
                while ((o = sonraki()) != null) {
                    do {
                        int x = sinir(o.x), y = sinir(o.y), t = sinir(o.teker);
                        adb.akisYaz(rapor(o.dugme, x, y, t));
                        o.x -= x;
                        o.y -= y;
                        o.teker -= t;
                    } while (o.x != 0 || o.y != 0 || o.teker != 0);
                    imlec.uygula(false);
                }
                durum = KAPALI;
            } catch (Exception e) {
                durum = YOK;
                synchronized (this) {
                    kuyruk.clear();
                    dugme = 0;
                }
            }
            adb.akisKapat(); // baglanti kapaninca dd biter, sanal fare de kaldirilir
            if (YOK.equals(durum)) SystemClock.sleep(3000); // desteklenmeyen TV'de surekli denemesin
        }
    }

    private static int sinir(int v) {
        return Math.max(-127, Math.min(127, v));
    }

    /** struct uhid_event, UHID_CREATE2 */
    private static byte[] olustur() {
        ByteBuffer b = ByteBuffer.allocate(PAKET).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(11);
        b.put("KORKMAZ TV Fare".getBytes(StandardCharsets.US_ASCII));
        b.position(4 + 128 + 64 + 64);
        b.putShort((short) TANIM.length).putShort((short) 0x06); // BUS_VIRTUAL
        b.putInt(0x1d6b).putInt(0x0104).putInt(1).putInt(0);
        for (int v : TANIM) b.put((byte) v);
        return b.array();
    }

    /** struct uhid_event, UHID_INPUT2 */
    private static byte[] rapor(int dugme, int x, int y, int teker) {
        ByteBuffer b = ByteBuffer.allocate(PAKET).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(12).putShort((short) 4);
        b.put((byte) dugme).put((byte) x).put((byte) y).put((byte) teker);
        return b.array();
    }
}
