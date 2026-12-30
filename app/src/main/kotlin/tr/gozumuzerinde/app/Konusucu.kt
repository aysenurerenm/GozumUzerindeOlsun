package tr.gozumuzerinde.app

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Android Text-to-Speech ile Türkçe sesli okuma. Motor hazır olmadan söylenenler sıraya alınır. */
class Konusucu(baglam: Context, private val sorun: (String) -> Unit) {
    private val bekleyen = mutableListOf<Pair<String, Boolean>>()
    private var hazir = false
    private var no = 0
    private val suren = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var hiz = 1.0f
    private val tts: TextToSpeech = TextToSpeech(baglam.applicationContext) { durum -> hazirla(durum) }

    /** Motor "bitti" bildirimini kaçırsa bile takılı kalmaz: bir süre sonra motorun kendi durumuna bakılır. */
    val konusuyor: Boolean get() {
        if (suren.isEmpty()) return false
        if (SystemClock.elapsedRealtime() - sonSoz < 2000 || tts.isSpeaking) return true
        suren.clear()
        return false
    }
    private var sonSoz = 0L

    private fun hazirla(durum: Int) {
        if (durum != TextToSpeech.SUCCESS) { sorun("Telefonda sesli okuma motoru bulunamadı."); return }
        val dil = tts.setLanguage(Locale.forLanguageTag("tr-TR"))
        if (dil == TextToSpeech.LANG_MISSING_DATA || dil == TextToSpeech.LANG_NOT_SUPPORTED)
            sorun("Türkçe ses yüklü değil. Telefon ayarlarında metin okuma bölümünden Türkçe sesi indirin.")
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { suren -= id }
            @Deprecated("Deprecated in Java") override fun onError(id: String) { suren -= id }
            override fun onError(id: String, kod: Int) { suren -= id }
            override fun onStop(id: String, yarida: Boolean) { suren -= id }
        })
        hazir = true
        bekleyen.toList().also { bekleyen.clear() }.forEach { (m, e) -> soyle(m, e) }
    }

    /** [ekle] false ise süren konuşma kesilir ve metin hemen söylenir. */
    fun soyle(metin: String, ekle: Boolean = false) {
        if (!hazir) { if (!ekle) bekleyen.clear(); bekleyen += metin to ekle; return }
        val id = "k${++no}"
        if (!ekle) suren.clear()
        suren += id
        sonSoz = SystemClock.elapsedRealtime()
        val sonuc = tts.speak(metin, if (ekle) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        if (sonuc != TextToSpeech.SUCCESS) suren -= id
    }

    fun sus() { bekleyen.clear(); suren.clear(); if (hazir) tts.stop() }
    fun hizDegistir(fark: Float) { hiz = (hiz + fark).coerceIn(0.5f, 2.5f); tts.setSpeechRate(hiz) }
    fun kapat() = tts.shutdown()
}
