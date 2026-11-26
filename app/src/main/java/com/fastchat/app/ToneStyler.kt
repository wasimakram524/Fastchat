package com.fastchat.app

/**
 * Rewrites an English sentence in Neutral / Casual / Formal style using simple rules.
 * Works fully offline. (A cloud AI can be plugged in later for smarter rewriting.)
 */
object ToneStyler {

    private val toContractions = listOf(
        "do not" to "don't", "does not" to "doesn't", "did not" to "didn't",
        "cannot" to "can't", "can not" to "can't", "will not" to "won't",
        "is not" to "isn't", "are not" to "aren't", "was not" to "wasn't", "were not" to "weren't",
        "could not" to "couldn't", "would not" to "wouldn't", "should not" to "shouldn't",
        "have not" to "haven't", "has not" to "hasn't",
        "i am" to "I'm", "i will" to "I'll", "i have" to "I've", "i would" to "I'd",
        "it is" to "it's", "that is" to "that's", "there is" to "there's",
        "we are" to "we're", "you are" to "you're", "they are" to "they're",
        "we will" to "we'll", "you will" to "you'll", "let us" to "let's",
        "hello" to "Hi", "thank you" to "Thanks", "kindly" to "please"
    )

    private val toFormal = listOf(
        "don't" to "do not", "doesn't" to "does not", "didn't" to "did not",
        "can't" to "cannot", "won't" to "will not",
        "isn't" to "is not", "aren't" to "are not", "wasn't" to "was not", "weren't" to "were not",
        "couldn't" to "could not", "wouldn't" to "would not", "shouldn't" to "should not",
        "haven't" to "have not", "hasn't" to "has not",
        "i'm" to "I am", "i'll" to "I will", "i've" to "I have", "i'd" to "I would",
        "it's" to "it is", "that's" to "that is", "there's" to "there is",
        "we're" to "we are", "you're" to "you are", "they're" to "they are",
        "we'll" to "we will", "you'll" to "you will", "let's" to "let us",
        "gonna" to "going to", "wanna" to "want to", "gotta" to "have to",
        "hi" to "Hello", "hey" to "Hello", "ok" to "Alright", "okay" to "Alright",
        "thanks" to "Thank you", "pls" to "please", "plz" to "please",
        "yeah" to "yes", "yep" to "yes", "nope" to "no"
    )

    private fun replaceWord(text: String, from: String, to: String): String {
        val re = Regex(
            "(?<![A-Za-z'])" + Regex.escape(from) + "(?![A-Za-z'])",
            RegexOption.IGNORE_CASE
        )
        return re.replace(text) { m ->
            if (m.value.first().isUpperCase()) to.replaceFirstChar { it.uppercase() } else to
        }
    }

    /** Clean spacing, capital letters and a final full stop. */
    fun tidy(raw: String): String {
        var s = raw.replace('’', '\'').replace(Regex("\\s+"), " ").trim()
        if (s.isEmpty()) return s
        s = Regex("(?<![A-Za-z'])i(?![A-Za-z'])").replace(s, "I")
        s = s.replaceFirstChar { it.uppercase() }
        s = Regex("([.!?])\\s+([a-z])").replace(s) { m -> m.groupValues[1] + " " + m.groupValues[2].uppercase() }
        if (!Regex("[.!?।…]$").containsMatchIn(s)) s += "."
        return s
    }

    fun neutral(raw: String): String = tidy(raw)

    fun casual(raw: String): String {
        var s = tidy(raw)
        for ((a, b) in toContractions) s = replaceWord(s, a, b)
        s = tidy(s)
        val sentences = s.count { it == '.' || it == '!' || it == '?' }
        if (sentences == 1 && s.endsWith(".") && s.split(" ").size <= 12) s = s.dropLast(1)
        return s
    }

    fun formal(raw: String): String {
        var s = tidy(raw)
        for ((a, b) in toFormal) s = replaceWord(s, a, b)
        return tidy(s)
    }
}
