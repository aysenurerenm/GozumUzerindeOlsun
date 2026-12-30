package tr.gozumuzerinde.app

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import org.webrtc.*
import java.util.concurrent.Executors

/**
 * Bir gönüllüyle görüntülü görüşme. Çağrıyı açar, gönüllü kabul edince görüntü ve sesi doğrudan (WebRTC) bağlar.
 * [hatBul] gönüllüyü yerel ağda bir tur arar; birkaç saniye sürebilir, bu yüzden arka planda çağrılır.
 * Mikrofon ve kamera yalnızca gönüllü bağlanınca açılır; beklerken "vazgeç" komutu duyulabilir.
 * Bütün geri çağrılar ana iş parçacığında gelir.
 */
class Gorusme(baglam: Context, private val hatBul: (ilkTur: Boolean) -> Hat?, private val ekran: SurfaceViewRenderer, private val dinle: Dinle) {
    interface Dinle {
        fun araniyor()
        /** Uzun bekleyişte ekranı görmeyen kullanıcı aramanın sürdüğünü bilsin. */
        fun halaAraniyor()
        /** Gönüllü kabul etti; mikrofon birazdan görüşmeye geçecek. */
        fun gonulluGeldi(ad: String)
        fun baglandi()
        fun bitti(neden: String)
    }

    private val baglam = baglam.applicationContext
    private val ana = Handler(Looper.getMainLooper())
    private val ag = Executors.newSingleThreadExecutor()
    private val ses = this.baglam.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Volatile private var bitti = false
    @Volatile private var hat: Hat? = null
    private var cagri: Cagri? = null
    private var soket: Hat.Kanal? = null
    private var durum = "waiting"
    private var yoklama = 0
    private var baglandi = false

    private var egl: EglBase? = null
    private var fabrika: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var kamera: CameraVideoCapturer? = null
    private var kameraDenemesi = 0
    private var yuzey: SurfaceTextureHelper? = null
    private var goruntuKaynagi: VideoSource? = null
    private var sesKaynagi: AudioSource? = null
    private var goruntu: VideoTrack? = null
    private var mikrofon: AudioTrack? = null
    private val bekleyenIce = mutableListOf<IceCandidate>()
    private var uzakHazir = false

    val gonulluVar get() = durum == "active"

    fun basla() {
        dinle.araniyor()
        ag.execute {
            // Gönüllü ekranını biraz geç açmış olabilir: bir süre aranmaya devam edilir
            val basi = SystemClock.elapsedRealtime()
            var s = hatBul(true)
            while (s == null && !bitti && SystemClock.elapsedRealtime() - basi < ARAMA_SURESI) {
                ana.post { if (!bitti) dinle.halaAraniyor() }
                Thread.sleep(2_000)
                s = hatBul(false)
            }
            hat = s
            if (bitti) return@execute            // ararken vazgeçildi
            if (s == null) {
                ana.post { sonlandir("Gönüllüyü bulamadım. Gönüllünün telefonunda yardım ekranı açık olmalı ve iki telefon aynı Wi-Fi ağında olmalı.", bildir = false) }
                return@execute
            }
            try {
                val c = s.ara()
                ana.post { if (bitti) sunucuyaBitir(c.no) else cagriAcildi(c) }
            } catch (_: Exception) {
                ana.post { sonlandir("Gönüllüye ulaşamadım. Yeniden yardım iste deyin.", bildir = false) }
            }
        }
    }

    private fun cagriAcildi(c: Cagri) {
        cagri = c
        soket = hat?.soket(c.no,
            acildi = { ana.post { soket?.gonder("hello") } },
            geldi = { s, v -> ana.post { if (!bitti) sinyal(s, v) } },
            koptu = { ana.post { if (!baglandi) sonlandir("Bağlantı koptu. Yeniden yardım iste diyebilirsiniz.") } })
        ana.postDelayed(::yokla, YOKLAMA)
    }

    private fun yokla() {
        val c = cagri ?: return
        if (bitti) return
        ag.execute {
            val d = try { hat?.durum(c.no) } catch (_: Exception) { null }
            ana.post {
                if (bitti) return@post
                if (d != null) durumGeldi(d)
                if (!bitti && durum == "waiting" && ++yoklama % 9 == 0) dinle.halaAraniyor()
                if (!bitti) ana.postDelayed(::yokla, YOKLAMA)
            }
        }
    }

