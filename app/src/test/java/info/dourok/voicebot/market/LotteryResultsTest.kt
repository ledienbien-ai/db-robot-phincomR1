package info.dourok.voicebot.market

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Fed the real feeds of xosodaiphat.com, saved at 16:22 on 30/12/2026, in the middle of the southern draw. */
class LotteryResultsTest {
    private fun fixture(name: String) =
        javaClass.getResourceAsStream("/market/$name")!!.readBytes().toString(Charsets.UTF_8)

    @Test
    fun `the latest northern draw`() {
        val text = LotteryResults.parse(fixture("xsdp-mien-bac.rss"), "miền Bắc", null)
        assertContains(text, "Kết quả xổ số miền Bắc ngày 29/12/2026:")
        assertContains(text, "Giải đặc biệt: 83154\nGiải 1: 44021\nGiải 2: 52259, 59857")
        assertContains(text, "Giải 7: 93, 76, 81, 60")
        assertFalse(text.contains("37376"), "an older draw leaked in")
    }

    @Test
    fun `a draw under way says what is still to come`() {
        val text = LotteryResults.parse(fixture("xsdp-mien-nam.rss"), "miền Nam", null)
        assertContains(text, "Kết quả xổ số miền Nam ngày 30/12/2026:\nĐài Đồng Nai:\nGiải đặc biệt: chưa quay\nGiải 8: 21\nGiải 7: 857")
        assertContains(text, "Giải 4: 53698, chưa quay, chưa quay")
        assertContains(text, "Đài Sóc Trăng:\nGiải đặc biệt: chưa quay\nGiải 8: 56")
    }

    @Test
    fun `a finished southern draw, province by province`() {
        val text = LotteryResults.parse(fixture("xsdp-mien-nam.rss"), "miền Nam", intArrayOf(29, 12, 2026))
        assertContains(text, "Đài Bạc Liêu:\nGiải đặc biệt: 266857\nGiải 8: 43\nGiải 7: 892")
        assertFalse(text.contains("chưa quay"))
    }

    @Test
    fun `a province feed, whose prizes run together`() {
        val text = LotteryResults.parse(fixture("xsdp-ben-tre.rss"), "Bến Tre", null)
        assertContains(text, "ngày 29/12/2026:\nGiải đặc biệt: 051742\nGiải 8: 94\nGiải 7: 154\nGiải 6: 0067, 1567, 9651\nGiải 5: 3981")
    }

    @Test
    fun `a named day, and a day without results`() {
        val rss = fixture("xsdp-mien-bac.rss")
        assertContains(LotteryResults.parse(rss, "miền Bắc", intArrayOf(28, 12, 2026)), "Giải đặc biệt: 37376")
        assertContains(LotteryResults.parse(rss, "miền Bắc", intArrayOf(30, 12, 2026)), "Chưa có kết quả xổ số miền Bắc ngày 30/12/2026. Các kỳ gần đây có kết quả: 29/12, 28/12")
    }

    @Test
    fun `a draw that has not begun is passed over`() {
        fun item(day: Int, db: String) = "<item><title>XSMB $day/12/2026</title><description>\nDB: $db\nG.1: $db</description></item>"
        assertContains(LotteryResults.parse(item(30, "...") + item(29, "83154"), "miền Bắc", null), "ngày 29/12/2026")
    }

    @Test
    fun `an unreadable page is an error`() {
        assertFailsWith<java.io.IOException> { LotteryResults.parse("<html>Just a moment...</html>", "miền Bắc", null) }
    }

    @Test
    fun `finds the lottery however it is said`() {
        assertEquals("ket-qua-xo-so-mien-bac-xsmb", LotteryResults.place("")!![1])
        assertEquals("tp.hcm-hcm", LotteryResults.place("thành phố Hồ Chí Minh")!![1])
        assertEquals("da-lat-dl", LotteryResults.place("Đà Lạt")!![1])
        assertEquals("ben-tre-btr", LotteryResults.place("đài Bến Tre")!![1])
        assertNull(LotteryResults.place("Paris"))
    }
}
