package tr.gozumuzerinde.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class IceSunucusu(val adresler: List<String>, val kullanici: String?, val parola: String?)
data class Cagri(val no: Int, val durum: String, val gonullu: String?, val ice: List<IceSunucusu>)

/** Gönüllüye giden yol: başka bir telefon ([TelefonHatti]) ya da bilgisayardaki sunucu ([Sunucu]). Çağrıları beklemelidir. */
interface Hat {
    fun ara(): Cagri
    fun durum(no: Int): Cagri
    fun bitir(no: Int)
    /** Bağlantı kurma mesajlarının kanalı. [geldi]: karşı tarafın (sinyal, veri) mesajı. */
    fun soket(no: Int, acildi: () -> Unit, geldi: (String, JSONObject?) -> Unit, koptu: () -> Unit): Kanal
    fun kapat()

    interface Kanal {
        fun gonder(sinyal: String, veri: JSONObject? = null)
        fun kapat()
    }
}

/** Django sunucusuyla konuşur. Kullanıcı için şifre yoktur; rastgele cihaz numarasıyla girilir. Ağ çağrıları beklemelidir. */
class Sunucu(adres: String, private val cihaz: String) : Hat {
    private val kok = adres.trim().trimEnd('/')
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS).build()
    @Volatile private var anahtar: String? = null

    private fun iste(yol: String, govde: JSONObject?, giris: Boolean = true): JSONObject {
        if (giris && anahtar == null) anahtar = iste("/auth/device/", JSONObject().put("device_id", cihaz), giris = false).getString("token")
        val r = Request.Builder().url("$kok/api$yol")
        if (giris) r.header("Authorization", "Token $anahtar")
        if (govde != null) r.post(govde.toString().toRequestBody("application/json".toMediaType()))
        http.newCall(r.build()).execute().use { y ->
            if (!y.isSuccessful) throw IOException("Sunucu yanıtı: ${y.code}")
            return JSONObject(y.body!!.string())
        }
    }

    private fun cagri(j: JSONObject): Cagri {
        val ice = j.optJSONArray("ice_servers") ?: JSONArray()
        return Cagri(j.getInt("id"), j.getString("status"), if (j.isNull("volunteer_name")) null else j.optString("volunteer_name"),
            (0 until ice.length()).map { i ->
                val s = ice.getJSONObject(i)
                val u = s.get("urls")
                IceSunucusu(if (u is JSONArray) (0 until u.length()).map(u::getString) else listOf(u.toString()),
                    s.optString("username").ifEmpty { null }, s.optString("credential").ifEmpty { null })
            })
    }

    override fun ara(): Cagri = cagri(iste("/calls/", JSONObject()))
    override fun durum(no: Int): Cagri = cagri(iste("/calls/$no/", null))
    override fun bitir(no: Int) { iste("/calls/$no/end/", JSONObject()) }

    override fun soket(no: Int, acildi: () -> Unit, geldi: (String, JSONObject?) -> Unit, koptu: () -> Unit): Soket {
        val adres = kok.replaceFirst("http", "ws") + "/ws/calls/$no/?token=$anahtar"
        return Soket(http.newWebSocket(Request.Builder().url(adres).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = acildi()
            override fun onMessage(webSocket: WebSocket, text: String) {
                val j = try { JSONObject(text) } catch (_: Exception) { return }
                val s = j.optString("signal")
                if (s.isNotEmpty()) geldi(s, j.optJSONObject("data"))
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = koptu()
        }))
    }

    class Soket(private val ws: WebSocket) : Hat.Kanal {
        override fun gonder(sinyal: String, veri: JSONObject?) {
            ws.send(JSONObject().put("signal", sinyal).put("data", veri ?: JSONObject.NULL).toString())
        }
        override fun kapat() { ws.close(1000, null) }
    }

    override fun kapat() { http.dispatcher.executorService.shutdown() }
}