    private fun durumGeldi(d: Cagri) {
        // Kabulden hemen önce sorulmuş eski yanıt geç gelirse yok sayılır
        if (d.durum == durum || durum == "active" && d.durum == "waiting") return
        durum = d.durum
        when (durum) {
            "active" -> dinle.gonulluGeldi(d.gonullu ?: "Gönüllü")
            "missed" -> sonlandir("Şu anda uygun bir gönüllü bulamadım. Birazdan yeniden yardım iste diyebilirsiniz.", bildir = false)
            "ended", "cancelled" -> sonlandir("Gönüllü aramayı bitirdi.", bildir = false)
        }
    }

    private fun sinyal(s: String, v: JSONObject?) {
        when (s) {
            "ready" -> {
                if (durum == "waiting") { durum = "active"; dinle.gonulluGeldi("Gönüllü") }
                teklifGonder()
            }
            "answer" -> v?.let {
                pc?.setRemoteDescription(object : SdpBos() {
                    override fun onSetSuccess() { ana.post { uzakHazir = true; bekleyenIce.forEach { i -> pc?.addIceCandidate(i) }; bekleyenIce.clear() } }
                    override fun onSetFailure(e: String?) { ana.post { sonlandir(KURULAMADI) } }
                }, SessionDescription(SessionDescription.Type.ANSWER, it.getString("sdp")))
            }
            "ice" -> v?.takeIf { it.optString("candidate").isNotEmpty() }?.let {
                val aday = IceCandidate(it.optString("sdpMid"), it.optInt("sdpMLineIndex"), it.getString("candidate"))
                if (uzakHazir) pc?.addIceCandidate(aday) else bekleyenIce += aday
            }
            "bye" -> sonlandir(if (gonulluVar) "Gönüllü aramayı bitirdi." else "Gönüllü şu an yanıt veremiyor.")
        }
    }

