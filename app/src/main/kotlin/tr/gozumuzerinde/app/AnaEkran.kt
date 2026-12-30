package tr.gozumuzerinde.app

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.Size
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import tr.gozumuzerinde.core.*
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

/** Tek ekran: uygulama açılınca kamera çalışır ve tarama kendiliğinden başlar. */
class AnaEkran : ComponentActivity() {
    private lateinit var konusucu: Konusucu
    private lateinit var dinleyici: Dinleyici
    private lateinit var okuyucu: Okuyucu
    private lateinit var sonuc: TextView
    private lateinit var isikDugmesi: Button
    private val tarama = Tarama()
    private val servis: UrunServisi = OpenFoodFacts()
    private val kameraIsi = Executors.newSingleThreadExecutor()
    private val agIsi = Executors.newSingleThreadExecutor()
    private var kamera: Camera? = null
    private var kameraKuruldu = false
    private var karanlik = 0
    private var isikElle = false           // kullanıcı ışığa karıştıysa otomatik açma
    private var barkodSayisi = 0
    private var barkod: String? = null
    private var sorulan: String? = null

    // Dinleme
    private val ana = Handler(Looper.getMainLooper())
    private var surekliDinle = true        // uygulama açıkken kendiliğinden dinler
    private var elleDinleme = false        // bu dinlemeyi kullanıcı mı başlattı
    private var dinlemeZamani = 0L         // bundan önce mikrofon açılmaz
    private var dinlemeHatasi = 0
    private var onde = false
    private val bekleyenSozler = mutableListOf<Olay.Soyle>()   // kullanıcı konuşurken bulunanlar
    private val nabiz = object : Runnable { override fun run() { dinlemeyiSurdur(); ana.postDelayed(this, 250) } }

    // Gönüllü araması
    private var gorusme: Gorusme? = null
    private lateinit var yardimDugmesi: Button

