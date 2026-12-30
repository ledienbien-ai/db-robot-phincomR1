package info.dourok.voicebot.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAlarmRulesTest {
    private fun alarm(id: String, on: Boolean, h: Int, days: Int, label: String = "") =
        AlarmBook.Alarm(id, on, h, 0, days, null, label)

    @Test
    fun `reads repeat days and refuses anything else`() {
        assertEquals(0, AlarmBook.parseDays(""))
        assertEquals(0, AlarmBook.parseDays("once"))
        assertEquals(0x7f, AlarmBook.parseDays("Daily"))
        assertEquals(0x1f, AlarmBook.parseDays("weekdays"))
        assertEquals(0b1000101, AlarmBook.parseDays("T2, T4,CN"))
        assertEquals(-1, AlarmBook.parseDays("T2,T9"))
    }

    @Test
    fun `switches the same alarm back on instead of adding a twin`() {
        val list = listOf(alarm("a1", false, 6, 0x1f, "Đi học"))
        val out = AlarmBook.withVoiceAlarm(list, 6, 0, 0x1f, "", "v1")
        assertEquals(1, out.size)
        assertTrue(out[0].enabled)
        assertEquals("a1", out[0].id)
        assertEquals("Đi học", out[0].label)
    }

    @Test
    fun `clears spent voice alarms but never the owner's own`() {
        val list = listOf(alarm("v1", false, 5, 0), alarm("a1", false, 5, 0), alarm("v2", false, 7, 0x7f), alarm("v3", true, 8, 0))
        val out = AlarmBook.withVoiceAlarm(list, 6, 0, 0, "Họp", "v9")
        assertEquals(listOf("a1", "v2", "v3", "v9"), out.map { it.id })
        assertEquals("Họp", out.last().label)
    }

    @Test
    fun `refuses when the list is full`() {
        val full = (1..AlarmBook.MAX_ALARMS).map { alarm("a$it", true, it, 0) }
        assertNull(AlarmBook.withVoiceAlarm(full, 23, 0, 0, "", "v1"))
    }

    @Test
    fun `works out the day from a word`() {
        val zone = java.util.TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val now = 1798621200000L // 16:00 Wednesday 30/12/2026
        fun at(day: String, h: Int) = AlarmBook.atDayWord(day, h, 0, now, zone).let { if (it < 0) "" else AlarmBook.whenText(it, zone) }
        assertEquals("19:00 thứ Tư, 30/12", at("today", 19))
        assertEquals("06:00 thứ Năm, 31/12", at("tomorrow", 6))
        assertEquals("19:00 thứ Bảy, 2/1", at("T7", 19))
        assertEquals("19:00 Chủ nhật, 3/1", at("cn", 19))
        assertEquals("19:00 thứ Tư, 30/12", at("T4", 19))
        assertEquals("06:00 thứ Tư, 6/1", at("T4", 6))
        assertEquals("", at("02/01/2027", 19))
    }
}
