package tr.gozumuzerinde.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

enum class TarihTuru { SKT, TETT }

/**
 * Ambalajda bulunan tarih.
 * [etiketli]: SKT/TETT gibi bir etikete bağlı mı? Etiketsiz tarih kullanıcıya kesin bilgi gibi söylenmez.
 * [sadeceAy]: ambalajda yalnızca ay ve yıl yazıyor.
 */
data class BulunanTarih(val tarih: LocalDate, val tur: TarihTuru, val etiketli: Boolean, val sadeceAy: Boolean = false)

/** SKT / TETT tarihlerini etiketlerden, tarih biçimlerinden ve yazıların konumundan bulur. */
object TarihBulucu {
    // Desenler Metin.sade() ile sadeleştirilmiş metinde aranır.
    private val TETT = Regex("""(?<![a-z])t\s?\.?\s?e\s?\.?\s?t\s?\.?\s?t(?![a-z])|tavsiye\s+edilen\s+(son\s+)?tuketim(\s+tar\w*)?|best\s+before|(?<![a-z])bbe?(?![a-z])""")
    private val SKT = Regex("""(?<![a-z])s\s?\.?\s?k\s?\.?\s?t(?![a-z])|(?<![a-z])s\s?\.?\s?t\s?\.?\s?t(?![a-z])|son\s+tuketim(\s+tar\w*)?|son\s+kullan\w*(\s+tar\w*)?|(?<![a-z])exp(iry|ires|\.)?(?![a-z])|use\s+by""")
    private val URETIM = Regex("""(?<![a-z.])u\s?\.?\s?t(?![a-z]|\s?\.?\s?t)|uretim\s+tar\w*|imal\s+tar\w*|(?<![a-z])(prod|mfg|pkd)(?![a-z])|paketleme\s+tar\w*|dolum\s+tar\w*""")

    private const val AYLAR = "ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik"
    private const val AY_KISA = "oca|sub|mar|nis|may|haz|tem|agu|eyl|eki|kas|ara|jan|feb|apr|jun|jul|aug|sep|oct|nov|dec"
    private val AY_NO = AYLAR.split('|').withIndex().associate { it.value to it.index + 1 } +
        "oca|sub|mar|nis|may|haz|tem|agu|eyl|eki|kas|ara".split('|').withIndex().associate { it.value to it.index + 1 } +
        "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec".split('|').withIndex().associate { it.value to it.index + 1 }

    private val GUN_AY_YIL = Regex("""(?<![\d./-])(\d{1,2})\s*[./-]\s*(\d{1,2})\s*[./-]\s*(\d{4}|\d{2})(?!\d)""")
    private val YIL_AY_GUN = Regex("""(?<!\d)(20\d{2})\s*[./-]\s*(\d{1,2})\s*[./-]\s*(\d{1,2})(?!\d)""")
    private val AY_ADIYLA = Regex("""(?<!\d)(?:(\d{1,2})\s*[./ -]?\s*)?($AYLAR|$AY_KISA)\s*[./ -]?\s*(20\d{2}|\d{2})(?!\d)""")
    private val AY_YIL = Regex("""(?<![\d./-])(\d{1,2})\s*[./-]\s*(20\d{2})(?!\d|\s*[./-]\s*\d)""")
    /** Yalnızca etiketin hemen ardında: OCR noktaları kaçırınca "25 10 2027" ya da "05 2027" kalır. */
    private val BOSLUKLU = Regex("""^[\s:;.]*(\d{1,2})\s*[./ -]\s*(\d{1,2})\s*[./ -]\s*(20\d{2}|\d{2})(?!\d)""")
    private val BOSLUKLU_AY = Regex("""^[\s:;.]*(\d{1,2})\s+(20\d{2})(?!\d)""")

    private data class Ham(val tarih: LocalDate, val sadeceAy: Boolean, val bas: Int, val son: Int)

    /** Çoğu rakam olan parçalarda OCR'ın karıştırdığı harfleri düzeltir: "2O.l2.2O26" → "20.12.2026". */
    internal fun rakamDuzelt(s: String): String = Regex("\\S+").replace(s) { m ->
        val t = m.value
        val harfRakam = t.count { it.isLetterOrDigit() }
        val rakam = t.count { it.isDigit() }
        if (rakam < 1 || rakam * 2 < harfRakam || Regex(AY_KISA).containsMatchIn(t)) t
        else t.map { RAKAM[it] ?: it }.joinToString("")
    }

