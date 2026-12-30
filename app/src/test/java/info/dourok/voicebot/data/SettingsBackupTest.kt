package info.dourok.voicebot.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {
    private val stored = mapOf(
        "wake_engine" to "nabu", "mic_gain" to 1.5f, "volume" to 60, "eq_enabled" to true, "playback_sr" to 16000,
        "speaker_name" to "Phòng khách", "custom_prompt" to "Dòng 1\nDòng 2", "loc_tz" to "Asia/Ho_Chi_Minh",
        "alarms" to """[{"id":"a1","enabled":true,"time":"06:30","days":[0,1],"sound":"default","label":"Dậy"}]""",
        "mcp_servers" to """[{"name":"web","url":"https://a/mcp","token":"SECRET-MCP","enabled":true}]""",
        "ha_url" to "http://ha:8123", "ha_token" to "SECRET-HA", "llm_api_key" to "SECRET-LLM", "ws_token" to "SECRET-WS",
        "last_announced_ip" to "192.168.1.5",
    )

    private fun backup(settings: String) = """{"app":"db-robot-r1","format":1,"settings":$settings}"""

    @Test
    fun `comes back as it went, with its types`() {
        val back = SettingsBackup.read(SettingsBackup.export(stored, "1.5.39", "now"), "[]")
        assertTrue(back.refused.isEmpty())
        for (k in listOf("wake_engine", "mic_gain", "volume", "eq_enabled", "playback_sr", "speaker_name", "custom_prompt", "loc_tz", "ha_url")) {
            assertEquals(k, stored[k], back.values[k])
        }
        assertEquals("06:30", JSONArray(back.values["alarms"] as String).getJSONObject(0).getString("time"))
    }

    @Test
    fun `no secret and nothing of this speaker alone is written`() {
        val text = SettingsBackup.export(stored, "1.5.39", "now")
        assertFalse(text.contains("SECRET"))
        val keys = JSONObject(text).getJSONObject("settings").keySet()
        assertTrue(keys.none { it in setOf("ha_token", "llm_api_key", "ws_token", "last_announced_ip") })
    }

    @Test
    fun `an MCP server this speaker already knows keeps its token`() {
        val back = SettingsBackup.read(SettingsBackup.export(stored, "1.5.39", "now"), stored["mcp_servers"] as String)
        assertEquals("SECRET-MCP", JSONArray(back.values["mcp_servers"] as String).getJSONObject(0).getString("token"))
    }

    @Test
    fun `values that would break the speaker are refused, the rest is kept`() {
        val back = SettingsBackup.read(backup("""{"playback_sr":44100,"volume":500,"wake_engine":"x","loc_tz":"Mars/Base",
            "mic_gain":"loud","alarms":"nope","ha_token":"x","unknown":1,"playback_ch":2}"""), "[]")
        assertEquals(mapOf<String, Any>("playback_ch" to 2), back.values)
        assertEquals(8, back.refused.size)
    }

    @Test
    fun `other files are turned away`() {
        for (bad in listOf("", "hello", "{}", """{"app":"other","settings":{}}""", backup("{}"),
            """{"app":"db-robot-r1","format":2,"settings":{"volume":5}}""")) {
            assertThrows(bad, IllegalArgumentException::class.java) { SettingsBackup.read(bad, "[]") }
        }
    }
}
