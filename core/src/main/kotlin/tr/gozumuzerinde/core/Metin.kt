package tr.gozumuzerinde.core

/** OCR'ın okuduğu bir satır: metin, harf yüksekliği (piksel), güven (0-1), konum ve ait olduğu blok. */
data class Satir(
    val metin: String,
    val yukseklik: Float,
    val guven: Float = 1f,
    val sol: Float = 0f,
    val ust: Float = 0f,
    val sag: Float = 0f,
    val alt: Float = 0f,
    val blok: Int = -1,
)

/** Bir kamera karesinde okunan her şey. */
data class Kare(val satirlar: List<Satir>, val kareYuksekligi: Float)

object Metin {
    /** Türkçe küçük harf: I→ı, İ→i. */
    fun kucuk(s: String): String = s.replace('I', 'ı').replace('İ', 'i').lowercase()

    /** Türkçe karakterleri sadeleştirir: "ÇİKOLATALI" ve "Cikolatali" aynı görünür. OCR noktaları sık kaçırır. */
    fun sade(s: String): String = buildString {
        for (c in kucuk(s)) append(
            when (c) {
                'ç' -> 'c'; 'ğ' -> 'g'; 'ı' -> 'i'; 'ö' -> 'o'; 'ş' -> 's'; 'ü' -> 'u'
                'â' -> 'a'; 'î' -> 'i'; 'û' -> 'u'; 'é', 'è', 'ê' -> 'e'
                '\u0307' -> continue
                else -> c
            }
        )
    }

    fun baslik(s: String): String = s.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { w ->
        val ilk = when (w[0]) { 'i' -> "İ"; 'ı' -> "I"; else -> w[0].uppercase() }
        ilk + kucuk(w.substring(1))
    }

    fun kelimeler(s: String): List<String> = Regex("[\\p{L}\\p{N}]+").findAll(s).map { it.value }.toList()

    /** Düzenleme uzaklığı (Levenshtein). */
    fun uzaklik(a: String, b: String): Int {
        var onceki = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val simdi = IntArray(b.length + 1)
            simdi[0] = i
            for (j in 1..b.length) {
                val degis = onceki[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                simdi[j] = minOf(degis, onceki[j] + 1, simdi[j - 1] + 1)
            }
            onceki = simdi
        }
        return onceki[b.length]
    }
}
