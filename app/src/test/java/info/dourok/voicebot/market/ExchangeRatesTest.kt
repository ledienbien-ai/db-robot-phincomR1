package info.dourok.voicebot.market

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** Fed Vietcombank's real answer, saved on 30/12/2026. */
class ExchangeRatesTest {
    private val json = javaClass.getResourceAsStream("/market/vietcombank.json")!!.readBytes().toString(Charsets.UTF_8)

    @Test
    fun `reads one currency`() {
        val text = ExchangeRates.parse(json, "usd")
        assertContains(text, "cập nhật 14:13 ngày 30/12/2026")
        assertContains(text, "- đô la Mỹ (USD): mua tiền mặt 25.750, mua chuyển khoản 25.780, bán ra 26.160.")
        assertFalse(text.contains("euro"))
    }

    @Test
    fun `reads the whole list and skips prices the bank does not quote`() {
        val text = ExchangeRates.parse(json, "")
        assertContains(text, "yên Nhật (JPY): mua tiền mặt 153,92, mua chuyển khoản 155,48, bán ra 164,52.")
        assertContains(text, "krone Đan Mạch (DKK): mua chuyển khoản 3.623, bán ra 3.762.")
    }

    @Test
    fun `an unknown currency or an empty list is an error`() {
        assertFailsWith<IllegalArgumentException> { ExchangeRates.parse(json, "XYZ") }
        assertFailsWith<org.json.JSONException> { ExchangeRates.parse("""{"Data":[]}""", "") }
    }

    @Test
    fun `writes numbers the Vietnamese way`() {
        assertEquals("1.234.568", ExchangeRates.dong(1234567.8))
        assertEquals("18,74", ExchangeRates.dong(18.74))
        assertEquals("275", ExchangeRates.dong(275.0))
    }
}
