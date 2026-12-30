package tr.gozumuzerinde.app

import android.graphics.Point
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import tr.gozumuzerinde.core.Kare
import tr.gozumuzerinde.core.Satir
import kotlin.math.hypot

/**
 * Kamera karelerini telefonda okur (ML Kit, internet gerekmez).
 * Ambalaj ters ya da yan tutulmuş olabilir: yazı okunamıyorsa sonraki karelerde diğer yönler denenir,
 * okunan yön bulununca onunla devam edilir.
 */
class Okuyucu(
    private val kareOkundu: (Kare) -> Unit,
    private val barkodOkundu: (String) -> Unit,
    private val isikOlculdu: (Int) -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile var acik = true

    private val yazi = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val barkod = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A).build())
    private var sonKare = 0L
    private var sayac = 0
    @Volatile private var yon = 0                    // ek dönüş (derece)
    private var bosKare = 0

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(p: ImageProxy) {
        val simdi = SystemClock.elapsedRealtime()
        val resim = p.image
        if (!acik || resim == null || simdi - sonKare < ARALIK) { p.close(); return }
        sonKare = simdi
        sayac++
        if (sayac % 4 == 0) isikOlculdu(parlaklik(p))

        val don = (p.imageInfo.rotationDegrees + yon) % 360
        val girdi = InputImage.fromMediaImage(resim, don)
        val yukseklik = (if (don % 180 == 0) p.height else p.width).toFloat()
        val oku = yazi.process(girdi).addOnSuccessListener { t -> yaziGeldi(t, yukseklik) }
        // Barkod her yönde okunur; yazıyı yavaşlatmasın diye üç karede bir bakılır
        if (sayac % 3 == 0) oku.continueWithTask { barkod.process(girdi) }
            .addOnSuccessListener { l -> l.firstNotNullOfOrNull { it.rawValue }?.let(barkodOkundu) }
            .addOnCompleteListener { p.close() }
        else oku.addOnCompleteListener { p.close() }
    }

    private fun yaziGeldi(t: Text, yukseklik: Float) {
        if (!acik) return
        val satirlar = t.textBlocks.flatMapIndexed { b, blok -> blok.lines.mapNotNull { satir(it, b) } }
        // Düz (bu yönde yatay) ve anlamlı yazı var mı?
        val duz = t.textBlocks.flatMap { it.lines }.filter { kotlin.math.abs(it.angle) < 45f }.sumOf { l -> l.text.count(Char::isLetter) }
        val yan = t.textBlocks.flatMap { it.lines }.filter { kotlin.math.abs(it.angle) >= 45f }.sumOf { l -> l.text.count(Char::isLetter) }
        if (duz >= 5 && duz >= yan) bosKare = 0
        else if (++bosKare >= 2) { bosKare = 0; yon = SIRA[(SIRA.indexOf(yon) + 1) % SIRA.size] }
        kareOkundu(Kare(satirlar, yukseklik))
    }

    private fun satir(l: Text.Line, blok: Int): Satir? {
        val k = l.boundingBox ?: return null
        val c = l.cornerPoints
        // Eğik satırda kutu yüksekliği yanıltır; gerçek harf yüksekliği köşelerden alınır
        val h = if (c != null && c.size == 4) uzunluk(c[0], c[3]) else k.height().toFloat()
        return Satir(l.text, h, l.confidence.takeIf { it > 0f } ?: 0.8f, k.left.toFloat(), k.top.toFloat(), k.right.toFloat(), k.bottom.toFloat(), blok)
    }

    private fun uzunluk(a: Point, b: Point) = hypot((a.x - b.x).toFloat(), (a.y - b.y).toFloat())

    /** Ortalama parlaklık (0-255), Y düzleminden seyrek örnekle. */
    private fun parlaklik(p: ImageProxy): Int {
        val y = p.planes[0]
        val b = y.buffer
        var toplam = 0L; var n = 0
        for (r in 0 until p.height step 40) for (c in 0 until p.width step 40) {
            val i = r * y.rowStride + c * y.pixelStride
            if (i < b.limit()) { toplam += b.get(i).toInt() and 0xff; n++ }
        }
        return if (n == 0) 128 else (toplam / n).toInt()
    }

    fun kapat() { acik = false; yazi.close(); barkod.close() }

    companion object {
        private const val ARALIK = 200L
        private val SIRA = listOf(0, 180, 90, 270)
    }
}