    private val RAKAM = mapOf('o' to '0', 'q' to '0', 'd' to '0', 'i' to '1', 'l' to '1', '|' to '1', '!' to '1',
        's' to '5', 'b' to '8', 'z' to '2', 'g' to '9', ',' to '.')

    private fun gun(g: Int, a: Int, yil: Int): LocalDate? {
        val y = if (yil < 100) yil + 2000 else yil
        if (y !in 2015..2045) return null
        return try { LocalDate.of(y, a, g) } catch (_: DateTimeException) { null }
    }

    private fun aySonu(a: Int, yil: Int): LocalDate? {
        val y = if (yil < 100) yil + 2000 else yil
        if (y !in 2015..2045 || a !in 1..12) return null
        return YearMonth.of(y, a).atEndOfMonth()
    }

    private fun tarihler(s: String): List<Ham> {
        val out = mutableListOf<Ham>()
        fun ekle(d: LocalDate?, ay: Boolean, r: IntRange) {
            if (d != null && out.none { it.bas <= r.last && r.first < it.son }) out += Ham(d, ay, r.first, r.last + 1)
        }
        for (m in YIL_AY_GUN.findAll(s)) { val (y, a, g) = m.destructured; ekle(gun(g.toInt(), a.toInt(), y.toInt()), false, m.range) }
        for (m in GUN_AY_YIL.findAll(s)) { val (g, a, y) = m.destructured; ekle(gun(g.toInt(), a.toInt(), y.toInt()), false, m.range) }
        for (m in AY_ADIYLA.findAll(s)) {
            val (g, a, y) = m.destructured
            val ay = AY_NO.getValue(a)
            if (g.isEmpty()) { if (y.length == 4) ekle(aySonu(ay, y.toInt()), true, m.range) }
            else ekle(gun(g.toInt(), ay, y.toInt()), false, m.range)
        }
        for (m in AY_YIL.findAll(s)) { val (a, y) = m.destructured; ekle(aySonu(a.toInt(), y.toInt()), true, m.range) }
        return out.sortedBy { it.bas }
    }

    private fun etiketArdi(s: String): Ham? {
        BOSLUKLU.find(s)?.let { m ->
            val (g, a, y) = m.destructured
            gun(g.toInt(), a.toInt(), y.toInt())?.let { return Ham(it, false, m.range.first, m.range.last + 1) }
        }
        BOSLUKLU_AY.find(s)?.let { m ->
            val (a, y) = m.destructured
            aySonu(a.toInt(), y.toInt())?.let { return Ham(it, true, m.range.first, m.range.last + 1) }
        }
        return null
    }

    private data class Etiket(val tur: TarihTuru?, val bas: Int, val son: Int)   // tur == null: üretim tarihi

    private fun etiketler(s: String): List<Etiket> {
        val out = mutableListOf<Etiket>()
        fun ekle(r: Regex, t: TarihTuru?) = r.findAll(s).forEach { m ->
            if (out.none { it.bas <= m.range.last && m.range.first < it.son }) out += Etiket(t, m.range.first, m.range.last + 1)
        }
        ekle(TETT, TarihTuru.TETT); ekle(SKT, TarihTuru.SKT); ekle(URETIM, null)
        return out.sortedBy { it.bas }
    }

    fun etiketVar(s: String): Boolean = etiketler(Metin.sade(s)).isNotEmpty()

    /** Satırda tarih etiketi ya da tarih geçiyor mu? Ürün adı ararken böyle satırlar elenir. */
    fun tarihSatiri(s: String): Boolean = Metin.sade(s).let { etiketler(it).isNotEmpty() || tarihler(rakamDuzelt(it)).isNotEmpty() }

    fun bul(metin: String): BulunanTarih? =
        bul(metin.lines().mapIndexed { i, t -> Satir(t, 10f, 1f, 0f, i * 14f, 100f, i * 14f + 10f) })

