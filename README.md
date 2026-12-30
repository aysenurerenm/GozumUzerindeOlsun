# Gözüm Üzerinde Olsun

Görme engelli kullanıcıların market ürünlerini tek başına tanıyabilmesi için hazırlanmış bir Android uygulaması.
Ürün telefonun arka kamerasına tutulur; uygulama önce ürünün adını ve markasını, sonra son tüketim tarihini sesli söyler.
Uygulamanın yetmediği yerde kullanıcı bir gönüllüyle görüntülü görüşebilir. Bu sürümde sunucu kiralanmadığı için görüşme şimdilik yalnızca aynı ağdaki iki telefon arasında çalışır; sonraki sürümde internet üzerinden uzaktaki gönüllülere de bağlanması planlanmaktadır.

## Neler yapar?

- **Ürünü tanır:** Ambalajdaki yazıları okuyup marka ve ürün adını ayırır. Düğmeye basmak gerekmez, tarama kendiliğinden başlar.
- **Tarihi okur:** Son tüketim tarihi (SKT) ile tavsiye edilen tüketim tarihini (TETT) ayırır. Tarih geçmişse ya da 7 gün veya daha az kaldıysa uyarır.
- **Emin değilse söyler:** Zayıf okumada "Sanırım" der, daha güçlü bir kanıt bulunca "Düzeltiyorum" diyerek düzeltir. Doğrulayamadığı tarihi kesin bilgi gibi söylemez.
- **Barkoddan bilgi alır:** İnternet varsa ürün adı, içindekiler ve alerjen bilgisini Open Food Facts'ten sorar.
- **Sesle yönetilir:** Uygulama açıkken komutları dinler. TalkBack ekran okuyucusu düşünülerek tasarlanmıştır.
- **Karanlıkta ışığı açar:** Ortam karanlıksa telefonun ışığını yakar ve bunu söyler.
- **Gönüllüye bağlar:** "Yardım iste" denince gönüllünün telefonunu bulur ve görüntülü görüşme başlatır (bu sürümde şimdilik yalnızca aynı ağda).

## Gerekenler

- Android 8.0 veya üstü, gerçek bir telefon (bilgisayardaki x86 öykünücülerde çalışmaz)
- Kamera ve mikrofon izni
- Telefonda yüklü Türkçe metin okuma sesi
- Gönüllü görüşmesi için ikinci bir Android telefon

## APK'yı kurma

1. APK dosyasını telefona gönderin ve telefonda açın.
2. Telefon sorarsa bu kaynaktan uygulama yüklemeye izin verin. Uygulama mağazadan gelmediği için Play Protect uyarı gösterebilir.
3. Uygulamayı açın, kamera ve mikrofon izinlerini verin.

Ses çıkmazsa telefonun metin okuma ayarlarından Türkçe sesi yükleyin.

## Kullanım

1. Uygulamayı açın ve ürünü telefonun arkasına, yaklaşık bir karış uzağa tutun.
2. Ürün adı söylenince tarihi bulmak için ambalajı yavaşça çevirin.
3. Yeni ürün için diğer ürünü gösterin ya da "yeniden tara" deyin.

### Sesli komutlar

| Komut | Ne yapar? |
|---|---|
| "yardım iste" | Gönüllüyü arar |
| "aramayı bitir" | Gönüllü beklenirken aramadan vazgeçer |
| "ürün" / "tarih" | Ürün adını / tarihi söyler |
| "içindekiler" / "alerjen" | Barkoddan alınan bilgiyi söyler |
| "tekrar oku" | Bulunan bilgileri yineler |
| "yanlış" | Söylenen adı bırakır, yeniden arar |
| "yeniden tara" / "durdur" | Taramayı baştan başlatır / durdurur |
| "ışığı aç" / "ışığı kapat" | Telefonun ışığını yönetir |
| "daha yavaş" / "daha hızlı" | Konuşma hızını değiştirir |
| "dinlemeyi durdur" | Sürekli dinlemeyi kapatır |
| "komutlar" | Söylenebilecek komutları sayar |
| "uygulamayı kapat" | Uygulamadan çıkar |

Uygulama dinlemiyorsa kamera görüntüsüne dokunun (TalkBack ile çift dokunun) ya da ses tuşlarından birini basılı tutun.
Uygulama konuşurken kendi sesini komut sanmamak için mikrofonu kapatır.

## Gönüllüyle görüntülü görüşme

Uygulama iki telefona da kurulur. Hesap, sunucu ya da adres yazmak gerekmez.

1. İki telefonu aynı Wi-Fi ağına bağlayın ya da birini ötekinin internet paylaşımına bağlayın.
   Okul ve iş yeri ağları telefonların birbirini görmesini engelleyebilir; bu durumda internet paylaşımını kullanın.
2. Gönüllünün telefonunda en alttaki **Ben yardım edeceğim** düğmesine basın ve ekranı açık bırakın.
3. Diğer telefonda "yardım iste" deyin ya da **Yardım iste** düğmesine basın.
4. Gönüllünün telefonu çalınca **Kabul et**'e basın.

