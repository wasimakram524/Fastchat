package com.fastchat.app

/**
 * Hindi (Devanagari) -> Hinglish (Roman letters). Approximate, rule based, offline.
 * Example: "मुझे फराज सर को हाय मैसेज करना है" -> "Mujhe pharaj sar ko hay maisej karna hai"
 */
object Translit {
    private val independent = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e"
    )
    private val matras = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॉ' to "o", 'ॅ' to "e"
    )
    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh",
        'स' to "s", 'ह' to "h", 'ळ' to "l",
        'क़' to "q", 'ख़' to "kh", 'ग़' to "g", 'ज़' to "z",
        'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f", 'य़' to "y"
    )
    private val nuktaForms = mapOf('क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")

    private const val VIRAMA = '्'
    private const val NUKTA = '़'
    private const val CANDRABINDU = 'ँ'
    private const val ANUSVARA = 'ं'
    private const val VISARGA = 'ः'

    private class Syl(var onset: String, var vowel: String, var explicit: Boolean, var suffix: String = "")

    private fun isDevanagari(c: Char) = c in 'ऀ'..'ॿ'

    fun toRoman(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '।' || c == '॥') {
                out.append('.')
                i++
            } else if (isDevanagari(c) && c !in '०'..'९') {
                var j = i
                while (j < text.length && isDevanagari(text[j]) && text[j] != '।' && text[j] != '॥') j++
                out.append(word(text.substring(i, j)))
                i = j
            } else if (c in '०'..'९') {
                out.append('0' + (c - '०'))
                i++
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun word(w: String): String {
        val units = ArrayList<Syl>()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val ind = independent[c]
            val con = consonants[c]
            if (ind != null) {
                units.add(Syl("", ind, true))
                i++
            } else if (con != null) {
                var onset: String = con
                i++
                if (i < w.length && w[i] == NUKTA) {
                    onset = nuktaForms[c] ?: con
                    i++
                }
                if (i < w.length && matras.containsKey(w[i])) {
                    units.add(Syl(onset, matras[w[i]] ?: "", true))
                    i++
                } else if (i < w.length && w[i] == VIRAMA) {
                    units.add(Syl(onset, "", true))
                    i++
                } else {
                    units.add(Syl(onset, "a", false))
                }
            } else if (c == ANUSVARA || c == CANDRABINDU) {
                if (units.isNotEmpty()) units[units.size - 1].suffix += "n"
                i++
            } else if (c == VISARGA) {
                if (units.isNotEmpty()) units[units.size - 1].suffix += "h"
                i++
            } else {
                i++
            }
        }
        // drop the "a" that Hindi does not pronounce
        for (k in units.indices) {
            val u = units[k]
            if (u.explicit) continue
            val last = k == units.size - 1
            val nextExplicitVowel = !last && units[k + 1].explicit && units[k + 1].vowel.isNotEmpty()
            if (units.size > 1 && ((last) || (k > 0 && nextExplicitVowel))) u.vowel = ""
        }
        val sb = StringBuilder()
        for (u in units) sb.append(u.onset).append(u.vowel).append(u.suffix)
        return sb.toString()
    }
}
