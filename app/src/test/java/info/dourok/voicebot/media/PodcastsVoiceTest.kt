package info.dourok.voicebot.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PodcastsVoiceTest {
    @Test
    fun `finds a built-in show however it is said`() {
        assertEquals("vnexpress", Podcasts.find("VnExpress hôm nay")?.key)
        assertEquals("vnexpress", Podcasts.find("podcast vnexpress")?.key)
        assertEquals("vovthoisu", Podcasts.find("thời sự VOV")?.key)
        assertEquals("doctruyen", Podcasts.find("đọc truyện đêm khuya")?.key)
        assertEquals("cotich", Podcasts.find("truyện cổ tích")?.key)
        assertEquals("giangoi", Podcasts.find("Giang ơi")?.key)
    }

    @Test
    fun `leaves unknown and empty names to the directory search`() {
        assertNull(Podcasts.find("Oxford Road Podcast"))
        assertNull(Podcasts.find("a"))
        assertNull(Podcasts.find(""))
        assertNull(Podcasts.find(null))
    }

    @Test
    fun `picks the newest episode unless one is named`() {
        val titles = listOf("Tập 12: Bữa sáng", "Tập 11: Đà Lạt", "Tập 10: Đà Lạt cũ")
        assertEquals(0, Podcasts.pickEpisode(titles, ""))
        assertEquals(1, Podcasts.pickEpisode(titles, "đà lạt"))
        assertEquals(-1, Podcasts.pickEpisode(titles, "Huế"))
    }
}
