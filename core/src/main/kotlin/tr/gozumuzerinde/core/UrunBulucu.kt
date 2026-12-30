package tr.gozumuzerinde.core

/**
 * [eminlik]: marka ya da ürün türü sözlükle doğrulandı; değilse aynı ad ikinci karede de görülmeden söylenmez.
 * [turlu]: adda "gofret", "süt" gibi bir ürün türü var.
 * [kesin]: güçlü kanıt var (ön yüzde büyük yazılmış bilinen marka ve ad, ya da barkod). Kesin değilse "Sanırım" diye söylenir.
 */
data class BulunanUrun(val marka: String?, val ad: String?, val eminlik: Boolean, val yukseklik: Float,
                       val turlu: Boolean = false, val kesin: Boolean = false) {
    val metin: String get() = listOfNotNull(marka, ad).joinToString(" ")
}

/** Marka ve ürün adını yazıların boyutuna, konumuna ve sözlüğe bakarak ayırır; gereksiz metinleri eler. */
object UrunBulucu {
    // Ürün türü ve çeşit kelimeleri: hem adı doğrulamak hem OCR hatasını düzeltmek için
    private val TURLER = ("çikolata çikolatalı gofret bisküvi kraker kek süt yoğurt ayran kefir peynir kaşar labne tereyağı margarin " +
            "zeytinyağı zeytin yağı makarna spagetti erişte pirinç bulgur mercimek nohut fasulye barbunya un irmik nişasta şeker tuz karabiber çay " +
            "kahve kahvesi espresso kakao suyu gazoz kola limonata soda cips çubuk mısır lokum helva reçel bal pekmez tahin salça ketçap mayonez hardal " +
            "sirke turşu sucuk salam sosis pastırma tavuk balığı ton çorba çorbası bulyon puding krema şanti vanilin maya kabartma dondurma " +
            "deterjan deterjanı şampuan şampuanı sabun sabunu macunu kolonya çamaşır bulaşık yumuşatıcı peçete havlu mendil " +
            "bar granola müsli gevreği yulaf ezmesi kuruyemiş leblebi çekirdek fıstık fındık badem ceviz sakız şekerleme jelibon " +
            "ekmek lavaş yufka mantı pizza börek milföy baklava sütlaç meyveli içecek içeceği nektarı " +
            "salçası çikolatası bisküvisi gofreti krakeri keki sütü yoğurdu peyniri makarnası pirinci bulguru unu şekeri tuzu çayı reçeli balı sirkesi turşusu " +
            "sucuğu salamı sosisi sosu cipsi dondurması pudingi kremi losyonu mendili havlusu kağıdı").split(' ').toSet()
    private val CESITLER = ("fındıklı fıstıklı kakaolu sütlü bitter beyaz sade light tam yağlı yarım yağsız laktozsuz glutensiz kremalı muzlu çilekli " +
            "vişneli limonlu portakallı elmalı şeftalili kayısılı karamelli vanilyalı baharatlı acılı tuzlu tuzsuz susamlı cevizli bademli hindistan cevizli " +
            "süzme organik doğal klasik türk filtre granül toz küp maden meyve domates biber ayçiçek mısırözü kepekli esmer burgu kelebek fiyonk " +
            "siyah yeşil bitki ıhlamur nane demlik poşet portakal elma şeftali vişne kayısı karışık yer").split(' ').toSet()
    private val SOZLUK = (TURLER + CESITLER).associateBy { Metin.sade(it) }
    private val TUR_SADE = TURLER.map { Metin.sade(it) }.toSet()

