package tr.gozumuzerinde.app

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Gönüllünün telefonunu ya da Baslat.bat ile açılmış bilgisayarı yerel ağda kendisi bulur; adres yazmak gerekmez.
 * Hem ortak Wi-Fi'de hem de biri ötekinin kişisel erişim noktasına bağlıyken çalışır.
 * Kapı numaraları sunucudaki scans/management/commands/sunucu.py ile aynı olmalıdır.
 */
object SunucuBulucu {
    private const val KAPI = 8000
    private const val BUL_KAPISI = 8001
    private const val SORU = "GOZUM-UZERINDE-OLSUN?"
    private const val YANIT = "GOZUM-UZERINDE-OLSUN "

    private class Arayuz(val adres: Inet4Address, val yayin: InetAddress)

    /**
     * Bekler (en çok yaklaşık 8 saniye), ana iş parçacığında çağrılmamalı. Bulamazsa null döner.
     * [bilinen]: elle yazılmış ya da son bulunan adres; çalışıyorsa hemen o kullanılır.
     */
    fun bul(bilinen: List<String> = emptyList()): String? {
        for (a in bilinen) { val t = a.trim().trimEnd('/'); if (t.startsWith("http") && dogru(t, 1500)) return t }
        val arayuzler = arayuzler()
        return sor(arayuzler, BUL_KAPISI, SORU) { p, y ->
            val kapi = if (y.startsWith(YANIT)) y.removePrefix(YANIT).trim().toIntOrNull() else null
            kapi?.let { "http://$p:$it" }?.takeIf { dogru(it, 1500) }
        } ?: tara(arayuzler) { ip -> "http://$ip:$KAPI".takeIf { dogru(it, 600) } }
    }

    /** Gönüllü ekranı açık olan telefonun IP adresi. Bekler (en çok yaklaşık 7 saniye). Meşgul gönüllü sayılmaz. */
    fun telefonBul(): String? {
        val arayuzler = arayuzler()
        return sor(arayuzler, TelefonHatti.KAPI, TelefonHatti.SORU) { ip, _ -> ip.takeIf { TelefonHatti.hazirMi(it, 1500) } }
            ?: tara(arayuzler) { ip -> ip.takeIf { TelefonHatti.hazirMi(it, 600) } }
    }

    /** Telefonun yerel ağları. Erişim noktası açıkken Android'in ağ listesinde görünmez, bu yüzden arayüzlere bakılır. */
    private fun arayuzler(): List<Arayuz> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && MOBIL.none { m -> it.name.startsWith(m) } }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { a ->
                val ip = a.address as? Inet4Address
                val yayin = a.broadcast
                if (ip != null && yayin != null && ip.isSiteLocalAddress) Arayuz(ip, yayin) else null
            }
    } catch (_: Exception) { emptyList() }

    /** Ağdaki herkese sorar; yalnızca bizim uygulamamız yanıtlar. [sina] yanıtlayan (ip, yanıt) gerçekten çalışıyorsa adresini verir. */
    private fun sor(arayuzler: List<Arayuz>, bulKapisi: Int, soruMetni: String, sina: (String, String) -> String?): String? {
        for (a in arayuzler) try {
            DatagramSocket(InetSocketAddress(a.adres, 0)).use { s ->
                s.broadcast = true
                s.soTimeout = 400
                val soru = soruMetni.toByteArray()
                repeat(3) {
                    s.send(DatagramPacket(soru, soru.size, a.yayin, bulKapisi))
                    try {
                        val p = DatagramPacket(ByteArray(64), 64)
                        s.receive(p)
                        sina(p.address.hostAddress!!, String(p.data, 0, p.length))?.let { return it }
                    } catch (_: SocketTimeoutException) {}
                }
            }
        } catch (_: Exception) {}
        return null
    }

    /** Ağ toplu soruları iletmiyorsa aynı ağdaki adresleri tek tek dener. */
    private fun tara(arayuzler: List<Arayuz>, sina: (String) -> String?): String? {
        val adaylar = arayuzler.flatMap { a ->
            val ip = a.adres.hostAddress!!
            (1..254).map { "${ip.substringBeforeLast('.')}.$it" }.filter { it != ip }
        }.distinct()
        if (adaylar.isEmpty()) return null
        val havuz = Executors.newFixedThreadPool(48)
        try {
            val isler = ExecutorCompletionService<String?>(havuz)
            for (ip in adaylar) isler.submit { sina(ip) }
            val son = System.nanoTime() + TimeUnit.SECONDS.toNanos(6)
            repeat(adaylar.size) {
                val f = isler.poll(son - System.nanoTime(), TimeUnit.NANOSECONDS) ?: return null
                f.get()?.let { return it }
            }
            return null
        } finally { havuz.shutdownNow() }
    }

    private fun dogru(adres: String, sure: Int): Boolean = try {
        val b = URL("$adres/api/bul/").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        b.connectTimeout = sure; b.readTimeout = 1500; b.instanceFollowRedirects = false
        try { b.responseCode == 200 && b.inputStream.bufferedReader().use { it.readText() }.contains("gozum-uzerinde-olsun") }
        finally { b.disconnect() }
    } catch (_: Exception) { false }

    private val MOBIL = listOf("rmnet", "ccmni", "pdp", "tun", "dummy")
}
