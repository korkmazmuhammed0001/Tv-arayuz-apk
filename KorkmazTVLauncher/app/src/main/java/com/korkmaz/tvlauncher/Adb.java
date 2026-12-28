/*
 * TV'nin kendi ADB servisine (127.0.0.1:5555) baglanip tus komutu gonderen istemci.
 * Normal bir uygulama baska uygulamalara tus gonderemedigi icin bu yol kullaniliyor.
 *
 * ADB mesaj bicimi, kimlik dogrulama akisi ve acik anahtar donusumu
 * cgutman/AdbLib (BSD-3-Clause, Copyright (c) 2013 Cameron Gutman) kodundan
 * sadelestirilerek uyarlandi. Lisans metni: LICENSE-AdbLib.txt
 */
package com.korkmaz.tvlauncher;

import android.content.Context;
import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;

final class Adb {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f,
            OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257;
    private static final int AUTH_TOKEN = 1, AUTH_IMZA = 2, AUTH_ACIK_ANAHTAR = 3;
    private static final int ANAHTAR_KELIME = 2048 / 32;

    /**
     * SHA1 imzasi icin PKCS#1 v1.5 dolgusu (AdbLib'den): 00 01, 218 adet FF, ardindan
     * 00 ve SHA1 DigestInfo basligi. 256 baytlik anahtardan 20 baytlik ozet cikinca 236 bayt.
     */
    private static final byte[] DOLGU = new byte[236];

    static {
        DOLGU[0] = 0x00;
        DOLGU[1] = 0x01;
        for (int i = 2; i < 220; i++) DOLGU[i] = (byte) 0xff;
        int[] kuyruk = {0x00, 0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a,
                0x05, 0x00, 0x04, 0x14};
        for (int i = 0; i < kuyruk.length; i++) DOLGU[220 + i] = (byte) kuyruk[i];
    }

    static final String HAZIR = "hazir", BAGLANIYOR = "baglaniyor", ONAY = "onay-bekliyor",
            KAPALI = "kapali", ADB_YOK = "adb-yok";

    volatile String durum = KAPALI;

    private final Context c;
    private KeyPair anahtar;
    private Socket soket;
    private InputStream gir;
    private OutputStream cik;
    private int sonId;

