# Gözüm Üzerinde Olsun (Android)

Ürünü kameraya tutunca önce adını ve markasını, sonra son tüketim tarihini sesli söyler. Düğmeye basmak gerekmez.
Kotlin, CameraX, ML Kit (telefonda, internetsiz) ve Android Text-to-Speech kullanır.

## Telefona kurma

1. Zip'i kısa ve Türkçe karakter içermeyen bir klasöre çıkarın, ör. `C:\projeler\gozum-uzerinde-olsun`.
2. Android Studio: **File > Open**, bu klasörü seçin. Altta "Gradle sync" bitene kadar bekleyin (ilk seferde indirme yapar).
3. Telefonda: Ayarlar > Telefon hakkında > **Yapı numarası**'na 7 kez dokunun. Sonra Geliştirici seçenekleri > **USB hata ayıklama**'yı açın.
4. Telefonu USB ile bağlayın, telefonda çıkan soruya "İzin ver" deyin.
5. Android Studio'da üstten telefonunuzu seçip yeşil **Run** düğmesine basın.

APK dosyası isterseniz: Build menüsünde APK oluşturma seçeneği. Çıktı: `app/build/outputs/apk/debug/`.

Android 8.0 ve üstü gerekir. Ses çıkmazsa telefonun metin okuma ayarından Türkçe sesi yükleyin.

## Yapı

- `core/`: Android'den bağımsız mantık. `UrunBulucu` (marka/ad), `TarihBulucu` (SKT/TETT), `Tarama` (önce ad, sonra tarih), `Komut` (sesli komutlar) ve testler.
- `app/`: ekran, kamera, ML Kit, sesli okuma, sesli komut, barkoddan ürün bilgisi (`UrunServisi`; başka servis eklemek için bu arayüzü uygulayın).

Testler: `gradlew :core:test`

## Kurallar

- Tarih, SKT/TETT etiketiyle en az iki karede aynı okunursa kesin söylenir. Yoksa doğrulanamadığı belirtilir.
- Aynı ürün tekrar söylenmez; başka ürün gösterilince yeniden başlar.
- Fotoğraf kaydedilmez ve gönderilmez. İnternete yalnızca barkod numarası gider (Open Food Facts).
