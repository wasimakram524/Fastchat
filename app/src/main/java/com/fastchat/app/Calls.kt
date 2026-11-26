package com.fastchat.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class Contact(val name: String, val number: String)

/** Finds the name in a spoken call command, like "Call Ibrahim" or "फराज सर को कॉल करो". */
object CallParser {
    private val verbs = setOf("call", "phone", "dial", "ring", "कॉल", "काल", "कॉल्", "फोन", "फ़ोन", "डायल")
    private val fillers = setOf(
        "karo", "kar", "karna", "kare", "karein", "lagao", "laga", "lagana", "milao", "mila",
        "please", "plz", "pls", "to", "ko", "ek", "zara", "now", "abhi",
        "करो", "कर", "करना", "करें", "करे", "लगाओ", "लगा", "लगाना", "मिलाओ", "मिला",
        "को", "एक", "ज़रा", "जरा", "अभी", "प्लीज", "प्लीज़", "तो"
    )
    private val notNames = setOf(
        "me", "you", "him", "her", "them", "us", "back", "later", "tomorrow", "today", "tonight",
        "मुझे", "तुम", "आप", "कल", "आज", "बाद", "वापस", "उसको", "उसे"
    )

    private fun clean(text: String): List<String> =
        text.trim().split(Regex("\\s+")).map { it.trim(',', '.', '!', '?', '।') }.filter { it.isNotEmpty() }

    /** The name to look for, or null when there is no call word. */
    fun parse(text: String): String? {
        val toks = clean(text)
        val vi = toks.indexOfFirst { it.lowercase() in verbs }
        if (vi < 0) return null
        val after = toks.drop(vi + 1).dropWhile { it.lowercase() in fillers }.takeWhile { it.lowercase() !in fillers }
        val before = toks.take(vi).filter { it.lowercase() !in fillers }
        val name = (if (after.isNotEmpty()) after else before).joinToString(" ")
        return if (name.isBlank()) null else name
    }

    /** True when the whole sentence is a call command, so the card can open on the Call tab by itself. */
    fun isCommand(text: String): Boolean {
        val toks = clean(text)
        val vi = toks.indexOfFirst { it.lowercase() in verbs }
        if (vi < 0) return false
        val name = parse(text) ?: return false
        val nameToks = name.split(" ")
        if (nameToks.size > 3 || nameToks.any { it.lowercase() in notNames }) return false
        val leading = toks.take(vi).all { it.lowercase() in fillers }
        val trailing = toks.drop(vi + 1).any { it.lowercase() in fillers }
        return leading || (vi > 0 && trailing)
    }
}

/** Phone contacts and name matching. Works with Hindi and English spellings. */
object Contacts {
    private val honorifics = setOf(
        "sir", "madam", "maam", "ma'am", "mam", "bhai", "bhaiya", "ji", "sahab", "saab", "sahib",
        "uncle", "aunty", "mr", "mrs", "ms", "सर", "मैडम", "भाई", "भैया", "जी", "साहब", "अंकल", "आंटी"
    )

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun canCallDirectly(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Sound-alike key: Faraz, Faraaz and Pharaj give the same key. */
    private fun key(w: String): String {
        var s = w.lowercase().replace("ph", "f").replace("z", "j").replace("w", "v")
        s = s.replace(Regex("(.)\\1+"), "\$1")
        if (s.isEmpty()) return s
        return s.substring(0, 1) + s.substring(1).replace(Regex("[aeiouy]"), "")
    }

    private fun roman(s: String): String =
        if (s.any { it in 'ऀ'..'ॿ' }) Translit.toRoman(s) else s

    private fun core(s: String): List<String> =
        roman(s).lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}']+"))
            .filter { it.isNotEmpty() && it !in honorifics }
            .map { it.replace("'", "") }

    /** 0 = no match, 100 = best match. */
    fun matchScore(spoken: String, contactName: String): Int {
        val q = core(spoken)
        if (q.isEmpty()) return 0
        val cn = core(contactName)
        if (cn.isEmpty()) return 0
        val qk = q.map { key(it) }
        val ck = cn.map { key(it) }
        return when {
            cn == q -> 100
            ck == qk -> 90
            qk.all { ck.contains(it) } -> 80
            cn.joinToString(" ").contains(q.joinToString(" ")) -> 70
            q.size == 1 && ck[0] == qk[0] -> 60
            else -> 0
        }
    }

    fun all(ctx: Context): List<Contact> {
        val out = ArrayList<Contact>()
        if (!hasPermission(ctx)) return out
        val cur = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, null
        ) ?: return out
        cur.use {
            while (it.moveToNext()) {
                val n = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                out.add(Contact(n.trim(), num.trim()))
            }
        }
        return out.distinctBy { c -> c.name.lowercase() + "|" + c.number.filter { ch -> ch.isDigit() }.takeLast(10) }
    }

    /** Best matching contacts for the spoken name (most likely first). */
    fun find(ctx: Context, spoken: String): List<Contact> {
        val scored = all(ctx).map { Pair(it, matchScore(spoken, it.name)) }.filter { it.second >= 60 }
        if (scored.isEmpty()) return emptyList()
        val best = scored.maxOf { it.second }
        return scored.filter { it.second == best }.map { it.first }.take(5)
    }
}
