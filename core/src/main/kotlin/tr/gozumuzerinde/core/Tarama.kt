package tr.gozumuzerinde.core

import java.time.LocalDate

/** Taramanın uygulamaya söylettikleri. */
sealed interface Olay {
    /** Önemli bilgi (ürün adı, tarih): süren konuşma kesilip hemen söylenir. [ekle]: önceki cümlenin ardına eklenir. */
    data class Soyle(val metin: String, val ekle: Boolean = false) : Olay
    /** Yön önerisi: yalnızca o anda başka konuşma yoksa söylenir. */
    data class Ipucu(val metin: String) : Olay
}

data class Bilgi(
    val urun: BulunanUrun? = null,
    val tarih: BulunanTarih? = null,
    val tarihKesin: Boolean = false,
    val icindekiler: String? = null,
    val alerjenler: List<String> = emptyList(),
)

/**
 * İki aşamalı sürekli tarama. Düğmeye basmak gerekmez, kareler geldikçe [kare] çağrılır.
 *
 * 1. AD: yalnızca ürün adı aranır ve bulunduğu an söylenir. Tarihten hiç söz edilmez.
 *    Bu sırada görülen tarihler sessizce not edilir, böylece addan sonra hemen söylenebilir.
 * 2. TARİH: aynı etiketli tarih iki karede okununca söylenir. Doğrulanamazsa bu açıkça belirtilir.
 * 3. BİTTİ: aynı ürün tekrar söylenmez. Başka bir ürün gösterilirse baştan başlar.
 *
 * Ad güçlü kanıtla bulunduysa kesindir ve ambalaj çevrilince değişmez; ürün değişti kararı için bkz. [degisti].
 * Kanıt zayıfsa ad "Sanırım" diye hemen söylenir, güçlü kanıt gelince bir kez düzeltilir: bkz. [duzelt].
 */
class Tarama(private val bugun: () -> LocalDate = LocalDate::now) {
    enum class Asama { AD, TARIH, BITTI }

    var asama = Asama.AD; private set
    var bilgi = Bilgi(); private set

    private var asamaBasi = -1L
    private var sonIpucu = 0L
    private var ipucuNo = 0
    private var sonYazi = 0L
    private var aday: BulunanUrun? = null
    private var yeniAday: BulunanUrun? = null
    private var yeniSayisi = 0
    private var yeniSon = 0L
    private var araVerildi = false          // son ürün görüldükten sonra kamerada bir süre hiç yazı kalmadı
    private var araUzun = false
    private var barkodAdi: Pair<String?, String?>? = null
    private var duzeltildi = false
    private var gucluAday: BulunanUrun? = null
    private val reddedilen = mutableSetOf<String>()   // kullanıcının "yanlış" dediği adlar
    private val oylar = LinkedHashMap<BulunanTarih, Int>()
    private var belirsizSoylendi = false

    /** Kullanıcı "yanlış" dedi: söylenen ad bırakılır, bu taramada bir daha önerilmez. Okunan tarihler korunur. */
    fun yanlis() {
        val red = reddedilen + listOfNotNull(bilgi.urun?.let(::anahtar))
        val eskiOylar = LinkedHashMap(oylar)
        sifirla()
        reddedilen += red
        oylar += eskiOylar
    }

    private fun anahtar(u: BulunanUrun) = Metin.sade(u.metin)

    fun sifirla() {
        asama = Asama.AD; bilgi = Bilgi(); asamaBasi = -1; ipucuNo = 0
        aday = null; oylar.clear(); belirsizSoylendi = false
        yeniAday = null; yeniSayisi = 0; araVerildi = false; araUzun = false; barkodAdi = null
        duzeltildi = false; gucluAday = null; reddedilen.clear()
    }

