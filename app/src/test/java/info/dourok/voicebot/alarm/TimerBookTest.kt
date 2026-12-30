package info.dourok.voicebot.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerBookTest {
    private val now = 1_800_000_000_000L

    private fun ring(id: String, at: Long) = TimerBook.Timer(id, TimerBook.RING, at, "x")

    @Test
    fun `survives storage and ignores rubbish`() {
        val list = listOf(ring("a", now), TimerBook.Timer("b", TimerBook.STOP_MUSIC, now + 5, ""))
        val back = TimerBook.parse(TimerBook.toJson(list))
        assertEquals(listOf("a", "b"), back.map { it.id })
        assertEquals(TimerBook.STOP_MUSIC, back[1].kind)
        assertTrue(TimerBook.parse("not json").isEmpty())
        assertTrue(TimerBook.parse("""[{"id":"a"},{"at":5}]""").isEmpty())
    }

    @Test
    fun `a new music stop replaces the old one, rings add up to the limit`() {
        val stop = TimerBook.add(listOf(ring("a", now)), TimerBook.Timer("s1", TimerBook.STOP_MUSIC, now, ""))
        val again = TimerBook.add(stop, TimerBook.Timer("s2", TimerBook.STOP_MUSIC, now, ""))
        assertEquals(listOf("a", "s2"), again.map { it.id })
        val full = (1..TimerBook.MAX_TIMERS).map { ring("r$it", now) }
        assertNull(TimerBook.add(full, ring("more", now)))
    }

    @Test
    fun `fires what is due, drops what was missed, keeps the rest`() {
        val missed = ring("missed", now - AlarmBook.DUE_WINDOW_MS - 1)
        val due = ring("due", now - 200)
        val later = ring("later", now + 60_000)
        val list = listOf(later, missed, due)
        assertEquals(listOf("due"), TimerBook.due(list, now).map { it.id })
        assertEquals(listOf("later"), TimerBook.pending(list, now).map { it.id })
        assertEquals("missed", TimerBook.next(list).id)
        assertNull(TimerBook.next(emptyList()))
    }

    @Test
    fun `says durations in words`() {
        assertEquals("10 phút", TimerBook.durationText(600_000))
        assertEquals("1 phút 30 giây", TimerBook.durationText(90_000))
        assertEquals("1 giờ 5 phút", TimerBook.durationText(3_905_000))
        assertEquals("2 giờ", TimerBook.durationText(7_200_000))
        assertEquals("0 giây", TimerBook.durationText(0))
    }
}