    private val MARKALAR = listOf("Ülker", "Eti", "Torku", "Pınar", "Sütaş", "İçim", "Sek", "Danone", "Activia", "Nestle", "Nesquik", "Nescafe",
        "Tadım", "Şölen", "Kent", "Dimes", "Cappy", "Uludağ", "Erikli", "Hayat", "Damla", "Sırma", "Beypazarı", "Banvit", "Şenpiliç", "Namet", "Tat",
        "Tamek", "Tukaş", "Penguen", "Filiz", "Barilla", "Ankara Makarnası", "Nuh'un Ankara", "Oba", "Knorr", "Calve", "Hellmann's", "Lipton", "Doğadan", "Doğuş",
        "Çaykur", "Ofçay", "Algida", "Golf", "Mis", "Yörsan", "Eker", "Dost", "Muratbey", "Tahsildaroğlu", "Bahçıvan", "Komili", "Kırlangıç", "Kristal",
        "Yudum", "Orkide", "Biryağ", "Sana", "Becel", "Haribo", "Milka", "Nutella", "Kinder", "Ferrero", "Toblerone", "Oreo", "Lay's", "Ruffles",
        "Doritos", "Cheetos", "Pringles", "Patos", "Çerezza", "Pepsi", "Coca-Cola", "Fanta", "Sprite", "Yedigün", "Schweppes", "Red Bull", "Fuse Tea",
        "Superfresh", "Dardanel", "Pril", "Fairy", "Ariel", "Omo", "Persil", "Alo", "Bingo", "Domestos", "Cif", "Yumoş", "Vernel", "Selpak", "Solo",
        "Papia", "Familia", "Bizim", "Elvan", "Kervan", "Bebeto", "Panda", "Biscolata", "Halley", "Albeni", "Metro", "Çokonat", "Probis", "Tutku",
        "Browni", "Dankek", "Topkek", "Hanımeller", "Biskrem", "Petibör", "Çubuk Kraker", "Kurukahveci Mehmet Efendi", "Jacobs", "Tchibo", "Dr. Oetker",
        "Pakmaya", "Kenton", "Reis", "Yayla", "Duru", "Söke", "Sinangil", "Balparmak", "Koska", "Seyidoğlu", "Billur", "Arifoğlu", "Bağdat",
        "Peyman", "Colgate", "Signal", "Sensodyne", "Ipana", "Elidor", "Pantene", "Head & Shoulders", "Dove", "Nivea", "Arko", "Hacı Şakir", "Dalin", "First", "Falım", "Vivident")
    /** Günlük dilde de geçen markalar ("dana eti", "tat"): yalnızca satırın ilk kelimesiyse ya da büyük yazıysa marka sayılır. */
    private val GUNLUK = setOf("eti", "tat", "hayat", "bizim", "dost", "kent", "icim", "golf", "mis", "damla", "solo", "sana", "alo", "reis", "yayla",
        "duru", "kristal", "metro", "tutku", "oba", "first", "panda", "filiz", "penguen", "bagdat", "signal", "sek")
    private data class Marka(val ad: String, val parcalar: List<String>)
    private val MARKA = MARKALAR.map { Marka(it, Metin.kelimeler(Metin.sade(it))) }.sortedByDescending { it.parcalar.size }

    private val GEREKSIZ = Regex("""icindekiler|bilesenler|ingredients|alerjen|eser\s+miktar|icerebilir|sakla(yin|mak|ma\s)|muhafaza|serin\s+ve\s+kuru|buzdolab|""" +
            """uretici|uretim|imalat|ithalat|firma|adres|mahalle|\bmah\b|\bcad\b|\bsok\b|\bosb\b|organize\s+sanayi|sanayi|a\.\s?s\.|ltd|\bsti\b|\btic\b|""" +
            """\bnet\b|agirlik|enerji|besin|\bkcal\b|\bkj\b|karbonhidrat|protein|doymus|porsiyon|parti|\blot\b|seri\s+no|isletme|kayit\s+no|""" +
            """www|\.com|@|\btel\b|tuketici|musteri|danisma|mensei|gida\s+kodeksi|geri\s+donusum|hazirlan|tarif|kullanim|uyari|dikkat|icin\b|ile\s+yap""")
    /** İçindekiler listesinin başlığı görünmeyen parçaları: "palm yağı", "emülgatör (soya lesitini)". */
    private val ICERIK = Regex(""",\s*[a-z]|%\s*\d|\d\s*%|\(|\)|\be\s?\d{3}\b|\d[.,]\d+\s*(g|mg|kcal|kj)\b|lesitin|emulgator|glikoz|fruktoz|\bpalm\b|bitkisel\s+yag|aroma\s+verici|""" +
            """koruyucu|sodyum|sut\s+tozu|peynir\s?alti|kabartici|asitlik|kivam|maltodekstrin|invert|stabilizor|renklendirici|kakao\s+(yagi|kitlesi|tozu)|antioksidan""")
    /** Yalnızca ambalajın arka/yan yüzünde bulunan yazılar. */
    private val ARKA = Regex("""icindekiler|bilesenler|ingredients|alerjen|icerebilir|muhafaza|saklay|uretici|besin\s+(deger|oge)|enerji|karbonhidrat|doymus|isletme|kayit\s+no|tuketici|mensei""")
    private val TANITIM = setOf("yeni", "lezzet", "lezzeti", "lezzetli", "hediye", "kampanya", "bedava", "indirim", "ekonomik", "boy", "paket", "aile", "adet",
        "gr", "kg", "ml", "lt", "litre", "gram", "the", "and", "with", "new", "ve", "bir", "tl", "extra", "ekstra", "super", "premium", "since", "original")

