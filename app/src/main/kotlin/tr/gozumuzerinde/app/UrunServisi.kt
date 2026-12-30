package tr.gozumuzerinde.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UrunKaydi(val marka: String?, val ad: String?, val icindekiler: String?, val alerjenler: List<String>)

/** Barkoddan ürün bilgisi veren servis. Başka bir kaynak eklemek için bu arayüzü uygulamak yeterlidir. */
fun interface UrunServisi { fun sor(barkod: String): UrunKaydi? }

/** Open Food Facts: ücretsiz ve açık veri. İnternet yoksa null döner, tarama yazılarla sürer. */
class OpenFoodFacts : UrunServisi {
    override fun sor(barkod: String): UrunKaydi? {
        val u = URL("https://world.openfoodfacts.org/api/v2/product/$barkod.json?fields=product_name,product_name_tr,brands,ingredients_text_tr,allergens_tags")
        val b = u.openConnection() as HttpURLConnection
        return try {
            b.connectTimeout = 3000; b.readTimeout = 3000
            b.setRequestProperty("User-Agent", "UrunTanimaAndroid/0.1")
            if (b.responseCode != 200) return null
            val p = JSONObject(b.inputStream.bufferedReader().readText()).optJSONObject("product") ?: return null
            fun al(k: String) = p.optString(k).trim().ifEmpty { null }?.takeIf { it != "null" }
            val etiket = p.optJSONArray("allergens_tags")
            UrunKaydi(al("brands")?.substringBefore(',')?.trim(), al("product_name_tr") ?: al("product_name"), al("ingredients_text_tr"),
                (0 until (etiket?.length() ?: 0)).map { i -> etiket!!.getString(i).let { ALERJEN[it] ?: it.substringAfter(':') } })
        } catch (_: Exception) { null } finally { b.disconnect() }
    }

    private companion object {
        val ALERJEN = mapOf("en:milk" to "süt", "en:gluten" to "gluten", "en:eggs" to "yumurta", "en:nuts" to "kabuklu yemiş", "en:peanuts" to "yer fıstığı",
            "en:soybeans" to "soya", "en:sesame-seeds" to "susam", "en:fish" to "balık", "en:crustaceans" to "kabuklu deniz ürünü", "en:mustard" to "hardal",
            "en:celery" to "kereviz", "en:sulphur-dioxide-and-sulphites" to "sülfit", "en:molluscs" to "yumuşakça", "en:lupin" to "acı bakla")
    }
}
