package com.fastchat.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class LogicTest {
    private val now = LocalDateTime.of(2026, 11, 25, 17, 0)

    @Test
    fun meetingOnFutureDate() {
        val p = EventParser.parse("Meeting with Faraz Sir on 26 January 2027 at 8", now)
        assertEquals("Meeting with Faraz Sir", p.title)
        assertEquals(LocalDate.of(2027, 1, 26), p.date)
        assertEquals(LocalTime.of(20, 0), p.time)
    }

    @Test
    fun tonightMessage() {
        val p = EventParser.parse("Today evening at 8 I need to message Faraz hi", now)
        assertEquals("Message Faraz hi", p.title)
        assertEquals(LocalDate.of(2026, 11, 25), p.date)
        assertEquals(LocalTime.of(20, 0), p.time)
    }

    @Test
    fun hindiSentence() {
        val p = EventParser.parse("आज शाम 8 बजे मुझे फराज सर को हाय मैसेज करना है", now)
        assertEquals(LocalDate.of(2026, 11, 25), p.date)
        assertEquals(LocalTime.of(20, 0), p.time)
        assertTrue(p.title.contains("फराज"))
    }

    @Test
    fun dateWithoutYearRollsToNextYear() {
        val p = EventParser.parse("call Ravi on 5 March 3 pm", now)
        assertEquals(LocalDate.of(2027, 3, 5), p.date)
        assertEquals(LocalTime.of(15, 0), p.time)
    }

    @Test
    fun futureDayGetsDayPlan() {
        val at = LocalDateTime.of(2027, 1, 26, 20, 0)
        val r = ReminderPlanner.plan(at, ReminderStyle.DAY_PLAN, now, ReminderConfig())
        assertEquals(
            listOf(
                LocalDateTime.of(2027, 1, 26, 6, 0),
                LocalDateTime.of(2027, 1, 26, 18, 0),
                LocalDateTime.of(2027, 1, 26, 19, 0),
                LocalDateTime.of(2027, 1, 26, 19, 50)
            ),
            r
        )
    }

    @Test
    fun todayGetsTenMinutesBefore() {
        val at = LocalDateTime.of(2026, 11, 25, 20, 0)
        val r = ReminderPlanner.plan(at, ReminderStyle.JUST_BEFORE, now, ReminderConfig())
        assertEquals(listOf(LocalDateTime.of(2026, 11, 25, 19, 50)), r)
    }

    @Test
    fun morningMeetingSkipsEveningReminders() {
        val at = LocalDateTime.of(2027, 1, 26, 8, 0)
        val r = ReminderPlanner.plan(at, ReminderStyle.DAY_PLAN, now, ReminderConfig())
        assertEquals(
            listOf(LocalDateTime.of(2027, 1, 26, 6, 0), LocalDateTime.of(2027, 1, 26, 7, 50)),
            r
        )
    }

    @Test
    fun toneModes() {
        assertEquals("Hi.", ToneStyler.neutral("hi"))
        assertEquals("I do not know.", ToneStyler.formal("I don't know"))
        assertTrue(ToneStyler.casual("I am not sure").contains("I'm"))
    }

    @Test
    fun hinglish() {
        assertEquals("mujhe", Translit.toRoman("मुझे"))
        assertEquals("karna", Translit.toRoman("करना"))
        assertEquals("sar", Translit.toRoman("सर"))
        assertEquals("aap kaise hain", Translit.toRoman("आप कैसे हैं"))
    }

    @Test
    fun hindiHourWords() {
        val p = EventParser.parse("आज शाम आठ बजे मुझे फराज सर को हाय मैसेज करना है", now)
        assertEquals(LocalTime.of(20, 0), p.time)
        val q = EventParser.parse("कल सुबह साढ़े सात बजे साइट पर जाना है", now)
        assertEquals(LocalTime.of(7, 30), q.time)
    }

    @Test
    fun callCommands() {
        assertEquals("Ibrahim", CallParser.parse("Call Ibrahim"))
        assertTrue(CallParser.isCommand("Call Ibrahim"))
        assertEquals("फराज सर", CallParser.parse("फराज सर को कॉल करो"))
        assertTrue(CallParser.isCommand("फराज सर को कॉल करो"))
        assertTrue(CallParser.isCommand("Ibrahim ko call karo"))
        assertTrue(!CallParser.isCommand("I will call you tomorrow"))
        assertTrue(!CallParser.isCommand("Call me later"))
    }

    @Test
    fun contactMatching() {
        assertEquals(100, Contacts.matchScore("Ibrahim", "Ibrahim"))
        assertTrue(Contacts.matchScore("Faraaz Sir", "Faraz Sir") >= 80)
        assertTrue(Contacts.matchScore("Faraz", "Faraaz Khan") >= 60)
        assertEquals(0, Contacts.matchScore("Ibrahim", "Suresh"))
    }

    @Test
    fun hindiSpokenEnglishTime() {
        val p = EventParser.parse("रिमाइंडर फॉर मी कॉल इब्राहिम एट 8 ओ'क्लॉक", now)
        assertEquals(LocalTime.of(20, 0), p.time)
        assertEquals("कॉल इब्राहिम", p.title)
    }
}
