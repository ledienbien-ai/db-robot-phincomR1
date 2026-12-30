package info.dourok.voicebot.data;

import info.dourok.voicebot.alarm.AlarmBook;
import info.dourok.voicebot.mcp.RemoteMcpServers;
import info.dourok.voicebot.net.SpeakerAddress;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * The owner's settings as a file they can keep, and read back after an uninstall or onto another
 * speaker. Plain Java, no Android.
 *
 * Only the settings listed here travel. Secrets (Home Assistant token, LLM key, MCP tokens, the
 * server's session token) never do: the panel has no login, so anyone on the network can ask for
 * this file. Neither does what belongs to one speaker, such as its server address of the moment.
 *
 * Every value is checked on the way in. A sample rate the player cannot open, for instance, would
 * otherwise stop the app at every start, with no panel left to put it right.
 */
public final class SettingsBackup {
    static final String APP = "db-robot-r1";
    static final int FORMAT = 1;
    private static final int MAX_TEXT = 20_000;

    private SettingsBackup() {}

    private interface Rule {
        /** The value to store, or null when it is not acceptable. */
        Object check(Object v);
    }

    private static final Map<String, Rule> RULES = new LinkedHashMap<String, Rule>();

    static {
        text("wake_engine", "alexa|nabu|mai_oi");
        for (String k : new String[]{"wake_sensitivity", "wake_sensitivity_speaking", "mai_oi_threshold", "mai_oi_threshold_speaking"}) {
            text(k, "0(\\.\\d+)?|1(\\.0+)?");
        }
        decimal("mic_gain", 0.1, 50);
        whole("mic_source", 0, 10);
        flag("agc_enabled");
        decimal("agc_target", 0.01, 1);
        decimal("agc_max_gain", 1, 1000);
        for (String k : new String[]{"led_idle", "led_listening", "led_speaking", "led_music"}) text(k, "[0-9, ]{0,200}");
        whole("volume", 0, 100);
        flag("eq_enabled");
        text("eq_bands", "[-0-9, ]{0,200}");
        whole("loudness_mb", 0, 2000);
        oneOf("playback_sr", 16000, 24000, 48000);
        oneOf("playback_ch", 1, 2);
        for (String k : new String[]{"llm_provider", "llm_base_url", "llm_model", "llm_transport", "ota_url", "music_url",
                "loc_name", "ha_url", "ha_url_remote", "ha_agent_id", "ha_pipeline", "ha_devices", "custom_prompt",
                "news_categories", "news_voice"}) {
            text(k, null);
        }
        text("loc_lat", "|-?\\d{1,3}(\\.\\d+)?");
        text("loc_lon", "|-?\\d{1,3}(\\.\\d+)?");
        RULES.put("loc_tz", new Rule() {
            @Override
            public Object check(Object v) {
                return v instanceof String && Arrays.asList(TimeZone.getAvailableIDs()).contains(v) ? v : null;
            }
        });
        text("speaker_name", ".{1,32}");
        flag("group_sync");
        RULES.put("group_members", new Rule() {
            @Override
            public Object check(Object v) {
                return v instanceof String ? members((String) v) : null;
            }
        });
        RULES.put("alarms", new Rule() {
            @Override
            public Object check(Object v) {
                try {
                    List<AlarmBook.Alarm> list = AlarmBook.validate(new JSONArray((String) v), new String[1]);
                    return list == null ? null : AlarmBook.toJson(list);
                } catch (Exception e) {
                    return null;
                }
            }
        });
        whole("alarm_volume", 10, 100);
        flag("announce_ip");
        flag("pause_on_music");
        flag("auto_update");
        flag("bt_auto_reconnect");
        text("voice_server", "xiaozhi|ha");
        RULES.put("mcp_servers", new Rule() {
            @Override
            public Object check(Object v) {
                return v instanceof String ? withoutTokens((String) v) : null;
            }
        });
        flag("news_enabled");
        text("news_time", "([01]\\d|2[0-3]):[0-5]\\d");
    }

    /** @param stored everything in the settings store; only what may travel is written */
    public static String export(Map<String, ?> stored, String appVersion, String created) throws JSONException {
        JSONObject settings = new JSONObject();
        for (Map.Entry<String, Rule> r : RULES.entrySet()) {
            Object v = stored.get(r.getKey());
            Object ok = v == null ? null : r.getValue().check(v);
            if (ok != null) settings.put(r.getKey(), ok);
        }
        return new JSONObject().put("app", APP).put("format", FORMAT).put("version", appVersion)
                .put("created", created).put("settings", settings).toString(2);
    }

    /** What a backup holds, checked: the values to store and the names of those refused. */
    public static final class Restored {
        public final Map<String, Object> values = new LinkedHashMap<String, Object>();
        public final List<String> refused = new ArrayList<String>();
    }

    /**
     * @param mcpServers the MCP servers saved now: one of the same address keeps its token
     * @throws IllegalArgumentException with a message for the owner when it is not a backup
     */
    public static Restored read(String json, String mcpServers) {
        JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (JSONException e) {
            throw new IllegalArgumentException("Tệp này không phải bản sao lưu cài đặt.");
        }
        JSONObject settings = root.optJSONObject("settings");
        if (!APP.equals(root.optString("app")) || settings == null) {
            throw new IllegalArgumentException("Tệp này không phải bản sao lưu cài đặt của DB-Robot R1.");
        }
        if (root.optInt("format", 0) > FORMAT) {
            throw new IllegalArgumentException("Bản sao lưu này do phiên bản mới hơn tạo ra. Hãy cập nhật ứng dụng trước.");
        }
        Restored out = new Restored();
        for (java.util.Iterator<String> it = settings.keys(); it.hasNext(); ) {
            String key = it.next();
            Rule rule = RULES.get(key);
            Object v = rule == null ? null : rule.check(settings.opt(key));
            if (v == null) out.refused.add(key);
            else out.values.put(key, key.equals("mcp_servers") ? RemoteMcpServers.merge((String) v, mcpServers) : v);
        }
        if (out.values.isEmpty()) throw new IllegalArgumentException("Bản sao lưu không có cài đặt nào dùng được.");
        return out;
    }

    // ── Rules ───────────────────────────────────────────────────────────────

    private static void text(String key, final String pattern) {
        RULES.put(key, new Rule() {
            @Override
            public Object check(Object v) {
                if (!(v instanceof String) || ((String) v).length() > MAX_TEXT) return null;
                return pattern == null || ((String) v).matches(pattern) ? v : null;
            }
        });
    }

    private static void flag(String key) {
        RULES.put(key, new Rule() {
            @Override
            public Object check(Object v) {
                return v instanceof Boolean ? v : null;
            }
        });
    }

    private static void whole(String key, final int min, final int max) {
        RULES.put(key, new Rule() {
            @Override
            public Object check(Object v) {
                if (!(v instanceof Number)) return null;
                double d = ((Number) v).doubleValue();
                return d == Math.rint(d) && d >= min && d <= max ? (Object) (int) d : null;
            }
        });
    }

    private static void oneOf(String key, final int... allowed) {
        RULES.put(key, new Rule() {
            @Override
            public Object check(Object v) {
                if (v instanceof Number) for (int a : allowed) if (((Number) v).doubleValue() == a) return a;
                return null;
            }
        });
    }

    private static void decimal(String key, final double min, final double max) {
        RULES.put(key, new Rule() {
            @Override
            public Object check(Object v) {
                if (!(v instanceof Number)) return null;
                float f = ((Number) v).floatValue();
                return f >= min && f <= max ? (Object) f : null;
            }
        });
    }

    private static String members(String json) {
        try {
            JSONArray in = new JSONArray(json), out = new JSONArray();
            for (int i = 0; i < in.length() && out.length() < 8; i++) {
                JSONObject m = in.optJSONObject(i);
                if (m == null || !SpeakerAddress.isAddress(m.optString("ip"))) continue;
                out.put(new JSONObject().put("id", m.optString("id")).put("name", m.optString("name")).put("ip", m.optString("ip")));
            }
            return out.toString();
        } catch (JSONException e) {
            return null;
        }
    }

    private static String withoutTokens(String json) {
        try {
            JSONArray in = new JSONArray(json), out = new JSONArray();
            for (int i = 0; i < in.length(); i++) {
                JSONObject s = in.optJSONObject(i);
                if (s == null) continue;
                out.put(new JSONObject().put("name", s.optString("name")).put("url", s.optString("url"))
                        .put("enabled", s.optBoolean("enabled", true)));
            }
            return out.toString();
        } catch (JSONException e) {
            return null;
        }
    }
}