    fun kare(k: Kare, simdi: Long): List<Olay> {
        val out = mutableListOf<Olay>()
        if (asamaBasi < 0) { asamaBasi = simdi; sonIpucu = simdi; sonYazi = simdi }
        if (k.satirlar.any { l -> l.metin.count(Char::isLetter) >= 3 }) {
            if (simdi - sonYazi >= ARA) araVerildi = true
            if (simdi - sonYazi >= UZUN_ARA) araUzun = true
            sonYazi = simdi
        }

        val u = UrunBulucu.bul(k)?.takeIf { anahtar(it) !in reddedilen }?.let { it.copy(kesin = gucluMu(it, k)) }
        val mevcut = bilgi.urun
        when {
            u == null -> {}
            mevcut == null -> {
                // Sözlükle doğrulanan ad hemen, diğerleri ikinci karede de aynı okununca söylenir
                val ayni = aday?.let { UrunBulucu.ayniUrun(it, u) } == true
                if (u.eminlik || (ayni && asama == Asama.AD)) urunBulundu(u, simdi, out) else aday = u
            }
            !mevcut.kesin -> duzelt(mevcut, u, k, simdi, out)
            UrunBulucu.ayniUrun(mevcut, u) -> { yeniAday = null; araVerildi = false; araUzun = false }
            degisti(mevcut, u, k, simdi) -> yeniUrun(u, simdi, out)
        }

        // Tarih her aşamada sessizce oylanır
        if (!bilgi.tarihKesin) TarihBulucu.bul(k.satirlar)?.let { oylar.merge(it, 1, Int::plus) }
        when (asama) {
            Asama.AD -> adAsamasi(k, simdi, out)
            Asama.TARIH -> tarihAsamasi(simdi, out)
            Asama.BITTI -> {}
        }
        return out
    }

    /** Barkoddan gelen bilgi. Ad henüz bulunamadıysa hemen söylenir. */
    fun barkodBilgisi(marka: String?, ad: String?, icindekiler: String?, alerjenler: List<String>, simdi: Long): List<Olay> {
        val out = mutableListOf<Olay>()
        if (asamaBasi < 0) { asamaBasi = simdi; sonIpucu = simdi; sonYazi = simdi }
        if (marka != null || ad != null) {
            val u = BulunanUrun(marka, ad, true, 0f, turlu = true, kesin = true)
            if (anahtar(u) in reddedilen) return out
            val m = bilgi.urun
            val eski = barkodAdi
            when {
                m == null -> urunBulundu(u, simdi, out)
                // Aynı ambalajda ikinci bir barkod olmaz: başka ürün
                eski != null && eski != marka to ad -> yeniUrun(u, simdi, out)
                // Zayıf ad barkodla kesinleşir ya da düzeltilir
                !m.kesin -> if (UrunBulucu.ayniUrun(m, u)) bilgi = bilgi.copy(urun = m.copy(kesin = true))
                else yeniUrun(u, simdi, out, duzeltme = !araVerildi)
                // Veritabanındaki ad ambalajdakinden farklı yazılmış olabilir; söylenmiş ad değiştirilmez
                UrunBulucu.ayniUrun(m, u) -> {}
                araVerildi && m.marka != null && marka != null -> yeniUrun(u, simdi, out)
                // Aynı ürün olduğu belli değil: yanlış alerjen bilgisi vermemek için kullanılmaz
                else -> return out
            }
            barkodAdi = marka to ad
        }
        bilgi = bilgi.copy(icindekiler = icindekiler, alerjenler = alerjenler)
        if (alerjenler.isNotEmpty()) out += Olay.Soyle(Cumle.alerjen(bilgi), ekle = true)
        return out
    }

    private fun urunBulundu(u: BulunanUrun, simdi: Long, out: MutableList<Olay>, duzeltme: Boolean = false) {
        bilgi = bilgi.copy(urun = u)
        aday = null; yeniAday = null; araVerildi = false; araUzun = false
        out += Olay.Soyle((if (duzeltme) "Düzeltiyorum. " else "") + Cumle.urun(u))
        if (asama == Asama.AD) {
            asama = Asama.TARIH; asamaBasi = simdi; sonIpucu = simdi; ipucuNo = 0
        }
    }

    /** Eski ürünün tarihi ve alerjenleri yeni ada taşınmasın diye her şey baştan toplanır. */
    private fun yeniUrun(u: BulunanUrun, simdi: Long, out: MutableList<Olay>, duzeltme: Boolean = false) {
        val red = reddedilen.toSet()
        sifirla(); asamaBasi = simdi; sonIpucu = simdi
        reddedilen += red
        duzeltildi = duzeltme
        urunBulundu(u, simdi, out, duzeltme)
    }

    /** Tek karede yeterli kanıt: ön yüzde büyük yazılmış bilinen marka ile birlikte bir ürün türü. */
    private fun gucluMu(u: BulunanUrun, k: Kare) = u.marka != null && u.turlu && !UrunBulucu.arkaYuz(k) && buyukMu(u, k)
    private fun buyukMu(u: BulunanUrun, k: Kare) = u.yukseklik >= 0.025f * k.kareYuksekligi