    /** Tek is parcacigi: soket islemleri hep sirayla yapilir. Kuyruk dolarsa en eski tus atilir. */
    private final ThreadPoolExecutor is = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<Runnable>(16), new ThreadPoolExecutor.DiscardOldestPolicy());

    Adb(Context c) {
        this.c = c.getApplicationContext();
    }

    String durumMetni() {
        switch (durum) {
            case HAZIR: return "hazır";
            case BAGLANIYOR: return "bağlanıyor";
            case ONAY: return "TV ekranında onay bekleniyor";
            case ADB_YOK: return "TV'de ağ hata ayıklaması (ADB) kapalı";
            default: return "henüz bağlanmadı";
        }
    }

    void tus(int kod, boolean uzun) {
        calistir("input keyevent " + (uzun ? "--longpress " : "") + kod);
    }

    /** Basili tutma icin: tus islenene kadar bekler. Boylece tuslar birikip parmak kalkinca akmaz. */
    void tusBekle(int kod) {
        Future<?> f = is.submit(() -> dene("input keyevent " + kod, 8000));
        try {
            f.get(3, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    /** Ekrandaki yazi alanina metin yazar. input komutu yalnizca ASCII kabul ediyor. */
    void yazi(String metin) {
        String s = metin.replace('ç', 'c').replace('Ç', 'C').replace('ğ', 'g').replace('Ğ', 'G')
                .replace('ı', 'i').replace('İ', 'I').replace('ö', 'o').replace('Ö', 'O')
                .replace('ş', 's').replace('Ş', 'S').replace('ü', 'u').replace('Ü', 'U');
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch == ' ') sb.append("%s");
            else if (ch == '\'') sb.append("'\\''");
            else if (ch >= 33 && ch < 127 && ch != '%') sb.append(ch);
            if (sb.length() > 400) break;
        }
        if (sb.length() > 0) calistir("input text '" + sb + "'");
    }

    void calistir(final String komut) {
        is.execute(() -> dene(komut, 8000));
    }

    /** Komutu calistirip ciktisini bekler; basarisizlik ya da zaman asiminda null doner. */
    String calistirBekle(final String komut, final int zamanAsimiMs) {
        Future<String> f = is.submit(() -> dene(komut, zamanAsimiMs));
        try {
            return f.get(zamanAsimiMs + 65000L, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    private String dene(String komut, int zamanAsimiMs) {
        for (int deneme = 0; deneme < 2; deneme++) {
            try {
                return yurut(komut, zamanAsimiMs);
            } catch (ConnectException e) {
                kapatSessiz();
                durum = ADB_YOK;
                return null;
            } catch (Exception e) {
                kapatSessiz();
            }
        }
        return null;
    }

    void kapat() {
        is.shutdownNow();
        kapatSessiz();
    }

    // ---- Protokol ----

    private String yurut(String komut, int zamanAsimiMs) throws Exception {
        baglan();
        int id = ++sonId;
        gonder(OPEN, id, 0, ("shell:" + komut + "\0").getBytes(StandardCharsets.UTF_8));
        soket.setSoTimeout(zamanAsimiMs);
        StringBuilder cikti = new StringBuilder();
        int[] b = new int[6];
        while (true) {
            byte[] veri = oku(b);
            if (b[2] != id) continue;
            if (b[0] == WRTE) {
                if (cikti.length() < 8192) cikti.append(new String(veri, StandardCharsets.UTF_8));
                gonder(OKAY, id, b[1], null);
            } else if (b[0] == CLSE) {
                return cikti.toString();
            }
        }
    }

    // ---- Surekli akis (sanal fare). Yalnizca bu is icin ayrilmis Adb nesnesinde ve tek is parcaciginda kullanilir. ----

    private int akisId, akisUzak;

    void akisAc(String hizmet) throws Exception {
        try {
            baglan();
        } catch (ConnectException e) {
            kapatSessiz();
            durum = ADB_YOK;
            throw e;
        }
        akisId = ++sonId;
        gonder(OPEN, akisId, 0, (hizmet + "\0").getBytes(StandardCharsets.UTF_8));
        soket.setSoTimeout(8000);
        akisOnay();
    }

    void akisYaz(byte[] veri) throws IOException {
        gonder(WRTE, akisId, akisUzak, veri);
        akisOnay();
    }

    void akisKapat() {
        kapatSessiz();
    }

    private void akisOnay() throws IOException {
        int[] b = new int[6];
        while (true) {
            oku(b);
            if (b[2] != akisId) continue;
            if (b[0] == OKAY) {
                akisUzak = b[1];
                return;
            }
            if (b[0] == WRTE) gonder(OKAY, akisId, b[1], null);
            else if (b[0] == CLSE) throw new IOException("akis kapandi");
        }
    }

    private void baglan() throws Exception {
        if (soket != null && !soket.isClosed() && HAZIR.equals(durum)) return;
        kapatSessiz();
        anahtarYukle();
        durum = BAGLANIYOR;
        Socket s = new Socket();
        s.connect(new InetSocketAddress("127.0.0.1", 5555), 3000);
        s.setTcpNoDelay(true);
        soket = s;
        gir = new BufferedInputStream(s.getInputStream());
        cik = s.getOutputStream();
        gonder(CNXN, 0x01000000, 4096, "host::\0".getBytes(StandardCharsets.UTF_8));
        // Ilk baglantida TV ekraninda izin sorusu cikar; kullaniciya zaman taniyoruz.
        s.setSoTimeout(60000);
        boolean imzaGitti = false;
        int[] b = new int[6];
        while (true) {
            byte[] veri = oku(b);
            if (b[0] == AUTH && b[1] == AUTH_TOKEN) {
                if (!imzaGitti) {
                    gonder(AUTH, AUTH_IMZA, 0, imzala(veri));
                    imzaGitti = true;
                } else {
                    durum = ONAY;
                    gonder(AUTH, AUTH_ACIK_ANAHTAR, 0, acikAnahtar());
                }
            } else if (b[0] == CNXN) {
                sonId = 0;
                durum = HAZIR;
                return;
            }
        }
    }

    private void kapatSessiz() {
        if (!ONAY.equals(durum) && !ADB_YOK.equals(durum)) durum = KAPALI;
        try {
            if (soket != null) soket.close();
        } catch (IOException ignored) {
        }
        soket = null;
    }

    private void gonder(int komut, int a0, int a1, byte[] veri) throws IOException {
        int uzunluk = veri == null ? 0 : veri.length;
        ByteBuffer m = ByteBuffer.allocate(24 + uzunluk).order(ByteOrder.LITTLE_ENDIAN);
        int toplam = 0;
        if (veri != null) for (byte x : veri) toplam += x & 0xff;
        m.putInt(komut).putInt(a0).putInt(a1).putInt(uzunluk).putInt(toplam).putInt(~komut);
        if (veri != null) m.put(veri);
        cik.write(m.array());
        cik.flush();
    }

    /** Bir mesaj okur; basligi b dizisine yazar, veriyi dondurur. */
    private byte[] oku(int[] b) throws IOException {
        byte[] baslik = new byte[24];
        tamOku(baslik);
        ByteBuffer bb = ByteBuffer.wrap(baslik).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 6; i++) b[i] = bb.getInt();
        if (b[0] != ~b[5]) throw new IOException("bozuk mesaj");
        if (b[3] < 0 || b[3] > 1 << 20) throw new IOException("asiri buyuk mesaj");
        byte[] veri = new byte[b[3]];
        tamOku(veri);
        return veri;
    }

    private void tamOku(byte[] hedef) throws IOException {
        int n = 0;
        while (n < hedef.length) {
            int r = gir.read(hedef, n, hedef.length - n);
            if (r < 0) throw new IOException("baglanti kapandi");
            n += r;
        }
    }

    // ---- Anahtar ----

    private void anahtarYukle() throws Exception {
        if (anahtar != null) return;
        synchronized (Adb.class) { // iki baglanti ayni anda iki ayri anahtar uretmesin
            anahtarOkuYaDaUret();
        }
    }

    private void anahtarOkuYaDaUret() throws Exception {
        File gizli = new File(c.getFilesDir(), "adbkey");
        File acik = new File(c.getFilesDir(), "adbkey.pub");
        KeyFactory kf = KeyFactory.getInstance("RSA");
        if (gizli.exists() && acik.exists()) {
            anahtar = new KeyPair(
                    kf.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(acik.toPath()))),
                    kf.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(gizli.toPath()))));
            return;
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        anahtar = g.generateKeyPair();
        try (FileOutputStream o = new FileOutputStream(gizli)) {
            o.write(anahtar.getPrivate().getEncoded());
        }
        try (FileOutputStream o = new FileOutputStream(acik)) {
            o.write(anahtar.getPublic().getEncoded());
        }
    }

    private byte[] imzala(byte[] token) throws Exception {
        Cipher sifre = Cipher.getInstance("RSA/ECB/NoPadding");
        sifre.init(Cipher.ENCRYPT_MODE, anahtar.getPrivate());
        sifre.update(DOLGU);
        return sifre.doFinal(token);
    }

    /** Acik anahtari adbd'nin bekledigi RSAPublicKey yapisina cevirir (AdbLib'den). */
    private byte[] acikAnahtar() {
        RSAPublicKey pub = (RSAPublicKey) anahtar.getPublic();
        BigInteger r32 = BigInteger.ZERO.setBit(32);
        BigInteger n = pub.getModulus();
        BigInteger r = BigInteger.ZERO.setBit(ANAHTAR_KELIME * 32);
        BigInteger rr = r.modPow(BigInteger.valueOf(2), n);
        BigInteger n0inv = n.remainder(r32).modInverse(r32);

        ByteBuffer bb = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(ANAHTAR_KELIME);
        bb.putInt(n0inv.negate().intValue());
        int[] nDizi = new int[ANAHTAR_KELIME], rrDizi = new int[ANAHTAR_KELIME];
        for (int i = 0; i < ANAHTAR_KELIME; i++) {
            BigInteger[] q = rr.divideAndRemainder(r32);
            rr = q[0];
            rrDizi[i] = q[1].intValue();
            q = n.divideAndRemainder(r32);
            n = q[0];
            nDizi[i] = q[1].intValue();
        }
        for (int v : nDizi) bb.putInt(v);
        for (int v : rrDizi) bb.putInt(v);
        bb.putInt(pub.getPublicExponent().intValue());

        String metin = Base64.encodeToString(bb.array(), Base64.NO_WRAP) + " korkmaz@tv\0";
        return metin.getBytes(StandardCharsets.UTF_8);
    }
}