Gönüllü karşı telefonun kamerasını görür, iki taraf sesli konuşur. Görüşme sırasında sesli komut çalışmaz; kullanıcı ses
tuşunu basılı tutarak bitirir. Ekran kapanınca ya da başka uygulamaya geçilince görüşme de biter.

## İnternet ne zaman gerekir?

| Özellik | İnternet |
|---|---|
| Ürün adı ve tarih okuma | Gerekmez |
| Gönüllüyle görüşme | Gerekmez, aynı yerel ağ yeterli |
| Sesli komut | Telefonun ses tanıma servisine bağlı, genelde gerekir |
| Barkoddan ürün bilgisi | Gerekir |

## Kullanılan teknolojiler

| Teknoloji | Ne için? |
|---|---|
| Kotlin | Uygulamanın dili |
| CameraX | Kamera görüntüsü |
| Google ML Kit | Yazı ve barkod okuma (telefonun içinde) |
| Android TextToSpeech | Sesli okuma |
| Android SpeechRecognizer | Sesli komut |
| WebRTC | Görüntülü görüşme |
| Open Food Facts | Barkoddan ürün bilgisi (açık veri) |

## Hangi dosya ne için?

Proje iki bölümdür: `core` karar veren mantığı, `app` telefonda çalışan uygulamayı içerir.

**`core/src/main/kotlin/tr/gozumuzerinde/core/`**

| Dosya | Görevi |
|---|---|
| `Metin.kt` | Okunan yazının yapısı ve Türkçe harflerin sadeleştirilmesi |
| `UrunBulucu.kt` | Yazılar arasından marka ve ürün adını ayırma |
| `TarihBulucu.kt` | SKT ve TETT tarihlerini bulma |
| `Tarama.kt` | Taramanın akışı: önce ad, sonra tarih; söylenecek cümleler |
| `Komut.kt` | Söylenen sözü komuta çevirme |

Bu bölümün testleri: `core/src/test/kotlin/tr/gozumuzerinde/core/CekirdekTest.kt`

**`app/src/main/kotlin/tr/gozumuzerinde/app/`**

| Dosya | Görevi |
|---|---|
| `AnaEkran.kt` | Ana ekran; kamera, ses, komut ve aramayı bir araya getirir |
| `Okuyucu.kt` | Kamera karelerinden yazı ve barkod okuma |
| `Konusucu.kt` | Sesli okuma |
| `Dinleyici.kt` | Sesli komut dinleme |
| `UrunServisi.kt` | Barkodla ürün bilgisi sorma |
| `GonulluEkrani.kt` | Gönüllünün ekranı: çağrı bekleme, kabul etme, görüşme |
| `Gorusme.kt` | Görüntülü görüşmenin yardım isteyen tarafı |
| `TelefonHatti.kt` | İki telefon arasında çağrı mesajları |
| `SunucuBulucu.kt` | Gönüllüyü yerel ağda bulma |
| `Sunucu.kt` | Yedek yol: çağrıyı aynı ağdaki bilgisayar sunucusu üzerinden kurma |

**Diğerleri**

| Dosya | Görevi |
|---|---|
| `app/src/main/AndroidManifest.xml` | İzinler ve ekranların tanımı |
| `app/src/main/res/layout/` | Ana ekran ve gönüllü ekranının yerleşimi |
| `app/src/main/res/values/` | Yazılar, renkler ve stiller |
| `app/build.gradle.kts` | Uygulama sürümü ve kullanılan kütüphaneler |

## Kaynak koddan derleme

1. Android Studio'da **File > Open** ile proje klasörünü açın ve Gradle eşitlemesinin bitmesini bekleyin.
2. APK için Android Studio'nun terminalinde `.\gradlew :app:assembleDebug` yazın. Çıktı: `app/build/outputs/apk/debug/app-debug.apk`
3. Testler için: `.\gradlew :core:test`

## Gizlilik

- Uygulama fotoğraf veya video kaydetmez. Ambalaj yazıları telefonun içinde okunur.
- Barkod numarası Open Food Facts'e gönderilir. Sesli komutları telefonun ses tanıma servisi işler.
- Görüşmede görüntü ve ses şifreli olarak iki telefon arasında doğrudan aktarılır.

## Bilinen sınırlar

- Parlak, buruşuk ya da çok küçük yazılı ambalajlarda okuma yanlış veya eksik olabilir.
- Alerjen bilgisi bulunamaması, üründe alerjen olmadığı anlamına gelmez. Sağlık açısından önemli bilgileri bir kişiye doğrulatın.
- Gönüllü görüşmesi bu sürümde yalnızca aynı yerel ağda çalışır. Prototip aşamasında sunucu kiralamamak için bu yol seçilmiştir.
  Sonraki sürümde internet üzerinden çalışan bir sunucuyla uzaktaki gönüllülere de bağlanması planlanmaktadır.
- Aynı ağda gönüllü ekranını açan herkes çağrıyı alabilir.