    /** Söylenen ad zayıfsa: kanıt güçlenince kesinleştirir, eksik markayı ekler ya da yanlış adı bir kez düzeltir. */
    private fun duzelt(eski: BulunanUrun, u: BulunanUrun, k: Kare, simdi: Long, out: MutableList<Olay>) {
        if (UrunBulucu.arkaYuz(k) || !buyukMu(u, k)) return
        val g = gucluAday
        gucluAday = u
        val tekrar = g != null && UrunBulucu.ayniUrun(g, u)
        // Marka ve ad iki karede aynı okunduysa ürün türü geçmese de güçlüdür ("Eti Burçak")
        val guclu = u.kesin || (tekrar && u.marka != null && u.ad != null)
        val ayni = UrunBulucu.ayniUrun(eski, u)
        when {
            guclu && ayni -> {
                val eksikti = eski.marka == null || eski.ad == null
                bilgi = bilgi.copy(urun = u.copy(kesin = true))
                if (eksikti) out += Olay.Soyle(Cumle.urun(bilgi.urun))
            }
            guclu -> yeniUrun(u.copy(kesin = true), simdi, out, duzeltme = !araVerildi)
            ayni -> { araVerildi = false; araUzun = false }
            // Ürün kameradan çekilip başkası gösterildi
            araUzun && tekrar && u.eminlik && u.ad != null -> yeniUrun(u, simdi, out)
            // Markası bilinmeyen ürünler: çok daha büyük yazılmış bir ürün türü, yalnızca bir kez
            !duzeltildi && tekrar && u.turlu && u.yukseklik >= 1.4f * eski.yukseklik -> yeniUrun(u, simdi, out, duzeltme = true)
        }
    }

    /**
     * Başka ürüne geçildi mi? Aynı ambalajın içindekiler, yan ve arka yüzleri "yeni ürün" sanılmamalı. Bunun için:
     * - karede arka yüz yazıları ya da bilinen ürünün izi olmamalı,
     * - yeni ad ön yüzdeki gibi büyük olmalı ve art arda birkaç karede aynı okunmalı,
     * - ya iki farklı bilinen marka görülmeli ya da arada ürün kameradan çekilmiş olmalı
     *   (markası bilinmeyen yeni ürün için daha uzun ara gerekir).
     */
    private fun degisti(eski: BulunanUrun, u: BulunanUrun, k: Kare, simdi: Long): Boolean {
        val farkliMarka = eski.marka != null && u.marka != null && eski.marka != u.marka
        val buyuk = u.yukseklik >= maxOf(0.7f * eski.yukseklik, 0.025f * k.kareYuksekligi)
        if (!u.eminlik || u.ad == null || !buyuk || !(farkliMarka || araUzun || (araVerildi && u.marka != null)) || UrunBulucu.arkaYuz(k) ||
            UrunBulucu.izi(eski, k, markaYeter = eski.marka != u.marka)) {
            yeniAday = null; yeniSayisi = 0
            return false
        }
        val y = yeniAday
        yeniSayisi = if (y != null && simdi - yeniSon < 1500 && UrunBulucu.ayniUrun(y, u)) yeniSayisi + 1 else 1
        yeniAday = u; yeniSon = simdi
        return yeniSayisi >= YENI_KARE
    }

    private fun kesinTarih(): BulunanTarih? {
        val s = oylar.entries.filter { it.key.etiketli }.sortedByDescending { it.value }
        val ilk = s.firstOrNull() ?: return null
        val rakip = oylar.entries.filter { it.key.tarih != ilk.key.tarih && it.key.etiketli }.maxOfOrNull { it.value } ?: 0
        return if (ilk.value >= 2 && ilk.value >= 3 * rakip) ilk.key else null
    }

    private fun adAsamasi(k: Kare, simdi: Long, out: MutableList<Olay>) {
        val gecen = simdi - asamaBasi
        if (gecen > AD_SURESI) {
            // Ad bir türlü okunamadıysa elde olan tarih saklanmaz
            kesinTarih()?.let {
                out += Olay.Soyle("Ürün adını okuyamadım.")
                asama = Asama.TARIH; asamaBasi = simdi
                return
            }
        }
        if (simdi - sonIpucu < IPUCU_ARASI) return
        sonIpucu = simdi
        out += Olay.Ipucu(
            if (simdi - sonYazi > 3000) "Yazı göremiyorum. Ürünü kameradan bir karış uzakta tutun."
            else if (k.satirlar.isNotEmpty() && k.satirlar.maxOf { it.yukseklik } < 0.02f * k.kareYuksekligi) "Ürün adını arıyorum. Biraz yaklaştırın ya da ön yüzünü çevirin."
            else listOf("Ürün adını arıyorum. Ambalajı yavaşça çevirin.", "Ürün adını arıyorum. Birkaç saniye sabit tutun.")[ipucuNo++ % 2]
        )
    }