    private val izinler = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (izinli(Manifest.permission.CAMERA)) kamerayiKur() else izinYok()
    }
    private val mikrofonIzni = registerForActivityResult(ActivityResultContracts.RequestPermission()) { izin ->
        if (izin) dinle() else yaz("Sesli komut için mikrofon izni gerekiyor. Düğmeleri kullanabilirsiniz.")
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.ana_ekran)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.kok)) { v, i ->
            val c = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(c.left, c.top, c.right, c.bottom); i
        }
        sonuc = findViewById(R.id.sonuc)
        isikDugmesi = findViewById(R.id.isik)
        konusucu = Konusucu(this) { sorun -> runOnUiThread { sonuc.text = sorun } }
        dinleyici = Dinleyici(this, ::komutGeldi, ::dinlemeHatasi)
        okuyucu = Okuyucu(::kareGeldi, ::barkodGeldi, { p -> runOnUiThread { isikOlcumu(p) } })

        // Sesli komut için düğme aramak gerekmez: görüntüye ya da sonuç yazısına dokunmak yeter
        findViewById<View>(R.id.onizleme).setOnClickListener { dinle() }
        sonuc.setOnClickListener { dinle() }
        yardimDugmesi = findViewById(R.id.yardim)
        yardimDugmesi.setOnClickListener { if (gorusme != null) gorusme?.bitir() else yardimIste() }
        yardimDugmesi.setOnLongClickListener { sunucuAdresiSor(); true }
        // TalkBack bir şey okurken onun sesini komut sanmamak için dinleme kısa süre bırakılır
        findViewById<ViewGroup>(R.id.kok).accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(h: ViewGroup, v: View, e: AccessibilityEvent): Boolean {
                if (e.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED && !elleDinleme) {
                    dinleyici.birak(); dinlemeyiErtele(2500)
                }
                return super.onRequestSendAccessibilityEvent(h, v, e)
            }
        }
        findViewById<View>(R.id.tekrarOku).setOnClickListener { uygula(Komut.TEKRAR_OKU) }
        findViewById<View>(R.id.yenidenTara).setOnClickListener { uygula(Komut.TARA) }
        findViewById<View>(R.id.komut).setOnClickListener { dinle() }
        findViewById<View>(R.id.gonulluOl).setOnClickListener { gonulluEkraniSor() }
        isikDugmesi.setOnClickListener { uygula(if (isikAcik) Komut.ISIK_KAPAT else Komut.ISIK_AC) }

        val eksik = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).filterNot(::izinli)
        if (eksik.isEmpty()) kamerayiKur()
        else { yaz("Kamera ve sesli komut için izin gerekiyor. Açılan pencerelerde izin verin."); izinler.launch(eksik.toTypedArray()) }
    }

    private fun izinli(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun izinYok() {
        yaz("Kamera izni verilmedi. İzin vermek için Yeniden tara düğmesine basın.")
    }

    /** Hem ekrana yazar hem söyler. */
    private fun yaz(m: String) { sonuc.text = m; soyle(m) }

    /** Konuşmadan önce mikrofon kapatılır; yoksa uygulama kendi sesini komut sanar. */
    private fun soyle(m: String, ekle: Boolean = false) { dinleyici.birak(); elleDinleme = false; konusucu.soyle(m, ekle) }

    // ---- Kamera ----
    private fun kamerayiKur() {
        if (kameraKuruldu) return
        kameraKuruldu = true
        val gelecek = ProcessCameraProvider.getInstance(this)
        gelecek.addListener({
            try {
                val saglayici = gelecek.get()
                val onizleme = Preview.Builder().build().also {
                    it.setSurfaceProvider(findViewById<PreviewView>(R.id.onizleme).surfaceProvider)
                }
                // Küçük tarih yazıları için yüksek çözünürlük; yetişemezse eski kareler atlanır
                val analiz = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .build().also { it.setAnalyzer(kameraIsi, okuyucu) }
                saglayici.unbindAll()
                kamera = saglayici.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, onizleme, analiz)
                isikDugmesi.visibility = if (kamera?.cameraInfo?.hasFlashUnit() == true) View.VISIBLE else View.GONE
                kameraSaglayici = saglayici
                if (gorusme != null) { saglayici.unbindAll(); return@addListener }
                if (karsilandi) return@addListener
                karsilandi = true
                yaz("Kamera açık. Ürünü telefonun arkasına, bir karış uzağa tutun. " + when {
                    !dinleyici.varMi -> "Bu telefonda sesli komut yok. Düğmeleri kullanabilirsiniz."
                    !izinli(Manifest.permission.RECORD_AUDIO) -> "Sesli komut için ekrana dokunup mikrofon izni verin."
                    else -> "Sizi dinliyorum. Gönüllüye bağlanmak için yardım iste, diğerleri için komutlar deyin."
                })
            } catch (e: Exception) {
                kameraKuruldu = false
                yaz("Kamera açılamadı. Başka bir uygulama kullanıyor olabilir. Yeniden tara düğmesine basın.")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private var kameraSaglayici: ProcessCameraProvider? = null
    private var karsilandi = false
    private var isikAcik = false
    private fun isik(ac: Boolean) {
        val k = kamera ?: return
        if (!k.cameraInfo.hasFlashUnit()) return
        k.cameraControl.enableTorch(ac)
        isikAcik = ac
        isikDugmesi.setText(if (ac) R.string.isik_kapat else R.string.isik_ac)
    }

    private fun isikOlcumu(p: Int) {
        if (isikElle || isikAcik || !okuyucu.acik) return
        karanlik = if (p < 45) karanlik + 1 else 0
        if (karanlik >= 3 && kamera?.cameraInfo?.hasFlashUnit() == true) { isik(true); if (!dinleyici.sozSuruyor) soyle("Ortam karanlık, ışığı açtım.", ekle = true) }
    }

    // ---- Tarama (ML Kit sonuçları ana iş parçacığında gelir) ----
    private fun kareGeldi(k: Kare) {
        if (!okuyucu.acik || gorusme != null) return
        isle(tarama.kare(k, SystemClock.elapsedRealtime()))
    }

    private fun barkodGeldi(kod: String) {
        if (!okuyucu.acik || gorusme != null) return
        // Aynı barkod iki kez okununca bir kere sorulur
        if (kod == barkod) barkodSayisi++ else { barkod = kod; barkodSayisi = 1 }
        if (barkodSayisi < 2 || kod == sorulan) return
        sorulan = kod
        agIsi.execute {
            val r = servis.sor(kod)
            runOnUiThread {
                if (isDestroyed || gorusme != null) return@runOnUiThread
                // Bilgi gelmediyse (ör. internet yok) daha sonra yeniden denenebilsin
                if (r == null) barkodSayisi = -20
                if (r == null && sorulan == kod) sorulan = null
                else if (r != null && sorulan == kod) isle(tarama.barkodBilgisi(r.marka, r.ad, r.icindekiler, r.alerjenler, SystemClock.elapsedRealtime()))
            }
        }
    }

    private fun isle(olaylar: List<Olay>) {
        for (o in olaylar) when (o) {
            is Olay.Soyle -> {
                if (!o.ekle) titret()
                ekraniYenile()
                // Kullanıcı o anda komut söylüyorsa sözü kesilmez; bulunan bilgi hemen ardından söylenir
                if (dinleyici.sozSuruyor || elleDinleme) { if (!o.ekle) bekleyenSozler.clear(); bekleyenSozler += o }
                else soyle(o.metin, o.ekle || bekleyenleriSoyle())
            }
            is Olay.Ipucu -> if (!konusucu.konusuyor && !dinleyici.sozSuruyor && !elleDinleme) soyle(o.metin)
        }
    }

    private fun ekraniYenile() {
        val b = tarama.bilgi
        sonuc.text = listOfNotNull(
            b.urun?.let { Cumle.urun(it) },
            if (b.tarih != null || tarama.asama == Tarama.Asama.BITTI) Cumle.tarih(b, LocalDate.now()) else null,
            if (b.alerjenler.isNotEmpty()) Cumle.alerjen(b) else null,
        ).joinToString("\n").ifEmpty { getString(R.string.basla) }
    }

    @Suppress("DEPRECATION")
    private fun titret() = (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))

    // ---- Komutlar ----
    /** Kullanıcı istedi (dokunma, düğme ya da ses tuşu): konuşma kesilir ve hemen dinlenir. */
    private fun dinle() {
        if (gorusme?.gonulluVar == true) { soyle("Görüşme sürüyor. Bitirmek için ses tuşunu basılı tutun."); return }
        if (!izinli(Manifest.permission.RECORD_AUDIO)) { mikrofonIzni.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!dinleyici.varMi) { soyle("Bu telefonda ses tanıma yok. Düğmeleri kullanabilirsiniz."); return }
        konusucu.sus()
        dinleyici.birak()
        surekliDinle = true; dinlemeHatasi = 0; elleDinleme = true
        titret()
        // TalkBack dokunulan yeri okuyup bitirsin, kendi sesimizin yankısı da sönsün
        dinlemeyiErtele(if (dokunarakKesif()) 900 else 250)
    }

    private fun dokunarakKesif() = (getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled
    private fun dinlemeyiErtele(ms: Long) { dinlemeZamani = maxOf(dinlemeZamani, SystemClock.elapsedRealtime() + ms) }

    /** Sürekli dinleme: konuşma bitince mikrofonu yeniden açar. Görüşmede mikrofon gönüllüye aittir. */
    private fun dinlemeyiSurdur() {
        if (konusucu.konusuyor) { dinlemeyiErtele(400); return }
        if (!dinleyici.dinliyor && bekleyenleriSoyle()) return
        if (!onde || !surekliDinle || dinleyici.dinliyor || gorusme?.gonulluVar == true) return
        if (SystemClock.elapsedRealtime() < dinlemeZamani || !karsilandi && gorusme == null) return
        if (!izinli(Manifest.permission.RECORD_AUDIO) || !dinleyici.varMi) return
        dinleyici.basla()
    }

    private fun bekleyenleriSoyle(): Boolean {
        if (bekleyenSozler.isEmpty()) return false
        val l = bekleyenSozler.toList(); bekleyenSozler.clear()
        l.forEach { soyle(it.metin, it.ekle) }
        return true
    }

    private fun dinlemeHatasi(kod: Int) {
        val elle = elleDinleme
        elleDinleme = false
        when (kod) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                dinlemeHatasi = 0
                if (elle) soyle("Anlayamadım.") else dinlemeyiErtele(300)
            }
            else -> {
                // Ağ ya da servis hatası: aralıkları açarak dene, olmazsa bir kez söyle ve boşuna uğraşma
                if (++dinlemeHatasi < 4) dinlemeyiErtele(1000L * dinlemeHatasi)
                else { surekliDinle = false; soyle("Sesli komut şu an çalışmıyor, internet gerekiyor olabilir. Yeniden denemek için ekrana dokunun.") }
            }
        }
    }

    private fun komutGeldi(sozler: List<String>) {
        val elle = elleDinleme
        elleDinleme = false; dinlemeHatasi = 0
        dinlemeyiErtele(300)
        val k = if (elle) Komut.coz(sozler) else Komut.cozOrtamda(sozler)
        if (k != null) { bekleyenSozler.clear(); uygula(k) }
        else if (elle) soyle("Anlayamadım. Komutları duymak için komutlar deyin.")
    }

    /** Ses tuşunu basılı tutmak ekranın neresine dokunulacağını bilmeden çalışır; kısa basış sesi ayarlar. */
    private var tusBasili = false
    private var tusIsledi = false
    private val tusUzun = Runnable {
        tusIsledi = true
        if (gorusme?.gonulluVar == true) { titret(); gorusme?.bitir() } else dinle()
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_VOLUME_UP && e.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && !tusBasili) {
            tusBasili = true; tusIsledi = false
            ana.postDelayed(tusUzun, 700)
        } else if (e.action == KeyEvent.ACTION_UP) {
            tusBasili = false
            ana.removeCallbacks(tusUzun)
            if (!tusIsledi) (getSystemService(AUDIO_SERVICE) as AudioManager).adjustStreamVolume(
                if (gorusme?.gonulluVar == true) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC,
                if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }
        return true
    }

    // ---- Gönüllüyle görüntülü arama ----
    private fun ayar() = getSharedPreferences("ayar", MODE_PRIVATE)
    private fun sunucuAdresi() = ayar().getString("sunucu", null)?.ifBlank { null } ?: getString(R.string.sunucu_adresi)
    private fun cihazNo() = ayar().getString("cihaz", null)
        ?: UUID.randomUUID().toString().replace("-", "").also { ayar().edit().putString("cihaz", it).apply() }

    private fun yardimIste() {
        if (gorusme != null) return
        if (!izinli(Manifest.permission.RECORD_AUDIO)) { mikrofonIzni.launch(Manifest.permission.RECORD_AUDIO); return }
        // Tarama kamerası bırakılır; görüşme kendi kamerasını açar
        okuyucu.acik = false
        if (isikAcik) isik(false)
        kameraSaglayici?.unbindAll(); kamera = null; kameraKuruldu = false
        bekleyenSozler.clear()
        val kayitli = sunucuAdresi().trim()
        val cihaz = cihazNo()
        YerelAg.bagla(this)
        // Önce gönüllünün telefonu aranır. Yedek: ilk turda Baslat.bat açık bir bilgisayar da aranır
        val hatBul: (Boolean) -> Hat? = { ilkTur ->
            SunucuBulucu.telefonBul()?.let { TelefonHatti(it) }
                ?: if (!ilkTur) null else SunucuBulucu.bul(listOf(kayitli))?.let { bulunan ->
                    if (bulunan != kayitli) ayar().edit().putString("sunucu", bulunan).apply()
                    Sunucu(bulunan, cihaz)
                }
        }
        val goruntu = findViewById<org.webrtc.SurfaceViewRenderer>(R.id.gonulluGoruntusu)
        gorusme = Gorusme(this, hatBul, goruntu, object : Gorusme.Dinle {
            override fun araniyor() = yaz("Sizi bir gönüllüye bağlıyorum. Vazgeçmek için aramayı bitir deyin.")
            override fun gonulluGeldi(ad: String) = yaz("$ad bağlanıyor. Bitirmek için ses tuşunu basılı tutun.")
            override fun baglandi() { titret(); sonuc.text = "Gönüllüyle görüşüyorsunuz. Kamerayı göstermek istediğiniz şeye tutun." }
            override fun halaAraniyor() { if (!dinleyici.sozSuruyor) soyle("Gönüllü aranıyor.") }
            override fun bitti(neden: String) = gorusmeBitti(neden)
        })
        gorusmeGorunumu(true)
        gorusme?.basla()
    }

    /** Görmeyen kullanıcı yanlışlıkla basarsa gönüllü ekranında kalmasın diye önce sorulur. */
    private fun gonulluEkraniSor() {
        soyle("Bu düğme, başkasına yardım edecek gönüllü içindir.")
        AlertDialog.Builder(this).setTitle("Gönüllü ekranı").setMessage("Bu telefonla görme engelli birine yardım mı edeceksiniz?")
            .setPositiveButton("Evet, yardım edeceğim") { _, _ -> startActivity(Intent(this, GonulluEkrani::class.java)) }
            .setNegativeButton("Hayır", null).show()
    }

    private fun gorusmeGorunumu(acik: Boolean) {
        yardimDugmesi.setText(if (acik) R.string.aramayi_bitir else R.string.yardim_iste)
        for (id in listOf(R.id.onizleme, R.id.taramaDugmeleri, R.id.altDugmeler, R.id.gonulluOl)) findViewById<View>(id).visibility = if (acik) View.GONE else View.VISIBLE
        findViewById<View>(R.id.gonulluGoruntusu).visibility = if (acik) View.VISIBLE else View.GONE
    }

    private fun gorusmeBitti(neden: String) {
        gorusme = null
        YerelAg.birak(this)
        if (isDestroyed) return
        gorusmeGorunumu(false)
        tarama.sifirla(); barkod = null; sorulan = null; barkodSayisi = 0
        okuyucu.acik = true
        yaz("$neden Ürün taramasına döndüm.")
        if (onde) kamerayiKur()
    }

    /** Yedek yol: bilgisayar kendiliğinden bulunamazsa gören bir yardımcı adresi elle yazar. */
    private fun sunucuAdresiSor() {
        val kutu = EditText(this).apply { setText(sunucuAdresi()); hint = "http://192.168.1.20:8000"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        AlertDialog.Builder(this).setTitle("Gönüllü sunucusunun adresi").setView(kutu)
            .setPositiveButton("Kaydet") { _, _ -> ayar().edit().putString("sunucu", kutu.text.toString().trim()).apply(); soyle("Adres kaydedildi.") }
            .setNegativeButton("Vazgeç", null).show()
    }

    private fun uygula(k: Komut) {
        val b = tarama.bilgi
        if (gorusme != null && k != Komut.ARAMA_BITIR && k != Komut.KAPAT) { soyle("Gönüllü aranıyor. Vazgeçmek için aramayı bitir deyin."); return }
        when (k) {
            Komut.GONULLU -> yardimIste()
            Komut.ARAMA_BITIR -> gorusme?.bitir() ?: soyle("Şu an bir arama yok.")
            Komut.DINLEME -> { surekliDinle = false; soyle("Artık dinlemiyorum. Yeniden dinlemem için ekrana dokunun ya da ses tuşunu basılı tutun.") }
            Komut.TEKRAR_OKU -> soyle(Cumle.hepsi(b, LocalDate.now()))
            Komut.URUN -> soyle(Cumle.urun(b.urun))
            Komut.TARIH -> soyle(Cumle.tarih(b, LocalDate.now()))
            Komut.ALERJEN -> soyle(Cumle.alerjen(b))
            Komut.ICINDEKILER -> soyle(Cumle.icindekiler(b))
            Komut.TARA -> yenidenTara()
            Komut.YANLIS -> {
                tarama.yanlis(); okuyucu.acik = true
                yaz("Tamam, ürün adını yeniden arıyorum. Ambalajın ön yüzünü gösterin.")
            }
            Komut.DUR -> { okuyucu.acik = false; yaz("Tarama durdu. Devam etmek için yeniden tara deyin.") }
            Komut.ISIK_AC -> { isikElle = true; isik(true); soyle("Işık açık.") }
            Komut.ISIK_KAPAT -> { isikElle = true; isik(false); soyle("Işık kapalı.") }
            Komut.YAVAS -> { konusucu.hizDegistir(-0.2f); soyle("Daha yavaş konuşuyorum.") }
            Komut.HIZLI -> { konusucu.hizDegistir(0.2f); soyle("Daha hızlı konuşuyorum.") }
            Komut.KOMUTLAR -> soyle("Şunları diyebilirsiniz: yardım iste, yeniden tara, tekrar oku, ad yanlışsa yanlış, tarih, ürün, içindekiler, alerjen, ışığı aç, ışığı kapat, daha yavaş, daha hızlı, durdur, dinlemeyi durdur, uygulamayı kapat. Dinlemiyorsam ekrana dokunun ya da ses tuşunu basılı tutun.")
            Komut.KAPAT -> finishAndRemoveTask()
        }
    }

    private fun yenidenTara() {
        if (!izinli(Manifest.permission.CAMERA)) {
            // İzin iki kez reddedildiyse sistem bir daha sormaz; ayarlar sayfası açılır
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) izinler.launch(arrayOf(Manifest.permission.CAMERA))
            else {
                soyle("Ayarlar açılıyor. İzinler bölümünden kameraya izin verin.")
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
            return
        }
        kamerayiKur()
        tarama.sifirla(); barkod = null; sorulan = null; barkodSayisi = 0
        okuyucu.acik = true
        yaz("Yeni ürünü gösterin.")
    }

    override fun onResume() {
        super.onResume()
        onde = true
        if (gorusme == null && izinli(Manifest.permission.CAMERA)) kamerayiKur()
        if (isikAcik) isik(false)           // arka plana geçince sistem ışığı kapatır; durum eşitlenir
        ana.removeCallbacks(nabiz); ana.post(nabiz)
    }

    override fun onPause() { super.onPause(); onde = false; ana.removeCallbacks(nabiz); dinleyici.birak(); elleDinleme = false }

    // Ekran kapanınca ya da başka uygulamaya geçince görüşme de biter: kamera ve mikrofon arkada açık kalmaz
    override fun onStop() { super.onStop(); gorusme?.bitir(); konusucu.sus() }

    override fun onDestroy() {
        gorusme?.bitir()
        super.onDestroy()
        ana.removeCallbacksAndMessages(null)
        dinleyici.kapat(); konusucu.kapat(); okuyucu.kapat(); kameraIsi.shutdown(); agIsi.shutdown()
    }
}