    private fun gereksiz(l: Satir): Boolean {
        val s = Metin.sade(l.metin)
        return GEREKSIZ.containsMatchIn(s) || ICERIK.containsMatchIn(s) || l.metin.length > 45 || l.metin.count { it == ',' } >= 2 || TarihBulucu.tarihSatiri(l.metin)
    }

    /** Aynı bloktaki "İçindekiler" başlığından sonraki satırlar da elenir: içindeki "süt" ürün adı değildir. */
    private fun suz(satirlar: List<Satir>): List<Satir> {
        val kesik = mutableSetOf<Int>()
        return satirlar.filter { l ->
            val g = gereksiz(l)
            if (g && l.blok >= 0) kesik += l.blok
            !g && l.blok !in kesik && l.guven >= 0.3f
        }
    }

    private fun markaBul(satirlar: List<Satir>, enBuyuk: Float): Triple<String, Satir, IntRange>? {
        var iyi: Triple<String, Satir, IntRange>? = null
        for (l in satirlar) {
            val ks = Metin.kelimeler(Metin.sade(l.metin))
            for (m in MARKA) for (i in 0..ks.size - m.parcalar.size) {
                val tamam = m.parcalar.indices.all { p -> ayni(ks[i + p], m.parcalar[p]) }
                if (!tamam) continue
                if (m.parcalar.size == 1 && m.parcalar[0] in GUNLUK && !(i == 0 && (ks.size == 1 || l.yukseklik >= 0.5f * enBuyuk))) continue
                if (iyi == null || l.yukseklik > iyi!!.second.yukseklik) iyi = Triple(m.ad, l, i until i + m.parcalar.size)
            }
        }
        return iyi
    }

    /** Uzun kelimelerde bir harflik OCR hatasına izin verir; ilk harf aynı olmalı ("şeker" ≠ "Eker"). */
    private fun ayni(okunan: String, aranan: String) = okunan == aranan ||
            (aranan.length >= 6 && okunan.isNotEmpty() && okunan[0] == aranan[0] && okunan !in SOZLUK && Metin.uzaklik(okunan, aranan) <= 1)

    private fun duzelt(w: String): String {
        val s = Metin.sade(w)
        SOZLUK[s]?.let { return it }
        if (s.length < 6) return w
        return SOZLUK.entries.firstOrNull { it.key.length >= 6 && Metin.uzaklik(s, it.key) <= 1 }?.value ?: w
    }

    private fun sozlukte(w: String) = Metin.sade(w) in SOZLUK

    /** Karede arka/yan yüz yazıları var mı? Böyle bir kareden "yeni ürün" kararı verilmez. */
    fun arkaYuz(kare: Kare): Boolean = kare.satirlar.any { l -> Metin.sade(l.metin).let { ARKA.containsMatchIn(it) || ICERIK.containsMatchIn(it) } }

