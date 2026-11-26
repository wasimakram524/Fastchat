package com.fastchat.app

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

data class Lang(val code: String, val name: String, val native: String, val speech: String)

object Langs {
    val all = listOf(
        Lang("hi", "Hindi", "हिंदी", "hi-IN"),
        Lang("kn", "Kannada", "ಕನ್ನಡ", "kn-IN"),
        Lang("te", "Telugu", "తెలుగు", "te-IN"),
        Lang("ta", "Tamil", "தமிழ்", "ta-IN"),
        Lang("mr", "Marathi", "मराठी", "mr-IN"),
        Lang("ur", "Urdu", "اردو", "ur-IN"),
        Lang("bn", "Bengali", "বাংলা", "bn-IN"),
        Lang("gu", "Gujarati", "ગુજરાતી", "gu-IN"),
        Lang("en", "English", "English", "en-IN")
    )

    fun indexOf(code: String): Int = all.indexOfFirst { it.code == code }.let { if (it < 0) 0 else it }
}

/** Free on-device translation (Google ML Kit). Language packs download once, then work offline. */
object Translate {
    private val cache = HashMap<String, Translator>()
    private val ready = HashSet<String>()

    private fun client(src: String, dst: String): Translator =
        cache.getOrPut("$src>$dst") {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(src)
                    .setTargetLanguage(dst)
                    .build()
            )
        }

    /** cb(result, error) is always called on the main thread. */
    fun run(text: String, src: String, dst: String, cb: (String?, String?) -> Unit) {
        if (src == dst || text.isBlank()) {
            cb(text, null)
            return
        }
        val key = "$src>$dst"
        val c = client(src, dst)
        val go = {
            c.translate(text)
                .addOnSuccessListener { cb(it, null) }
                .addOnFailureListener { e -> cb(null, e.message ?: "Translation failed") }
        }
        if (ready.contains(key)) {
            go() // model already on the phone: translate straight away
            return
        }
        c.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                ready.add(key)
                go()
            }
            .addOnFailureListener {
                cb(null, "Language pack needs internet to download once.")
            }
    }

    /** Downloads the model for a pair so later use works offline. */
    fun prefetch(src: String, dst: String, cb: (Boolean) -> Unit) {
        client(src, dst).downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                ready.add("$src>$dst")
                cb(true)
            }
            .addOnFailureListener { cb(false) }
    }
}
