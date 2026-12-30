package tr.gozumuzerinde.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Sesli komut dinleme. Her [basla] tek bir söz dinler; sürekli dinlemeyi [AnaEkran] yeniden başlatarak sağlar.
 * [sonuc]: tanınan seçenekler. [hata]: SpeechRecognizer hata kodu.
 */
class Dinleyici(private val baglam: Context, private val sonuc: (List<String>) -> Unit, private val hata: (Int) -> Unit) : RecognitionListener {
    private var t: SpeechRecognizer? = null
    private var sozBasi = 0L
    var dinliyor = false; private set

    val varMi get() = SpeechRecognizer.isRecognitionAvailable(baglam)
    /** Kullanıcı şu an konuşuyor mu? Gürültülü yerde takılmasın diye en çok 4 saniye sayılır. */
    val sozSuruyor get() = dinliyor && sozBasi > 0 && SystemClock.elapsedRealtime() - sozBasi < 4000

    fun basla() {
        val r = t ?: SpeechRecognizer.createSpeechRecognizer(baglam).also { it.setRecognitionListener(this); t = it }
        sozBasi = 0
        dinliyor = true
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, baglam.packageName)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
    }

    /** Dinlemeyi sonucunu beklemeden keser (uygulama konuşacağı zaman). */
    fun birak() { if (dinliyor) { dinliyor = false; t?.cancel() } }

    fun kapat() { dinliyor = false; t?.destroy(); t = null }

    override fun onResults(b: Bundle) {
        if (!dinliyor) return
        dinliyor = false
        sonuc(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty())
    }

    override fun onError(kod: Int) {
        if (!dinliyor) return
        dinliyor = false
        // Takılan tanıyıcı bir sonraki dinlemede yeniden kurulur
        if (kod != SpeechRecognizer.ERROR_NO_MATCH && kod != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) { t?.destroy(); t = null }
        hata(kod)
    }

    override fun onBeginningOfSpeech() { sozBasi = SystemClock.elapsedRealtime() }
    override fun onReadyForSpeech(b: Bundle?) {}
    override fun onRmsChanged(v: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(b: Bundle?) {}
    override fun onEvent(t: Int, b: Bundle?) {}
}
