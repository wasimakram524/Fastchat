package com.fastchat.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class ParsedEvent(
    val title: String,
    val date: LocalDate,
    val time: LocalTime,
    val hadDate: Boolean,
    val hadTime: Boolean,
    val amPmGuessed: Boolean
)

private data class TimeHit(val range: IntRange, val hour: Int, val minute: Int, val pm: Boolean?)

/**
 * Understands English and Hindi sentences such as
 *  "Meeting with Faraz Sir on 26 January 2027 at 8"
 *  "आज शाम 8 बजे मुझे फराज सर को हाय मैसेज करना है"
 */
object EventParser {
    private const val W = "[\\p{L}\\p{M}\\p{N}]"

    private fun wb(p: String) = "(?<!$W)(?:$p)(?!$W)"
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val months: Map<String, Int> = mapOf(
        "january" to 1, "jan" to 1, "जनवरी" to 1,
        "february" to 2, "feb" to 2, "फरवरी" to 2, "फ़रवरी" to 2,
        "march" to 3, "mar" to 3, "मार्च" to 3,
        "april" to 4, "apr" to 4, "अप्रैल" to 4, "अप्रेल" to 4,
        "may" to 5, "मई" to 5,
        "june" to 6, "jun" to 6, "जून" to 6,
        "july" to 7, "jul" to 7, "जुलाई" to 7,
        "august" to 8, "aug" to 8, "अगस्त" to 8,
        "september" to 9, "sept" to 9, "sep" to 9, "सितंबर" to 9, "सितम्बर" to 9,
        "october" to 10, "oct" to 10, "अक्टूबर" to 10, "अक्तूबर" to 10,
        "november" to 11, "nov" to 11, "नवंबर" to 11, "नवम्बर" to 11,
        "december" to 12, "dec" to 12, "दिसंबर" to 12, "दिसम्बर" to 12
    )
    private val monthAlt = months.keys.sortedByDescending { it.length }
        .joinToString("|") { Regex.escape(it) }

    private val weekdays: Map<String, DayOfWeek> = mapOf(
        "monday" to DayOfWeek.MONDAY, "सोमवार" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "मंगलवार" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "बुधवार" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "गुरुवार" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "शुक्रवार" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY, "शनिवार" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY, "रविवार" to DayOfWeek.SUNDAY
    )
    private val weekdayAlt = weekdays.keys.joinToString("|") { Regex.escape(it) }

    private const val MORNING = "morning|subah|subha|सुबह|सवेरे"
    private const val AFTERNOON = "afternoon|dopahar|दोपहर"
    private const val EVENING = "evening|tonight|night|shaam|sham|शाम|रात|raat"

    private val hindiHours: Map<String, Int> = mapOf(
        "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5,
        "छह" to 6, "छः" to 6, "छे" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9,
        "दस" to 10, "ग्यारह" to 11, "बारह" to 12
    )
    private val hindiHourAlt = hindiHours.keys.sortedByDescending { it.length }
        .joinToString("|") { Regex.escape(it) }

    /** "आठ बजे" -> "8 बजे", "साढ़े सात बजे" -> "7:30 बजे", "सवा दो बजे" -> "2:15 बजे" */
    private fun hindiHourWords(s: String): String {
        val re = rx(wb("(सा(?:ढ़|ढ़|ढ)े|सवा)?\\s*($hindiHourAlt)\\s*बजे"))
        return re.replace(s) { m ->
            val h = hindiHours[m.groupValues[2]]
            if (h == null) {
                m.value
            } else {
                val prefix = m.groupValues[1]
                val mins = if (prefix.startsWith("सा")) ":30" else if (prefix == "सवा") ":15" else ""
                "$h$mins बजे"
            }
        }
    }

