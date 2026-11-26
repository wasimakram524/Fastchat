package com.fastchat.app

/**
 * Turns what was heard into the 5 output modes:
 * 0 Neutral, 1 Casual, 2 Formal, 3 Hinglish (Hindi in Roman letters), 4 हिंदी.
 */
class Converter(private val srcCode: String) {
    var transcript = ""
        private set
    private var english: String? = null
    private var hindiText: String? = null

    /** Step 1: get English from the spoken text. cb(null) = ok, cb(message) = error. */
    fun prepare(text: String, cb: (String?) -> Unit) {
        transcript = text
        english = null
        hindiText = null
        if (srcCode == "en") {
            english = text
            cb(null)
            return
        }
        Translate.run(text, srcCode, "en") { r, err ->
            if (r != null) {
                english = r
                cb(null)
            } else {
                cb(err ?: "Translation failed")
            }
        }
    }

    /** Text to read an event from: Hindi and English are parsed as spoken, other languages via English. */
    fun calendarSource(): String =
        if (srcCode == "hi" || srcCode == "en") transcript else (english ?: transcript)

    /** Step 2: cb(text, error). Called on the main thread. */
    fun render(mode: Int, cb: (String?, String?) -> Unit) {
        val eng = english
        if (eng == null) {
            cb(null, "Nothing heard yet")
            return
        }
        when (mode) {
            0 -> cb(ToneStyler.neutral(eng), null)
            1 -> cb(ToneStyler.casual(eng), null)
            2 -> cb(ToneStyler.formal(eng), null)
            else -> withHindi { dev, err ->
                if (dev == null) {
                    cb(null, err)
                } else if (mode == 4) {
                    cb(dev, null)
                } else {
                    cb(ToneStyler.tidy(Translit.toRoman(dev)), null)
                }
            }
        }
    }

    private fun withHindi(cb: (String?, String?) -> Unit) {
        val cached = hindiText
        if (cached != null) {
            cb(cached, null)
            return
        }
        if (srcCode == "hi") {
            val t = transcript.trim()
            hindiText = t
            cb(t, null)
            return
        }
        Translate.run(english ?: "", "en", "hi") { r, err ->
            if (r != null) {
                hindiText = r
                cb(r, null)
            } else {
                cb(null, err ?: "Translation failed")
            }
        }
    }
}