    fun bul(satirlar: List<Satir>): BulunanTarih? {
        data class S(val satir: Satir, val metin: String, val etiketler: List<Etiket>, val tarihler: List<Ham>)
        data class Yer(val s: S, val e: Etiket)

        val ss = satirlar.map { l -> rakamDuzelt(Metin.sade(l.metin)).let { S(l, it, etiketler(it), tarihler(it)) } }
        val bagli = mutableListOf<Pair<BulunanTarih?, Ham>>()     // ilk == null: üretim tarihi
        val bos = mutableListOf<Yer>()

        // 1) Etiketle aynı satırdaki tarih. Yan yana etiketler ("ÜT/SKT: a b") sırayla tarihlerle eşleşir.
        for (s in ss) {
            var i = 0
            while (i < s.etiketler.size) {
                var j = i
                val sonra = { k: Int -> s.etiketler.getOrNull(k + 1)?.bas ?: s.metin.length }
                fun tarihAraligi(k: Int) = s.tarihler.filter { it.bas >= s.etiketler[k].son && it.bas < sonra(k) }
                while (j < s.etiketler.lastIndex && tarihAraligi(j).isEmpty()) j++
                val grup = s.etiketler.subList(i, j + 1)
                val ds = tarihAraligi(j).ifEmpty {
                    listOfNotNull(etiketArdi(s.metin.substring(s.etiketler[j].son, sonra(j))))
                }
                if (ds.isEmpty()) grup.forEach { bos += Yer(s, it) }
                else if (ds.size >= grup.size) grup.forEachIndexed { k, e -> bagli += sonuc(e, ds[k]) to ds[k] }
                else grup.last().let { e -> bagli += sonuc(e, ds[0]) to ds[0] }
                i = j + 1
            }
        }
        val kullanilan = bagli.map { it.second.tarih }.toMutableSet()

        // 2) Etiket ayrı satırda: tarih sağında ya da altında olabilir.
        val serbest = ss.filter { it.etiketler.isEmpty() }.flatMap { s -> s.tarihler.map { s to it } }
            .filter { it.second.tarih !in kullanilan }.toMutableList()
        // Üretim ve son tüketim etiketleri yan yana/alt alta boşsa en yakınlar sırayla eşlenir
        for (y in bos.sortedWith(compareBy({ it.s.satir.ust }, { it.e.bas }))) {
            val l = y.s.satir
            val h = l.yukseklik.coerceAtLeast(1f)
            // Tarih parçalara bölünmüş olabilir: "SKT: 15" / "11.2028" ya da "SKT:" / "25" / "10" / "2027"
            val kalan = y.s.metin.substring(y.e.son)
            val kuyruk = ss.filter { it !== y.s && it.satir.ust >= l.ust - h * 0.5f && it.satir.ust - l.alt < 5f * h && it.etiketler.isEmpty() }
                .sortedBy { it.satir.ust }.takeWhile { it.metin.any(Char::isDigit) }.joinToString(" ") { it.metin }
            val parcali = etiketArdi("$kalan $kuyruk".take(40))
            if (parcali != null && !parcali.sadeceAy && kalan.any(Char::isDigit)) {
                bagli += sonuc(y.e, parcali) to parcali
                continue
            }
            val en = serbest.mapNotNull { a ->
                val t = a.first.satir
                val ortusme = minOf(l.alt, t.alt) - maxOf(l.ust, t.ust)
                val sagda = ortusme > 0.4f * minOf(l.alt - l.ust, t.alt - t.ust) && t.sol >= l.sol
                val altta = t.ust >= l.ust && t.ust - l.alt < 3f * h && minOf(l.sag, t.sag) > maxOf(l.sol, t.sol) - 2 * h
                if (sagda) a to maxOf(0f, t.sol - l.sag) * 0.5f
                else if (altta) a to maxOf(0f, t.ust - l.alt) + kotlin.math.abs(t.sol - l.sol) * 0.2f + a.second.bas * 0.1f
                else null
            }.minByOrNull { it.second }?.first
            if (en != null) {
                serbest.remove(en)
                bagli += sonuc(y.e, en.second) to en.second
            } else if (parcali != null) bagli += sonuc(y.e, parcali) to parcali
        }

        val son = bagli.mapNotNull { it.first }
        val uretim = bagli.filter { it.first == null }.map { it.second.tarih }
        if (son.isNotEmpty()) {
            val t = son.maxBy { it.tarih }
            // Son tüketim üretimden önce olamaz: okuma ya da eşleme yanlıştır, kesin söylenmez
            return if (uretim.any { it > t.tarih }) t.copy(etiketli = false) else t
        }
        // 3) Etiket yok: en ileri tarih, "doğrulanamadı" olarak
        return serbest.filter { it.second.tarih !in uretim }.maxByOrNull { it.second.tarih }
            ?.let { BulunanTarih(it.second.tarih, TarihTuru.SKT, false, it.second.sadeceAy) }
    }

    private fun sonuc(e: Etiket, h: Ham): BulunanTarih? = e.tur?.let { BulunanTarih(h.tarih, it, true, h.sadeceAy) }
}
