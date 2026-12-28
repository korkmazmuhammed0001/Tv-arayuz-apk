# KORKMAZ TV

## Neler var

- **Yerleşik uygulamaları kapatma:** Netflix, Prime Video gibi silinmeyen uygulamalar bilgisayarsız kapatılır, istenirse geri açılır. (Ayarlar > Yerleşik uygulamalar ya da kartta OK'a basılı tutun.)
- **Telefon kumandası:** TV'de **Telefon** düğmesine basıp QR kodu okutun. Telefon ve TV aynı Wi-Fi'da olmalı.
- **Fare modu:** Telefon kumandasındaki **Fare** düğmesi yön pedini dokunmatik alana çevirir. TV telefonu gerçek bir USB fare olarak görür (`Fare.java`), tarayıcıda da çalışır. Hata ayıklama izni gerekir, her TV desteklemeyebilir.
- **Maç günü kartı:** Beşiktaş'ın sıradaki maçı ve geri sayım kendiliğinden gelir. Kartta OK'a basınca sonraki maçlar görünür, istenirse elle maç girilir.
- **Üstteki kartlar:** Sıradaki maç, en son açılan uygulama ve slayt. Kaynak kartları açılırsa yerlerini onlar alır.
- **Favoriler:** Uygulamada OK'a basılı tutup **Favorilere ekle**. Favoriler üstte ayrı bir şeritte durur, sırası değiştirilebilir.
- **Ekran koruyucu:** Dokunulmayınca Beşiktaş duvar kağıtları büyük saatle döner. Süresi Ayarlar'dan değişir ya da kapatılır.
- **Telefondan duvar kağıdı:** Kumandada **Daha fazla > Fotoğraf seç**.
- **Kaynaklar:** Canlı TV, HDMI ve AV kartları Ayarlar > **Kaynak kartları** ile açılır, normalde kapalıdır.
- **Uyku zamanlayıcı, uygulama gizleme ve öne alma, üç tema.**
- **Hızlandır:** Arka planda bekleyen işlemleri kapatır, gerçekten boşalan RAM'i gösterir.
- **Kendini güncelleme:** Yeni sürüm çıkınca üst çubukta düğme belirir.

## Bir kez yapılacak ayar

Yerleşik uygulama kapatma, Hızlandır ve telefondaki yön tuşları TV'nin hata ayıklama iznini kullanır:

1. TV ayarlarında **Hakkında** bölümündeki "Android TV OS derlemesi" (ya da "Yapı") satırına 7 kez basın.
2. **Geliştirici seçenekleri**'nde "USB hata ayıklama"yı açın.
3. Çıkan soruda "Her zaman izin ver"i işaretleyip onaylayın.

Yalnızca kablosuz hata ayıklama (eşleştirme kodu) sunan TV'lerde bu yol çalışmaz; `debloat_tv.bat` ile bilgisayardan kapatılabilir.

## Yerleşik uygulama kapatınca ne olur

Android ayarlarındaki "Devre dışı bırak" ile aynıdır: uygulama çalışmaz ve görünmez ama silinmez, yer de açılmaz. Yalnızca görünmesin istiyorsanız **Gizle** daha güvenlidir, sisteme hiç dokunmaz. TV'nin ana ekranı, klavyesi, ayarları ve Play hizmetleri kilitlidir, kapatılamaz.

Sistem uygulamalarını ve Android'in kendi ana ekranını silmeyin.

## Yayın

`app/build.gradle.kts` içindeki `versionCode` ve `versionName` artırılıp `YENILIKLER.txt` yazılır, `main` dalına gönderilir. GitHub APK'yı imzalayıp yayınlar, TV'ler güncellemeyi kendisi görür.

Bunun için repo ayarlarında (Settings > Secrets and variables > Actions) iki gizli değer gerekir: `KORKMAZ_KEYSTORE_B64` ve `KORKMAZ_KEYSTORE_PASS`. Anahtar repoya konmaz; kaybolursa eski kurulumlar güncellenemez.

## Maç listesi

Maçlar `app/src/main/assets/maclar.json` dosyasında. Yeni maç açıklanınca satır eklenip `guncel` tarihi değiştirilir ve `main` dalına gönderilir; TV'ler listeyi kendisi alır, yeni sürüm gerekmez. Saatler Türkiye saatidir, yalnızca kesinleşen maçlar yazılır. Yabancı takım adları büyük harfle yazılır (OMONIA), yoksa ekranda OMONİA olur.

## Kullanılan kodlar

Altyapı GeoRehber TV'den uyarlandı. ADB istemcisi: cgutman/AdbLib (BSD-3-Clause, `LICENSE-AdbLib.txt`). QR: Nayuki (MIT). Simgeler: Material Symbols (Apache 2.0). Yazı tipi: Geist (OFL).
