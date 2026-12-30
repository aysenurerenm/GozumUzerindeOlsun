package tr.gozumuzerinde.core

import java.time.LocalDate
import kotlin.test.*

private fun d(y: Int, a: Int, g: Int) = LocalDate.of(y, a, g)
/** Alt alta dizilmiş satırlardan kare: metin to yükseklik. */
private fun kare(vararg s: Pair<String, Int>, blok: Boolean = false): Kare {
    var y = 100f
    return Kare(s.map { (t, h) -> Satir(t, h.toFloat(), .9f, 100f, y, 100f + t.length * h * .5f, y + h, if (blok) 1 else -1).also { y += h * 1.4f } }, 1920f)
}

class TarihTest {
    @Test fun bicimler() {
        val c = mapOf(
            "TETT 05/03/27" to d(2027, 3, 5), "Son Tüketim Tarihi: 7-11-2026" to d(2026, 11, 7),
            "Tavsiye edilen tüketim tarihi 06.2027" to d(2027, 6, 30), "EXP 12/2026" to d(2026, 12, 31),
            "SON TÜKETİM TARİHİ: 15 ARALIK 2026" to d(2026, 12, 15), "S.K.T 18/03/26" to d(2026, 3, 18),
            "SKT: 2O.l2.2O26" to d(2026, 12, 20), "SKT: 25 10 2027" to d(2027, 10, 25), "SKT 2027.04.09" to d(2027, 4, 9),
            "Son Tüketim Tarihi: 15\n11.2028" to d(2028, 11, 15), "SKT:\n25\n10\n2027" to d(2027, 10, 25), "SKT: 12 MAR 2027" to d(2027, 3, 12),
            "T.E.T.T.: 01.02.2027" to d(2027, 2, 1), "STT: 01.02.2027" to d(2027, 2, 1), "SKT:05 2027 L2611" to d(2027, 5, 31),
        )
        for ((t, w) in c) TarihBulucu.bul(t).let { assertEquals(w, it?.tarih, t); assertTrue(it!!.etiketli, t) }
    }
    @Test fun turAyrimi() {
        assertEquals(TarihTuru.TETT, TarihBulucu.bul("TETT: 01.02.2027")!!.tur)
        assertEquals(TarihTuru.SKT, TarihBulucu.bul("SKT: 01.02.2027")!!.tur)
    }
    @Test fun uretimTarihiSkipiSoylenmez() {
        assertEquals(d(2026, 12, 20), TarihBulucu.bul("Ü.T: 01.12.2026\nS.K.T: 20.12.2026")!!.tarih)
        assertEquals(d(2027, 2, 2), TarihBulucu.bul("ÜT/SKT: 01.01.2026 02.02.2027")!!.tarih)
        assertEquals(d(2027, 2, 2), TarihBulucu.bul("Üretim Tarihi: 01.01.2026 Son Tüketim Tarihi: 02.02.2027")!!.tarih)
        assertNull(TarihBulucu.bul("Üretim Tarihi: 01.01.2026"))
    }
    @Test fun etiketUstteTarihlerAltta() {
        val s = listOf(
            Satir("Üretim Tarihi", 20f, 1f, 100f, 100f, 300f, 120f), Satir("Son Tüketim Tarihi", 20f, 1f, 400f, 100f, 650f, 120f),
            Satir("05.01.2026", 20f, 1f, 100f, 130f, 260f, 150f), Satir("05.01.2027", 20f, 1f, 400f, 130f, 560f, 150f))
        assertEquals(BulunanTarih(d(2027, 1, 5), TarihTuru.SKT, true), TarihBulucu.bul(s))
    }
    @Test fun etiketsizTarihKesinDegil() = assertFalse(TarihBulucu.bul("L123 05.03.2027 14:22")!!.etiketli)
    @Test fun tarihOlmayanlar() {
        for (t in listOf("Net 500 g", "SKT: 12.05.1987", "SKT kapak üzerindedir", "Tel: 0212 555 20 27", "8690504012345", "SKT 31.02.2027", "% 3.5 yağ"))
            assertNull(TarihBulucu.bul(t)?.takeIf { it.etiketli }, t)
    }
}

class UrunTest {
    private fun bul(vararg s: Pair<String, Int>) = UrunBulucu.bul(kare(*s))
    @Test fun markaVeAdAyrilir() {
        bul("ÜLKER" to 90, "Çikolatalı Gofret" to 70, "36 g" to 30)!!.let { assertEquals("Ülker", it.marka); assertEquals("Çikolatalı Gofret", it.ad); assertTrue(it.eminlik) }
        bul("Pınar Tam Yağlı Süt" to 60, "1 L" to 40)!!.let { assertEquals("Pınar", it.marka); assertEquals("Tam Yağlı Süt", it.ad) }
        bul("eti" to 120, "BURÇAK" to 100, "Bisküvi" to 50)!!.let { assertEquals("Eti", it.marka); assertEquals("Burçak Bisküvi", it.ad) }
        bul("Dr. Oetker" to 60, "PUDING" to 70, "Kakaolu" to 60)!!.let { assertEquals("Dr. Oetker", it.marka); assertEquals("Puding Kakaolu", it.ad) }
    }
    @Test fun ocrHatasiDuzelir() = assertEquals("Çikolatalı Gofret", bul("CIKOLATALI GOFRET" to 70)!!.ad)
    @Test fun sekerEkerDegil() = assertNull(bul("Toz Şeker" to 80)!!.marka)
    @Test fun gunlukKelimeMarkaDegil() = assertNull(bul("Dana Eti Sucuk" to 80)!!.marka)
    @Test fun arkaYuzdenAdCikmaz() {
        assertNull(UrunBulucu.bul(kare("İçindekiler: Buğday unu, şeker, süt tozu," to 40, "kakao yağı fındık" to 40, blok = true)))
        assertNull(bul("Serin ve kuru yerde saklayınız" to 40, "SKT: 01.02.2027" to 40, "Net 500 g" to 40))
        assertNull(bul("kakao yağı" to 12))
    }
}

