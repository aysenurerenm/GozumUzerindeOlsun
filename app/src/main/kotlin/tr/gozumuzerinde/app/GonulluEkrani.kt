package tr.gozumuzerinde.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import org.webrtc.*

/**
 * Gönüllünün telefonu: bu ekran açıkken aynı ağdaki "yardım iste" aramaları burada çalar.
 * Gönüllü karşı telefonun arka kamerasını görür ve konuşur; kendi kamerası kullanılmaz.
 */
class GonulluEkrani : ComponentActivity() {
    private val ana = Handler(Looper.getMainLooper())
    private lateinit var durum: TextView
    private lateinit var kabul: Button
    private lateinit var kapat: Button
    private lateinit var goruntu: SurfaceViewRenderer
    private var kapi: GonulluKapisi? = null
    private var kanal: Hat.Kanal? = null       // çalan ya da süren arama
    private var gorusme: YardimGorusmesi? = null
    private var zil: Ringtone? = null
    private var kilit: WifiManager.MulticastLock? = null

    private val nabiz = object : Runnable {
        override fun run() {
            if (gorusme == null && YerelAg.bagla(this@GonulluEkrani)) kapi?.yanitlayiciyiAc()
            if (kanal != null && gorusme == null) cal()
            ana.postDelayed(this, 2000)
        }
    }
    private val mikrofonIzni = registerForActivityResult(ActivityResultContracts.RequestPermission()) { bekliyorYaz() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.gonullu)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.gonulluKok)) { v, i ->
            val c = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(c.left, c.top, c.right, c.bottom); i
        }
        durum = findViewById(R.id.gonulluDurum)
        kabul = findViewById(R.id.kabul)
        kapat = findViewById(R.id.gonulluKapat)
        goruntu = findViewById(R.id.yardimGoruntusu)
        kabul.setOnClickListener { kabulEt() }
        kapat.setOnClickListener { if (kanal != null) aramaBitti("Arama bitti.", bildir = true) else finish() }
        if (!mikrofonVar()) mikrofonIzni.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun mikrofonVar() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        val k = GonulluKapisi(
            arandi = { ana.post { caliyor(it) } },
            geldi = { k, s, v -> ana.post { if (k === kanal) sinyal(s, v) } },
            koptu = { ana.post { if (it === kanal && gorusme?.baglandi != true) aramaBitti("Arayan vazgeçti ya da bağlantı koptu.") } })
        YerelAg.bagla(this)
        kilit = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("gonullu").apply { setReferenceCounted(false); acquire() }
        if (k.ac()) { kapi = k; bekliyorYaz() } else durum.text = "Gönüllü ekranı açılamadı. Uygulamayı kapatıp yeniden açın."
        ana.post(nabiz)
    }

    // Ekran kapanınca ya da başka uygulamaya geçince arama alınmaz; mikrofon arkada açık kalmaz
    override fun onStop() {
        super.onStop()
        ana.removeCallbacksAndMessages(null)
        if (kanal != null) aramaBitti("Arama bitti.", bildir = true)
        kapi?.kapat(); kapi = null
        kilit?.release(); kilit = null
        YerelAg.birak(this)
    }

    private fun bekliyorYaz(once: String = "") {
        if (kanal != null) return
        durum.text = once + when {
            kapi == null -> ""
            !mikrofonVar() -> "Konuşabilmek için mikrofon izni gerekiyor. Telefon ayarlarından izin verin."
            else -> "Yardım çağrısı bekleniyor.\n\nİki telefon aynı Wi-Fi'de olmalı ya da biri ötekinin internet paylaşımına bağlanmalı. Bu ekran açık kalsın."
        }
        kabul.visibility = View.GONE
        goruntu.visibility = View.GONE
        kapat.text = "Ürün taramasına dön"
    }

    private fun caliyor(k: Hat.Kanal) {
        kanal = k
        durum.text = "Görme engelli bir kullanıcı yardım istiyor."
        kabul.visibility = View.VISIBLE
        kapat.text = "Reddet"
        cal()
    }

    @Suppress("DEPRECATION")
    private fun cal() {
        val z = zil ?: RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.also { zil = it }
        if (z != null && !z.isPlaying) z.play()
        (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun kabulEt() {
        val k = kanal ?: return
        if (gorusme != null) return
        if (!mikrofonVar()) { mikrofonIzni.launch(Manifest.permission.RECORD_AUDIO); return }
        zil?.stop(); zil = null
        kabul.visibility = View.GONE
        kapat.text = "Aramayı bitir"
        durum.text = "Bağlanıyor…"
        goruntu.visibility = View.VISIBLE
        gorusme = YardimGorusmesi(this, k, goruntu,
            hazir = { durum.text = "Görüşme sürüyor. Karşınızdaki ekranı göremez: \"biraz sola\", \"yaklaştır\" gibi kısa yönlendirin." },
            bitti = { aramaBitti(it, bildir = true) })
        k.gonder("ready")
        // Karşı taraftan görüntü bağlantısı hiç kurulamazsa ekranda takılı kalınmasın
        ana.postDelayed({ if (k === kanal && gorusme?.baglandi == false) aramaBitti("Görüntülü bağlantı kurulamadı.", bildir = true) }, 30_000)
    }

    private fun sinyal(s: String, v: JSONObject?) {
        if (s == "bye") aramaBitti("Kullanıcı aramayı bitirdi.") else gorusme?.sinyal(s, v)
    }

    private fun aramaBitti(neden: String, bildir: Boolean = false) {
        val k = kanal ?: return
        kanal = null
        zil?.stop(); zil = null
        if (bildir) k.gonder("bye")
        k.kapat()
        gorusme?.kapat(); gorusme = null
        kapi?.bosalt(k)
        bekliyorYaz("$neden\n\n")
    }
}

/** Görüşmenin gönüllü tarafı: gelen teklifi yanıtlar, görüntüyü gösterir, mikrofonu gönderir. Ana iş parçacığında kullanılır. */
class YardimGorusmesi(baglam: Context, private val kanal: Hat.Kanal, private val ekran: SurfaceViewRenderer, private val hazir: () -> Unit, private val bitti: (String) -> Unit) {
    private val ana = Handler(Looper.getMainLooper())
    private val ses = baglam.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val egl = EglBase.create()
    private val fabrika: PeerConnectionFactory
    private val sesKaynagi: AudioSource
    private val mikrofon: AudioTrack
    private var pc: PeerConnection? = null
    private var uzakHazir = false
    private val bekleyenIce = mutableListOf<IceCandidate>()
    private var kapandi = false
    var baglandi = false; private set

    init {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(baglam.applicationContext).createInitializationOptions())
        ekran.init(egl.eglBaseContext, null)
        ekran.setEnableHardwareScaler(true)
        ekran.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        ses.gorusmeSesi(true)
        fabrika = PeerConnectionFactory.builder()
            .setOptions(PeerConnectionFactory.Options().apply { disableNetworkMonitor = true })   // nedeni: Gorusme.hazirla
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        sesKaynagi = fabrika.createAudioSource(MediaConstraints())
        mikrofon = fabrika.createAudioTrack("gonullu-ses", sesKaynagi)
    }

    fun sinyal(s: String, v: JSONObject?) {
        if (kapandi || v == null) return
        when (s) {
            "offer" -> yanitla(v.getString("sdp"))
            "ice" -> if (v.optString("candidate").isNotEmpty()) {
                val a = IceCandidate(v.optString("sdpMid"), v.optInt("sdpMLineIndex"), v.getString("candidate"))
                if (uzakHazir) pc?.addIceCandidate(a) else bekleyenIce += a
            }
        }
    }

    private fun yanitla(teklif: String) {
        val ayar = PeerConnection.RTCConfiguration(emptyList()).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
        val p = fabrika.createPeerConnection(ayar, Gozlemci()) ?: return bitti(OLMADI)
        pc = p
        p.setRemoteDescription(sdp({
            uzakHazir = true
            bekleyenIce.forEach { p.addIceCandidate(it) }; bekleyenIce.clear()
            p.addTrack(mikrofon, listOf("gonullu"))
            p.createAnswer(object : Gorusme.SdpBos() {
                override fun onCreateSuccess(d: SessionDescription) {
                    ana.post {
                        if (!kapandi) p.setLocalDescription(sdp({ kanal.gonder("answer", JSONObject().put("type", "answer").put("sdp", d.description)) }), d)
                    }
                }
                override fun onCreateFailure(e: String?) { olmadi() }
            }, MediaConstraints())
        }), SessionDescription(SessionDescription.Type.OFFER, teklif))
    }

    private fun sdp(tamam: () -> Unit) = object : Gorusme.SdpBos() {
        override fun onSetSuccess() { ana.post { if (!kapandi) tamam() } }
        override fun onSetFailure(e: String?) { olmadi() }
    }
    private fun olmadi() { ana.post { if (!kapandi) bitti(OLMADI) } }

    private inner class Gozlemci : PeerConnection.Observer {
        override fun onIceCandidate(a: IceCandidate) {
            kanal.gonder("ice", JSONObject().put("candidate", a.sdp).put("sdpMid", a.sdpMid).put("sdpMLineIndex", a.sdpMLineIndex))
        }
        override fun onConnectionChange(d: PeerConnection.PeerConnectionState) {
            ana.post {
                if (kapandi) return@post
                if (d == PeerConnection.PeerConnectionState.CONNECTED && !baglandi) { baglandi = true; hazir() }
                if (d == PeerConnection.PeerConnectionState.FAILED) bitti(if (baglandi) "Bağlantı koptu." else OLMADI)
            }
        }
        override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {
            val t = r.track() as? VideoTrack ?: return
            ana.post { if (!kapandi) t.addSink(ekran) }
        }
        override fun onIceCandidatesRemoved(a: Array<out IceCandidate>) {}
        override fun onSignalingChange(d: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(d: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(b: Boolean) {}
        override fun onIceGatheringChange(d: PeerConnection.IceGatheringState) {}
        override fun onAddStream(s: MediaStream) {}
        override fun onRemoveStream(s: MediaStream) {}
        override fun onDataChannel(k: DataChannel) {}
        override fun onRenegotiationNeeded() {}
    }

    fun kapat() {
        if (kapandi) return
        kapandi = true
        pc?.dispose(); pc = null
        mikrofon.dispose(); sesKaynagi.dispose(); fabrika.dispose()
        ekran.release(); egl.release()
        ses.gorusmeSesi(false)
    }

    private companion object { const val OLMADI = "Görüntülü bağlantı kurulamadı." }
}

/**
 * Bağlı Wi-Fi'de internet yoksa Android bağlantıları mobil veriden göndermeye çalışır ve yandaki telefona ulaşılamaz.
 * Bu durumda, yalnızca arama sırasında, uygulama Wi-Fi'ye sabitlenir.
 */
object YerelAg {
    /** Değişiklik olduysa true. */
    @Suppress("DEPRECATION")
    fun bagla(b: Context): Boolean {
        val cm = b.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifi: Network? = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        val hedef = wifi?.takeIf { it != cm.activeNetwork }
        if (hedef == cm.boundNetworkForProcess) return false
        return cm.bindProcessToNetwork(hedef)
    }

    fun birak(b: Context) { (b.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).bindProcessToNetwork(null) }
}
