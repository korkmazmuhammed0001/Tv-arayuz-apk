package com.korkmaz.tvlauncher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/** TV icinde Claude ile sohbet. API anahtari yalnizca bu cihazda saklanir, repoya yazilmaz. */
public class SohbetActivity extends Activity {
    private static final String MODEL = "claude-haiku-5-5";

    private JSONArray gecmis = new JSONArray();
    private TextView dokum;
    private ScrollView kaydir;
    private EditText kutu;
    private boolean bekliyor;
    /** Yeni sohbet baslayinca eski istegin cevabi yok sayilir. */
    private int oturum;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.temaYukle(new Prefs(this));
        if (anahtar().isEmpty()) anahtarEkrani();
        else sohbetEkrani();
    }

    private int px(float p) {
        return Ui.px(this, p);
    }

    private String anahtar() {
        return getSharedPreferences("claude", MODE_PRIVATE).getString("anahtar", "");
    }

    private LinearLayout kok(String baslik) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(64), px(32), px(64), px(28));
        l.setBackgroundColor(Ui.t().zemin);
        l.addView(Ui.yazi(this, baslik, 30, Ui.t().metin, true));
        return l;
    }

    private EditText giris(String ipucu) {
        Ui.Tema t = Ui.t();
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(ipucu);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(21));
        e.setTextColor(t.metin);
        e.setHintTextColor(t.soluk);
        e.setPadding(px(16), px(12), px(16), px(12));
        e.setBackground(Ui.yuvarlak(t.yuzey2, px(12), px(2), t.kenar));
        e.setOnFocusChangeListener((v, odak) -> v.setBackground(
                Ui.yuvarlak(t.yuzey2, px(12), px(odak ? 4 : 2), odak ? t.halka : t.kenar)));
        return e;
    }

    private void dugme(LinearLayout satir, String ad, boolean birincil, Runnable is) {
        FrameLayout k = Ui.kart(this, birincil, 24);
        TextView t = Ui.yazi(this, ad, 18, birincil ? Color.WHITE : Ui.t().metin, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(22), 0, px(22), 0);
        Ui.ic(k).addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        k.setOnClickListener(v -> is.run());
        satir.addView(k, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.disOlcu(this, 48)));
    }

    private void anahtarEkrani() {
        LinearLayout l = kok("Claude API anahtarı");
        TextView m = Ui.yazi(this, "platform.claude.com adresinden bir API anahtarı alın (ücretlidir).\n"
                + "Kutu seçiliyken telefon kumandasındaki yazı alanından yapıştırıp gönderin.", 19, Ui.t().soluk, false);
        m.setPadding(0, px(16), 0, px(20));
        l.addView(m);
        final EditText e = giris("sk-ant-...");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTransformationMethod(PasswordTransformationMethod.getInstance());
        l.addView(e);
        LinearLayout s = new LinearLayout(this);
        s.setPadding(0, px(14), 0, 0);
        dugme(s, "Kaydet", true, () -> {
            String a = e.getText().toString().trim();
            if (a.isEmpty()) return;
            getSharedPreferences("claude", MODE_PRIVATE).edit().putString("anahtar", a).apply();
            sohbetEkrani();
        });
        dugme(s, "Geri", false, this::finish);
        l.addView(s);
        setContentView(l);
        e.requestFocus();
    }

    private void sohbetEkrani() {
        LinearLayout l = kok("Claude");
        kaydir = new ScrollView(this);
        kaydir.setFocusable(true);
        dokum = Ui.yazi(this, "", 21, Ui.t().metin, false);
        dokum.setLineSpacing(0, 1.3f);
        dokum.setPadding(0, px(8), 0, px(8));
        kaydir.addView(dokum);
        l.addView(kaydir, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        kutu = giris("Sorunuzu yazın");
        kutu.setImeOptions(EditorInfo.IME_ACTION_SEND);
        kutu.setOnEditorActionListener((v, is, olay) -> {
            if (is == EditorInfo.IME_ACTION_SEND
                    || (olay != null && olay.getAction() == KeyEvent.ACTION_DOWN
                    && olay.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                gonder();
                return true;
            }
            return false;
        });
        l.addView(kutu);
        LinearLayout s = new LinearLayout(this);
        s.setPadding(0, px(10), 0, 0);
        dugme(s, "Gönder", true, this::gonder);
        dugme(s, "Yeni sohbet", false, () -> {
            oturum++;
            bekliyor = false;
            gecmis = new JSONArray();
            dokum.setText("");
        });
        dugme(s, "Anahtarı değiştir", false, this::anahtarEkrani);
        dugme(s, "Kapat", false, this::finish);
        l.addView(s);
        setContentView(l);
        yaz();
        kutu.requestFocus();
    }

    private void yaz() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < gecmis.length(); i++) {
            JSONObject o = gecmis.optJSONObject(i);
            b.append("user".equals(o.optString("role")) ? "Siz: " : "Claude: ")
                    .append(o.optString("content")).append("\n\n");
        }
        if (bekliyor) b.append("Claude yazıyor…");
        dokum.setText(b.toString());
        kaydir.post(() -> kaydir.scrollTo(0, dokum.getHeight()));
    }

    private void gonder() {
        final String soru = kutu.getText().toString().trim();
        if (soru.isEmpty() || bekliyor) return;
        try {
            gecmis.put(new JSONObject().put("role", "user").put("content", soru));
        } catch (Exception e) {
            return;
        }
        kutu.setText("");
        bekliyor = true;
        yaz();
        final int benim = oturum;
        final String a = anahtar();
        final String govde = gecmis.toString();
        new Thread(() -> {
            String cevap = null, hata = null;
            try {
                cevap = sor(a, new JSONArray(govde));
            } catch (Exception e) {
                hata = e.getMessage();
            }
            final String c = cevap, h = hata;
            runOnUiThread(() -> {
                if (benim != oturum || isFinishing()) return;
                bekliyor = false;
                try {
                    if (c != null) {
                        gecmis.put(new JSONObject().put("role", "assistant").put("content", c));
                    } else {
                        gecmis.remove(gecmis.length() - 1);
                    }
                } catch (Exception ignored) {
                }
                yaz();
                if (c == null) {
                    dokum.append("Hata: " + h);
                    kutu.setText(soru);
                }
            });
        }).start();
    }

    private static String sor(String anahtar, JSONArray mesajlar) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.anthropic.com/v1/messages").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(90000);
        c.setDoOutput(true);
        c.setRequestProperty("content-type", "application/json");
        c.setRequestProperty("x-api-key", anahtar);
        c.setRequestProperty("anthropic-version", "2023-06-01");
        JSONObject istek = new JSONObject()
                .put("model", MODEL)
                .put("max_tokens", 2000)
                .put("system", "Bir televizyon ekranında sohbet ediyorsun. Kısa, düz metinle ve sorulan dilde cevap ver.")
                .put("messages", mesajlar);
        try (OutputStream o = c.getOutputStream()) {
            o.write(istek.toString().getBytes(StandardCharsets.UTF_8));
        }
        int kod = c.getResponseCode();
        String metin;
        try (InputStream in = kod < 400 ? c.getInputStream() : c.getErrorStream();
             Scanner s = new Scanner(in, "UTF-8")) {
            metin = s.useDelimiter("\\A").hasNext() ? s.next() : "";
        }
        JSONObject y = new JSONObject(metin);
        if (kod >= 400) throw new Exception(kod + " " + y.getJSONObject("error").optString("message"));
        JSONArray parcalar = y.getJSONArray("content");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parcalar.length(); i++) {
            JSONObject p = parcalar.getJSONObject(i);
            if ("text".equals(p.optString("type"))) b.append(p.optString("text"));
        }
        if (b.length() == 0) throw new Exception("Boş cevap geldi");
        return b.toString();
    }
}
