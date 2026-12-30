package tr.gozumuzerinde.core

enum class Komut(private val desen: String) {
    // Sıra önemli: "yeniden tara" ile "taramayı durdur" gibi ifadeler önce daha özel desene uymalı
    ARAMA_BITIR("\\b(aramayi|gorusmeyi|cagriyi)\\s+(bitir|kapat|sonlandir|durdur|iptal)|vazgec|iptal\\s+et"),
    GONULLU("gonullu|yardim\\s+(iste|et|lazim)|yardima|goruntulu|\\b(aramayi|gorusmeyi)\\s+baslat|imdat|^yardim$"),
    DINLEME("dinlemeyi\\s+(durdur|kapat|birak)|beni\\s+dinleme"),
    YANLIS("yanlis|hatali|(bu|o|oyle)\\s+degil"),
    YAVAS("yavas"), HIZLI("hizli|hizlan"),
    ISIK_KAPAT("(isig?k?i?|fener\\w*|flas\\w*)\\s+(kapat|sondur)"), ISIK_AC("isik|isigi|fener|flas"),
    KOMUTLAR("komut|ne\\s+diyebil|nasil\\s+kullan"),
    DUR("durdur|\\bdur\\b|bekle|sus"),
    TEKRAR_OKU("tekrar\\s+(oku|soyle)|bir\\s+daha\\s+(oku|soyle)|yeniden\\s+oku"),
    TARA("tara|basla|yeni\\s+urun|baska\\s+urun|devam"),
    TARIH("tarih|\\bskt\\b|tett|bozul|gecmis\\s+mi"),
    ALERJEN("alerj"), ICINDEKILER("icindekiler|icinde\\s+ne"),
    URUN("urun|marka|bu\\s+ne|adi\\s+ne"), KAPAT("uygulamayi\\s+kapat|uygulamadan\\s+cik");

    private val re = Regex(desen)

    companion object {
        fun coz(soz: String): Komut? = Metin.sade(soz).let { s -> entries.firstOrNull { it.re.containsMatchIn(s) } }
        /**
         * Uygulama sürekli dinlerken çevredeki konuşmalar komut sanılmasın: yalnızca kısa sözler kabul edilir.
         * TalkBack'in okuduğu düğme adları ("Yeniden tara, düğme") da elenir.
         */
        fun cozOrtamda(sozler: List<String>): Komut? = coz(sozler.filter { s ->
            val k = Metin.kelimeler(Metin.sade(s))
            k.size <= 4 && k.none { it.startsWith("dugme") || it == "dokunun" }
        })

        /** Tanıyıcının önerdiği seçeneklerden ilk anlaşılanı. */
        fun coz(sozler: List<String>): Komut? = sozler.firstNotNullOfOrNull { coz(it) }
    }
}