class TaramaTest {
    private val bugun = d(2026, 12, 29)
    private val t = Tarama { bugun }
    private val on = kare("ÜLKER" to 90, "Çikolatalı Gofret" to 70)
    private val arka = kare("SKT: 15.03.2027" to 40)
    private fun soz(o: List<Olay>) = o.filterIsInstance<Olay.Soyle>().map { it.metin }

    @Test fun onceAdSonraTarih() {
        // Tarih önce görülse bile ad söylenmeden tarihten söz edilmez
        assertEquals(emptyList(), t.kare(arka, 0)); assertEquals(emptyList(), t.kare(arka, 300))
        assertEquals(listOf("Ürün: Çikolatalı Gofret, Marka: Ülker.", "Son tüketim tarihi: 15 Mart 2027."), soz(t.kare(on, 600)))
        assertEquals(Tarama.Asama.BITTI, t.asama)
    }
    @Test fun adBulunduguKaredeSoylenir() = assertEquals(listOf("Ürün: Çikolatalı Gofret, Marka: Ülker."), soz(t.kare(on, 0)))
    @Test fun ayniUrunTekrarSoylenmez() {
        t.kare(on, 0)
        for (i in 1..10) assertEquals(emptyList(), soz(t.kare(on, i * 300L)))
    }
    @Test fun adsizkenIpucuTarihtenSozEtmez() {
        val bos = Kare(emptyList(), 1920f)
        val o = (0..80).flatMap { t.kare(if (it % 2 == 0) bos else kare("SKT: 15.03.2027" to 40).takeIf { _ -> false } ?: bos, it * 300L) }
        assertTrue(o.isNotEmpty()); assertTrue(o.none { "arih" in it.toString() })
    }
    @Test fun tekKareyleTarihKesinlesmez() {
        t.kare(on, 0)
        assertEquals(emptyList(), soz(t.kare(arka, 300)))
        assertEquals(listOf("Son tüketim tarihi: 15 Mart 2027."), soz(t.kare(arka, 600)))
    }
    @Test fun celisenTarihSoylenmez() {
        t.kare(on, 0)
        val o = (1..6).flatMap { t.kare(kare((if (it % 2 == 0) "SKT: 15.03.2027" else "SKT: 15.08.2027") to 40), it * 300L) }
        assertEquals(emptyList(), soz(o))
    }
    @Test fun dogrulanamayanTarihBelirtilir() {
        t.kare(on, 0)
        val o = (1..100).flatMap { t.kare(kare("L42 15.03.2027" to 40), it * 300L) }
        assertEquals(listOf("Ambalajda 15 Mart 2027 tarihi yazıyor ama son tüketim tarihi olduğunu doğrulayamadım."), soz(o))
    }
    @Test fun tarihYoksaSoylenir() {
        t.kare(on, 0)
        assertEquals(listOf("Son tüketim tarihini okuyamadım."), soz((1..200).flatMap { t.kare(on, it * 300L) }))
    }
    @Test fun baskaUruneGecilir() {
        t.kare(on, 0); t.kare(arka, 300); t.kare(arka, 600)
        val yeni = kare("Pınar" to 90, "Süt" to 80)
        assertEquals(listOf("Ürün: Süt, Marka: Pınar."), soz(t.kare(yeni, 900) + t.kare(yeni, 1200)))
        assertNull(t.bilgi.tarih)     // eski ürünün tarihi yeni ürüne taşınmaz
    }
    @Test fun gecmisTarihUyarir() {
        t.kare(on, 0); val g = kare("SKT: 01.12.2026" to 40)
        t.kare(g, 300)
        assertEquals("Son tüketim tarihi: 1 Aralık 2026. Dikkat, bu tarih geçmiş.", soz(t.kare(g, 600)).single())
    }
    @Test fun sozluktekiOlmayanAdIkinciKarede() {
        val k = kare("Karamba" to 100)
        assertEquals(emptyList(), soz(t.kare(k, 0))); assertEquals(listOf("Ürün: Karamba."), soz(t.kare(k, 300)))
    }
    @Test fun barkodAdiHemenSoylenir() = assertEquals("Ürün: Sütlü Kek, Marka: Eti.", soz(t.barkodBilgisi("Eti", "Sütlü Kek", null, listOf("süt"), 0)).first())
}

class KomutTest {
    @Test fun cozulur() {
        val c = mapOf("Tekrar oku" to Komut.TEKRAR_OKU, "yeniden tara" to Komut.TARA, "görüntü tara" to Komut.TARA, "son kullanma tarihi ne" to Komut.TARIH,
            "ışığı aç" to Komut.ISIK_AC, "ışığı kapat" to Komut.ISIK_KAPAT, "taramayı durdur" to Komut.DUR, "bu ürün ne" to Komut.URUN,
            "daha yavaş konuş" to Komut.YAVAS, "uygulamayı kapat" to Komut.KAPAT, "içindekiler" to Komut.ICINDEKILER, "hangi komutlar var" to Komut.YARDIM, "ALERJEN" to Komut.ALERJEN)
        for ((s, k) in c) assertEquals(k, Komut.coz(s), s)
        assertNull(Komut.coz("merhaba"))
    }
}
