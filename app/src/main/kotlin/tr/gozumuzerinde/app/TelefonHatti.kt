package tr.gozumuzerinde.app

import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * İki telefon arasında, sunucu ve internet olmadan bağlantı kurma mesajları (aynı yerel ağda).
 * Görüntü ve ses buradan geçmez; onlar WebRTC ile şifreli olarak doğrudan akar.
 * Bağlanan telefona önce bir karşılama satırı gönderilir, sonra her satır bir JSON mesajıdır.
 */
class TelefonHatti(private val ip: String) : Hat {
    private val basi = System.nanoTime()
    @Volatile private var durum = "waiting"

    override fun ara(): Cagri { if (!hazirMi(ip, 2000)) throw IOException("Gönüllü hazır değil"); return durum(0) }

    override fun durum(no: Int): Cagri {
        if (durum == "waiting" && System.nanoTime() - basi > TimeUnit.SECONDS.toNanos(YANIT_SURESI)) durum = "missed"
        return Cagri(no, durum, null, emptyList())
    }

    override fun bitir(no: Int) {}
    override fun kapat() {}

    override fun soket(no: Int, acildi: () -> Unit, geldi: (String, JSONObject?) -> Unit, koptu: () -> Unit): Hat.Kanal {
        val s = Socket()
        val k = SatirKanali(s)
        k.basla({
            s.connect(InetSocketAddress(ip, KAPI), 3000)
            val oku = k.okuyucu()
            if (oku.readLine() != HAZIR) throw IOException("Gönüllü hazır değil")
            acildi()
            oku
        }, { sinyal, veri -> if (sinyal == "ready") durum = "active"; geldi(sinyal, veri) }, koptu)
        return k
    }

    companion object {
        const val KAPI = 8002                  // hem arama yanıtı (UDP) hem görüşme kurma (TCP)
        const val SORU = "GOZUM-UZERINDE-OLSUN-GONULLU?"
        const val HAZIR = "GOZUM-UZERINDE-OLSUN-GONULLU hazir"
        const val MESGUL = "GOZUM-UZERINDE-OLSUN-GONULLU mesgul"
        private const val YANIT_SURESI = 60L

        fun hazirMi(ip: String, sure: Int): Boolean = try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, KAPI), sure)
                s.soTimeout = 1500
                s.getInputStream().bufferedReader().readLine() == HAZIR
            }
        } catch (_: IOException) { false }
    }
}

/** Satır satır JSON taşıyan bağlantı. İki taraf da düzenli "ping" gönderir; karşı telefon ağdan düşerse [koptu] çağrılır. */
class SatirKanali(private val s: Socket) : Hat.Kanal {
    private val yazici = Executors.newSingleThreadScheduledExecutor()
    private val kapandi = AtomicBoolean()

    fun okuyucu(): BufferedReader { s.tcpNoDelay = true; s.soTimeout = 15_000; return s.getInputStream().bufferedReader() }

    /** [hazirla] bağlantıyı kurup okuyucuyu verir; arka planda çalışır. */
    fun basla(hazirla: () -> BufferedReader, geldi: (String, JSONObject?) -> Unit, koptu: () -> Unit) {
        Thread {
            try {
                val oku = hazirla()
                try { yazici.scheduleWithFixedDelay({ yaz("ping", null) }, 4, 4, TimeUnit.SECONDS) } catch (_: RejectedExecutionException) {}
                while (true) {
                    val j = JSONObject(oku.readLine() ?: break)
                    val sinyal = j.optString("signal")
                    if (sinyal.isNotEmpty() && sinyal != "ping") geldi(sinyal, j.optJSONObject("data"))
                }
            } catch (_: Exception) {}
            val bizKapattik = kapandi.get()
            kapat()
            if (!bizKapattik) koptu()
        }.start()
    }

    private fun yaz(sinyal: String, veri: JSONObject?) = try {
        s.getOutputStream().write((JSONObject().put("signal", sinyal).put("data", veri ?: JSONObject.NULL).toString() + "\n").toByteArray())
    } catch (_: IOException) {}

    override fun gonder(sinyal: String, veri: JSONObject?) {
        try { yazici.execute { yaz(sinyal, veri) } } catch (_: RejectedExecutionException) {}
    }

    /** Sıradaki son mesaj ("bye") gittikten sonra kapanır. */
    override fun kapat() {
        if (!kapandi.compareAndSet(false, true)) return
        yazici.execute { try { s.close() } catch (_: IOException) {} }
        yazici.shutdown()
    }
}

/**
 * Gönüllü telefonun kapısı: yerel ağdan gelen aramaları karşılar. Aynı anda tek arama alır.
 * [arandi]: yeni arama. [geldi]: süren aramanın mesajı. [koptu]: arayan vazgeçti ya da ağdan düştü. Arka planda çağrılırlar.
 */
class GonulluKapisi(private val arandi: (Hat.Kanal) -> Unit, private val geldi: (Hat.Kanal, String, JSONObject?) -> Unit, private val koptu: (Hat.Kanal) -> Unit) {
    private val suren = AtomicReference<Hat.Kanal?>()
    private var tcp: ServerSocket? = null
    @Volatile private var udp: DatagramSocket? = null
    @Volatile private var acik = false

    /** Kapıyı açar; başka bir uygulama kapıyı tutuyorsa false döner. */
    fun ac(): Boolean {
        if (acik) return true
        val t = try { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(TelefonHatti.KAPI)) } } catch (_: IOException) { return false }
        tcp = t; acik = true
        Thread {
            while (acik) try { karsila(t.accept()) } catch (_: IOException) { if (acik) Thread.sleep(200) }
        }.start()
        yanitlayiciyiAc()
        return true
    }

    /** Telefon başka bir ağa geçince de çağrılır: yanıtlar yeni ağdan gitsin. */
    fun yanitlayiciyiAc() {
        udp?.close()
        val u = try { DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(TelefonHatti.KAPI)) } } catch (_: IOException) { return }
        udp = u
        Thread {
            val p = DatagramPacket(ByteArray(64), 64)
            while (!u.isClosed) try {
                p.length = 64
                u.receive(p)
                if (suren.get() == null && String(p.data, 0, p.length) == TelefonHatti.SORU) {
                    val y = TelefonHatti.HAZIR.toByteArray()
                    u.send(DatagramPacket(y, y.size, p.socketAddress))
                }
            } catch (_: IOException) { if (!u.isClosed) Thread.sleep(100) }
        }.start()
    }

    private fun karsila(s: Socket) {
        val k = SatirKanali(s)
        k.basla({
            val oku = k.okuyucu()
            s.getOutputStream().write(((if (suren.get() == null) TelefonHatti.HAZIR else TelefonHatti.MESGUL) + "\n").toByteArray())
            oku
        }, { sinyal, veri ->
            when {
                suren.get() === k -> geldi(k, sinyal, veri)
                sinyal == "hello" -> if (suren.compareAndSet(null, k)) arandi(k) else { k.gonder("bye"); k.kapat() }
            }
        }, { if (suren.compareAndSet(k, null)) koptu(k) })
    }

    /** Arama bitti; yeni arama alınabilir. */
    fun bosalt(k: Hat.Kanal) { suren.compareAndSet(k, null) }

    fun kapat() {
        acik = false
        try { tcp?.close() } catch (_: IOException) {}
        udp?.close()
        tcp = null; udp = null
    }
}