    fun normalizeDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            if (ch in '०'..'९') sb.append('0' + (ch - '०')) else sb.append(ch)
        }
        return sb.toString()
    }

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? =
        try { LocalDate.of(y, m, d) } catch (e: Exception) { null }

    private fun buildDate(day: Int, month: Int, yearStr: String, today: LocalDate): LocalDate? {
        if (month !in 1..12) return null
        if (yearStr.isNotEmpty()) return safeDate(yearStr.toInt(), month, day)
        val d = safeDate(today.year, month, day) ?: return null
        return if (d.isBefore(today)) safeDate(today.year + 1, month, day) else d
    }

    private fun hit(m: MatchResult, hg: Int, mg: Int, pm: Boolean?): TimeHit? {
        val h = m.groupValues[hg].toIntOrNull() ?: return null
        val mi = m.groupValues[mg].toIntOrNull() ?: 0
        if (h !in 0..23 || mi !in 0..59) return null
        return TimeHit(m.range, h, mi, pm)
    }

    private fun findTime(work: String): TimeHit? {
        val t1 = rx(wb("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?\\s?m\\.?|p\\.?\\s?m\\.?)")).find(work)
        if (t1 != null) {
            val h = hit(t1, 1, 2, t1.groupValues[3].lowercase().startsWith("p"))
            if (h != null) return h
        }
        val pats = listOf(
            "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(?:बजे|baje|bje|o'?clock|oclock)",
            "(?:at|@|around|by)\\s*(\\d{1,2})(?:[:.](\\d{2}))?",
            "(\\d{1,2}):(\\d{2})"
        )
        for (p in pats) {
            val m = rx(wb(p)).find(work) ?: continue
            val h = hit(m, 1, 2, null)
            if (h != null) return h
        }
        return null
    }

    /** Hindi spellings of English words that people say with times: "एट 8 ओ'क्लॉक" = "at 8 o'clock". */
    private fun hindiEnglishWords(s: String): String {
        var r = Regex("ओ\\s*['’]?\\s*क्लॉ?क|ओ\\s*['’]?\\s*क्लोक").replace(s, "o'clock")
        r = Regex("(?<![\\p{L}\\p{M}])एट(?![\\p{L}\\p{M}])").replace(r, "at")
        return r
    }

    private fun stripEdges(t: String): String {
        var s = t.trim()
        s = Regex(
            "^(?:(?:please|kindly)\\s+|(?:reminder\\s+for\\s+me|reminder|रिमाइंडर\\s+फॉर\\s+मी|रिमाइंडर)\\s+|remind\\s+me\\s+(?:to\\s+)?|(?:i\\s+)?(?:need|have|want|must|should)\\s+to\\s+|(?:on|at|for|by|to|and)\\s+|(?:मुझे|मेरी|मेरा|मेरे|को|पर|में|और)\\s+)",
            RegexOption.IGNORE_CASE
        ).replace(s, "")
        s = Regex(
            "\\s+(?:on|at|for|by|to|and|को|पर|में|से|है|hai|hain)$",
            RegexOption.IGNORE_CASE
        ).replace(s, "")
        return s.trim(',', '.', ';', ':', '-', '–', ' ')
    }

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): ParsedEvent {
        val today = now.toLocalDate()
        var work = hindiEnglishWords(hindiHourWords(normalizeDigits(input))).replace('’', '\'')
        val lower = work.lowercase()
        val morning = rx(wb(MORNING)).containsMatchIn(lower)
        val afternoon = rx(wb(AFTERNOON)).containsMatchIn(lower)
        val evening = rx(wb(EVENING)).containsMatchIn(lower)

        var date: LocalDate? = null

        // 26/01/2027
        val numeric = rx("(?<!\\d)(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})(?!\\d)").find(work)
        if (numeric != null) {
            var y = numeric.groupValues[3].toInt()
            if (y < 100) y += 2000
            val d = safeDate(y, numeric.groupValues[2].toInt(), numeric.groupValues[1].toInt())
            if (d != null) {
                date = d
                work = work.removeRange(numeric.range)
            }
        }

        // 26 January 2027 / 26 jan
        if (date == null) {
            val m = rx(wb("(\\d{1,2})(?:st|nd|rd|th)?\\s*(?:of\\s+)?($monthAlt)\\.?(?:,?\\s*(\\d{4}))?")).find(work)
            if (m != null) {
                val d = buildDate(m.groupValues[1].toInt(), months[m.groupValues[2].lowercase()] ?: 0, m.groupValues[3], today)
                if (d != null) {
                    date = d
                    work = work.removeRange(m.range)
                }
            }
        }

        // January 26 2027
        if (date == null) {
            val m = rx(wb("($monthAlt)\\.?\\s*(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s*(\\d{4}))?")).find(work)
            if (m != null) {
                val d = buildDate(m.groupValues[2].toInt(), months[m.groupValues[1].lowercase()] ?: 0, m.groupValues[3], today)
                if (d != null) {
                    date = d
                    work = work.removeRange(m.range)
                }
            }
        }

        // day after tomorrow / tomorrow / today
        if (date == null) {
            val m = rx(wb("day after tomorrow|परसों|parso|parson")).find(work)
            if (m != null) {
                date = today.plusDays(2)
                work = work.removeRange(m.range)
            }
        }
        if (date == null) {
            val m = rx(wb("tomorrow|tmrw|tmr|kal|कल")).find(work)
            if (m != null) {
                date = today.plusDays(1)
                work = work.removeRange(m.range)
            }
        }
        if (date == null) {
            val m = rx(wb("today|tonight|aaj|आज")).find(work)
            if (m != null) {
                date = today
                work = work.removeRange(m.range)
            }
        }

        // weekday
        if (date == null) {
            val m = rx(wb("(?:next\\s+|this\\s+|on\\s+)?($weekdayAlt)")).find(work)
            if (m != null) {
                val target = weekdays[m.groupValues[1].lowercase()]
                if (target != null) {
                    var diff = (target.value - today.dayOfWeek.value + 7) % 7
                    if (diff == 0) diff = 7
                    date = today.plusDays(diff.toLong())
                    work = work.removeRange(m.range)
                }
            }
        }

        // time
        val th = findTime(work)
        var hour = 9
        var minute = 0
        var guessed = false
        if (th != null) {
            work = work.removeRange(th.range)
            var h = th.hour
            minute = th.minute
            val pm = th.pm
            if (pm == true) {
                if (h < 12) h += 12
            } else if (pm == false) {
                if (h == 12) h = 0
            } else if (h in 1..12) {
                when {
                    morning -> { /* keep as is */ }
                    afternoon -> if (h < 12) h += 12
                    evening -> if (h < 12) h += 12 else h = 0
                    else -> {
                        guessed = true
                        h = when {
                            h in 10..11 -> h
                            h == 12 -> 12
                            else -> h + 12
                        }
                    }
                }
            }
            hour = h
        }
        val time = LocalTime.of(hour, minute)

        val finalDate: LocalDate = date ?: when {
            th != null && LocalDateTime.of(today, time).isAfter(now) -> today
            th != null -> today.plusDays(1)
            else -> today
        }

        // title
        var title = work
        if (th != null) {
            title = rx(wb("$MORNING|$AFTERNOON|$EVENING")).replace(title, " ")
        }
        title = title.replace(Regex("\\s+"), " ").trim(',', '.', ';', ':', '-', '–', ' ')
        var prev: String
        do {
            prev = title
            title = stripEdges(title)
        } while (title != prev && title.isNotEmpty())
        if (title.isEmpty()) title = "Reminder"
        title = title.replaceFirstChar { it.uppercase() }

        return ParsedEvent(title, finalDate, time, date != null, th != null, guessed)
    }
}