    /** Bilinen ürünün markası ya da adının tamamı karede yazıyor mu? Yazıyorsa hâlâ aynı ambalaja bakılıyordur. */
    fun izi(u: BulunanUrun, kare: Kare, markaYeter: Boolean): Boolean {
        val ks = kare.satirlar.flatMap { Metin.kelimeler(Metin.sade(it.metin)) }
        fun hepsi(s: String?) = s != null && Metin.kelimeler(Metin.sade(s)).let { a -> a.isNotEmpty() && a.all { k -> ks.any { yakin(k, it) } } }
        return (markaYeter && hepsi(u.marka)) || (hepsi(u.ad) && u.ad!!.length >= 5)
    }

    fun bul(kare: Kare): BulunanUrun? {
        val satirlar = suz(kare.satirlar)
        if (satirlar.isEmpty()) return null
        val enBuyuk = satirlar.maxOf { it.yukseklik }
        // Ambalajın arka yüzünde sadece küçük yazılar olur; onlardan ad çıkarılmaz
        if (kare.kareYuksekligi > 0 && enBuyuk < 0.014f * kare.kareYuksekligi) return null
        // Arka yüzde ad ancak çevresindeki yazılardan belirgin biçimde büyükse addır
        val ortanca = kare.satirlar.map { it.yukseklik }.sorted().let { it[it.size / 2] }
        if (arkaYuz(kare) && enBuyuk < 1.8f * ortanca) return null
        val marka = markaBul(satirlar, enBuyuk)

        class Aday(val kelimeler: List<String>, val satir: Satir, val puan: Float)
        val adaylar = satirlar.mapNotNull { l ->
            var ks = Metin.kelimeler(l.metin)
            if (marka != null) {
                val mk = Metin.kelimeler(Metin.sade(marka.first))
                val yer = (0..ks.size - mk.size).firstOrNull { i -> mk.indices.all { ayni(Metin.sade(ks[i + it]), mk[it]) } }
                if (yer != null) ks = ks.filterIndexed { i, _ -> i !in yer until yer + mk.size }
            }
            ks = ks.filter { w -> w.none(Char::isDigit) && Metin.sade(w) !in TANITIM }.map(::duzelt)
                .filter { w -> sozlukte(w) || (w.length >= 3 && l.guven >= 0.5f) }
            if (ks.isEmpty()) null
            else Aday(ks, l, l.yukseklik * if (ks.any { Metin.sade(it) in TUR_SADE }) 2f else if (ks.any(::sozlukte)) 1.4f else 1f)
        }
        val ust = adaylar.maxOfOrNull { it.puan }
        val secilen = adaylar.filter { it.puan >= 0.6f * ust!! }.sortedBy { it.satir.ust }
            .flatMap { it.kelimeler }.distinctBy { Metin.sade(it) }.take(5)
        val ad = if (secilen.isEmpty()) null else Metin.baslik(secilen.joinToString(" "))
        if (ad == null && marka == null) return null
        val yuk = maxOf(marka?.second?.yukseklik ?: 0f, adaylar.maxOfOrNull { it.satir.yukseklik } ?: 0f)
        // Tek başına kısa ve rastgele bir okuma ("Abc") ad değildir
        if (marka == null && secilen.none(::sozlukte) && secilen.sumOf { it.length } < 4) return null
        if (marka == null && kare.kareYuksekligi > 0 && yuk < 0.02f * kare.kareYuksekligi) return null
        val turlu = secilen.any { Metin.sade(it) in TUR_SADE }
        return BulunanUrun(marka?.first, ad, marka != null || turlu, yuk, turlu)
    }

    fun ayniUrun(a: BulunanUrun, b: BulunanUrun): Boolean {
        if (a.marka != null && b.marka != null && a.marka != b.marka) return false
        val x = Metin.kelimeler(Metin.sade(a.metin)).toSet()
        val y = Metin.kelimeler(Metin.sade(b.metin)).toSet()
        if (a.marka != null && a.marka == b.marka) {
            if (a.ad == null || b.ad == null) return true
            val p = Metin.kelimeler(Metin.sade(a.ad)).toSet(); val q = Metin.kelimeler(Metin.sade(b.ad)).toSet()
            return p.any { k -> q.any { yakin(k, it) } }
        }
        return x.any { k -> y.any { yakin(k, it) } }
    }

    private fun yakin(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 5 && Metin.uzaklik(a, b) <= 1)
}