    private fun tarihAsamasi(simdi: Long, out: MutableList<Olay>) {
        val t = kesinTarih()
        if (t != null) {
            bilgi = bilgi.copy(tarih = t, tarihKesin = true)
            out += Olay.Soyle(Cumle.tarih(bilgi, bugun()), ekle = true)
            asama = Asama.BITTI
            return
        }
        val gecen = simdi - asamaBasi
        if (gecen > TARIH_SURESI && !belirsizSoylendi) {
            belirsizSoylendi = true
            sonIpucu = simdi
            // En çok görülen ama doğrulanamayan tarih, belirsiz olduğu söylenerek aktarılır. Arama sessizce sürer.
            oylar.entries.filter { it.value >= 2 }.maxByOrNull { it.value }?.let { bilgi = bilgi.copy(tarih = it.key.copy(etiketli = false)) }
            out += Olay.Soyle(Cumle.tarih(bilgi, bugun()) + Cumle.GONULLU, ekle = true)
            return
        }
        if (!belirsizSoylendi && simdi - sonIpucu >= IPUCU_ARASI) {
            sonIpucu = simdi
            out += Olay.Ipucu(listOf("Tarihi arıyorum. Ambalajı yavaşça çevirin.", "Tarihi arıyorum. Alt ve üst kenarları da gösterin.")[ipucuNo++ % 2])
        }
    }

    companion object {
        const val AD_SURESI = 25_000L
        const val TARIH_SURESI = 25_000L
        const val IPUCU_ARASI = 7_000L
        const val ARA = 1_200L          // bu kadar süre hiç yazı yoksa ürün kameradan çekilmiştir
        const val UZUN_ARA = 2_500L
        const val YENI_KARE = 3
    }
}

/** Kullanıcıya söylenen cümleler. */
object Cumle {
    const val GONULLU = " Bir gönüllüye sormak için yardım iste deyin."
    private val AY = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

    fun gun(t: BulunanTarih) = (if (t.sadeceAy) "" else "${t.tarih.dayOfMonth} ") + "${AY[t.tarih.monthValue - 1]} ${t.tarih.year}"

    fun urun(u: BulunanUrun?): String {
        if (u == null) return "Henüz bir ürün bulunmadı."
        val s = when {
            u.ad == null -> "Marka: ${u.marka}. Ürün adını okuyamadım."
            u.marka == null -> "Ürün: ${u.ad}."
            else -> "Ürün: ${u.ad}, Marka: ${u.marka}."
        }
        return if (u.kesin) s else "Sanırım $s"
    }

    fun tarih(b: Bilgi, bugun: LocalDate): String {
        val t = b.tarih ?: return "Son tüketim tarihini okuyamadım."
        if (!b.tarihKesin) return "Ambalajda ${gun(t)} tarihi yazıyor ama son tüketim tarihi olduğunu doğrulayamadım."
        val ad = if (t.tur == TarihTuru.TETT) "Tavsiye edilen tüketim tarihi" else "Son tüketim tarihi"
        val n = java.time.temporal.ChronoUnit.DAYS.between(bugun, t.tarih)
        val durum = when {
            n < 0 -> " Dikkat, bu tarih geçmiş."
            n == 0L -> " Dikkat, son gün bugün."
            n <= 7 -> " Dikkat, $n gün kaldı."
            else -> ""
        }
        return "$ad: ${gun(t)}.$durum"
    }

    fun alerjen(b: Bilgi) = if (b.alerjenler.isEmpty()) "Alerjen bilgisi yok. Bu, üründe alerjen olmadığı anlamına gelmez." else "Alerjen: ${b.alerjenler.joinToString(", ")}."
    fun icindekiler(b: Bilgi) = b.icindekiler?.let { "İçindekiler: $it." } ?: "İçindekiler bilgisi yok. Barkodu gösterirseniz internetten bakabilirim."
    fun hepsi(b: Bilgi, bugun: LocalDate) = if (b.urun == null && b.tarih == null) "Henüz bir ürün bulunmadı. Ürünü kameraya gösterin."
    else urun(b.urun) + " " + tarih(b, bugun)
}