    private fun hazirla(): PeerConnectionFactory {
        fabrika?.let { return it }
        if (!yuklendi) {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(baglam).createInitializationOptions())
            yuklendi = true
        }
        val e = EglBase.create().also { egl = it }
        ekran.init(e.eglBaseContext, null)
        ekran.setEnableHardwareScaler(true)
        ses.gorusmeSesi(true)
        val f = PeerConnectionFactory.builder()
            // Telefon erişim noktasıyken Android bu ağı uygulamalara bildirmez; izleme açık kalırsa WebRTC onu kullanmaz
            .setOptions(PeerConnectionFactory.Options().apply { disableNetworkMonitor = true })
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(e.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(e.eglBaseContext))
            .createPeerConnectionFactory()
        fabrika = f
        sesKaynagi = f.createAudioSource(MediaConstraints())
        mikrofon = f.createAudioTrack("ses", sesKaynagi)
        goruntuKaynagi = f.createVideoSource(false)
        goruntu = f.createVideoTrack("goruntu", goruntuKaynagi)
        kamerayiAc()
        return f
    }

    private fun kamerayiAc() {
        val e = egl ?: return
        val sayim: CameraEnumerator = if (Camera2Enumerator.isSupported(baglam)) Camera2Enumerator(baglam) else Camera1Enumerator(true)
        val ad = sayim.deviceNames.firstOrNull { sayim.isBackFacing(it) } ?: sayim.deviceNames.firstOrNull() ?: return
        val k = sayim.createCapturer(ad, object : CameraVideoCapturer.CameraEventsHandler {
            // Tarama kamerası yeni kapandıysa ilk açılış başarısız olabilir; birkaç kez yeniden denenir
            override fun onCameraError(hata: String?) { ana.post { kameraHatasi() } }
            override fun onCameraDisconnected() { ana.post { kameraHatasi() } }
            override fun onCameraFreezed(hata: String?) {}
            override fun onCameraOpening(ad: String?) {}
            override fun onFirstFrameAvailable() {}
            override fun onCameraClosed() {}
        }) ?: return
        val y = SurfaceTextureHelper.create("gorusme-kamera", e.eglBaseContext)
        yuzey = y
        k.initialize(y, baglam, goruntuKaynagi!!.capturerObserver)
        k.startCapture(1280, 720, 24)
        kamera = k
    }

    private fun kameraHatasi() {
        if (bitti || kameraDenemesi >= 3) return
        kameraDenemesi++
        kamerayiKapat()
        ana.postDelayed({ if (!bitti && egl != null) kamerayiAc() }, 800)
    }

    private fun kamerayiKapat() {
        try { kamera?.stopCapture() } catch (_: InterruptedException) {}
        kamera?.dispose(); kamera = null
        yuzey?.dispose(); yuzey = null
    }

    private fun teklifGonder() {
        val c = cagri ?: return
        val f = hazirla()
        pc?.dispose()
        uzakHazir = false; bekleyenIce.clear()
        val ice = c.ice.map {       // telefondan telefona aramada boştur, internet gerekmez
            PeerConnection.IceServer.builder(it.adresler).setUsername(it.kullanici ?: "").setPassword(it.parola ?: "").createIceServer()
        }
        val ayar = PeerConnection.RTCConfiguration(ice).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
        val p = f.createPeerConnection(ayar, Gozlemci()) ?: return sonlandir(KURULAMADI)
        pc = p
        p.addTrack(mikrofon, listOf("kullanici"))
        p.addTrack(goruntu, listOf("kullanici"))
        p.createOffer(object : SdpBos() {
            override fun onCreateSuccess(d: SessionDescription) {
                p.setLocalDescription(object : SdpBos() {
                    override fun onSetSuccess() {
                        ana.post { if (pc === p) soket?.gonder("offer", JSONObject().put("type", "offer").put("sdp", d.description)) }
                    }
                    override fun onSetFailure(e: String?) { ana.post { sonlandir(KURULAMADI) } }
                }, d)
            }
            override fun onCreateFailure(e: String?) { ana.post { sonlandir(KURULAMADI) } }
        }, MediaConstraints())
    }

    private inner class Gozlemci : PeerConnection.Observer {
        override fun onIceCandidate(a: IceCandidate) {
            ana.post { soket?.gonder("ice", JSONObject().put("candidate", a.sdp).put("sdpMid", a.sdpMid).put("sdpMLineIndex", a.sdpMLineIndex)) }
        }
        override fun onConnectionChange(d: PeerConnection.PeerConnectionState) {
            ana.post {
                if (bitti) return@post
                if (d == PeerConnection.PeerConnectionState.CONNECTED && !baglandi) { baglandi = true; dinle.baglandi() }
                if (d == PeerConnection.PeerConnectionState.FAILED) sonlandir(if (baglandi) "Bağlantı koptu. Yeniden yardım iste diyebilirsiniz." else KURULAMADI)
            }
        }
        override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {
            val t = r.track() as? VideoTrack ?: return
            ana.post { if (!bitti) t.addSink(ekran) }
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

    internal open class SdpBos : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(e: String?) {}
        override fun onSetFailure(e: String?) {}
    }

    /** Kullanıcı bitirdi. */
    fun bitir() = sonlandir(if (gonulluVar) "Arama bitti." else "Aramadan vazgeçildi.")

    private fun sunucuyaBitir(no: Int) = ag.execute { try { hat?.bitir(no) } catch (_: Exception) {} }

    private fun sonlandir(neden: String, bildir: Boolean = true) {
        if (bitti) return
        bitti = true
        ana.removeCallbacksAndMessages(null)
        if (bildir) { soket?.gonder("bye"); cagri?.let { sunucuyaBitir(it.no) } }
        soket?.kapat()
        // cagri henüz açılmadıysa yanıtı gelince iptal edilir (basla içinde); bu yüzden ağ sırası hemen kapatılmaz
        kamerayiKapat()
        pc?.dispose(); pc = null
        goruntu?.dispose(); goruntuKaynagi?.dispose(); mikrofon?.dispose(); sesKaynagi?.dispose()
        fabrika?.dispose()
        if (egl != null) {
            ekran.release(); egl?.release(); egl = null
            ses.gorusmeSesi(false)
        }
        // Son "bitir" isteği tamamlansın, sonra ağ kapatılsın
        ana.postDelayed({ ag.shutdown(); hat?.kapat() }, 25_000)
        dinle.bitti(neden)
    }

    private companion object {
        const val YOKLAMA = 2_000L
        const val ARAMA_SURESI = 25_000L
        const val KURULAMADI = "Görüntülü bağlantı kurulamadı. Ağ doğrudan bağlantıya izin vermiyor olabilir."
        var yuklendi = false
    }
}

/** Görüşme sesi: kulağa tutmadan duyulsun diye hoparlörden gelir. */
internal fun AudioManager.gorusmeSesi(ac: Boolean) {
    if (ac) mode = AudioManager.MODE_IN_COMMUNICATION
    if (Build.VERSION.SDK_INT >= 31) {
        if (ac) availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { setCommunicationDevice(it) }
        else clearCommunicationDevice()
    } else @Suppress("DEPRECATION") { isSpeakerphoneOn = ac }
    if (!ac) mode = AudioManager.MODE_NORMAL
}
