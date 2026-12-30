package info.dourok.voicebot.alarm;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One-shot timers asked for by voice: ring after a while ("hẹn 10 phút"), ring at a date that is not
 * an alarm's next occurrence, or stop the music ("30 phút nữa tắt nhạc"). Pure rules, no Android.
 *
 * Kept apart from {@link AlarmBook}: an alarm is a minute of the day, a timer is an exact instant,
 * and the panel saves the alarm list as a whole, which would drop entries it does not know.
 */
public final class TimerBook {
    public static final int MAX_TIMERS = 10;
    public static final String RING = "ring";
    public static final String STOP_MUSIC = "stop_music";

    private TimerBook() {}

    public static final class Timer {
        public final String id, kind, label;
        /** Epoch milliseconds. */
        public final long at;

        public Timer(String id, String kind, long at, String label) {
            this.id = id;
            this.kind = STOP_MUSIC.equals(kind) ? STOP_MUSIC : RING;
            this.at = at;
            String l = label == null ? "" : label.trim();
            this.label = l.length() > 40 ? l.substring(0, 40) : l;
        }
    }

    /** An unreadable store is an empty list, never a crash at boot. */
    public static List<Timer> parse(String json) {
        List<Timer> out = new ArrayList<Timer>();
        try {
            JSONArray a = new JSONArray(json == null || json.trim().isEmpty() ? "[]" : json);
            for (int i = 0; i < a.length() && out.size() < MAX_TIMERS; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || o.optLong("at", 0) <= 0 || o.optString("id", "").isEmpty()) continue;
                out.add(new Timer(o.optString("id"), o.optString("kind"), o.optLong("at"), o.optString("label", "")));
            }
        } catch (Exception e) {
            // keep what was read
        }
        return out;
    }

    public static String toJson(List<Timer> timers) {
        JSONArray a = new JSONArray();
        try {
            for (Timer t : timers) {
                a.put(new JSONObject().put("id", t.id).put("kind", t.kind).put("at", t.at).put("label", t.label));
            }
        } catch (Exception ignored) {
            // cannot happen with these field types
        }
        return a.toString();
    }

    /** The list with {@code t} added, or null when it is full. A new music stop replaces the old one. */
    public static List<Timer> add(List<Timer> timers, Timer t) {
        List<Timer> out = new ArrayList<Timer>();
        for (Timer x : timers) if (!(STOP_MUSIC.equals(t.kind) && STOP_MUSIC.equals(x.kind))) out.add(x);
        if (out.size() >= MAX_TIMERS) return null;
        out.add(t);
        return out;
    }

    public static Timer next(List<Timer> timers) {
        Timer best = null;
        for (Timer t : timers) if (best == null || t.at < best.at) best = t;
        return best;
    }

    /** Timers to act on now: their time has come, and not so long ago that nobody expects them. */
    public static List<Timer> due(List<Timer> timers, long now) {
        List<Timer> out = new ArrayList<Timer>();
        for (Timer t : timers) if (t.at <= now && AlarmBook.isDue(t.at, now)) out.add(t);
        return out;
    }

    /** What is still to come; due timers and ones missed while the speaker was off are gone. */
    public static List<Timer> pending(List<Timer> timers, long now) {
        List<Timer> out = new ArrayList<Timer>();
        for (Timer t : timers) if (t.at > now) out.add(t);
        return out;
    }

    /** "1 giờ 5 phút", "10 phút", "1 phút 30 giây"; seconds only below an hour. */
    public static String durationText(long ms) {
        long s = Math.max(0, (ms + 500) / 1000);
        long h = s / 3600, m = s % 3600 / 60, sec = s % 60;
        StringBuilder b = new StringBuilder();
        if (h > 0) b.append(h).append(" giờ");
        if (m > 0) b.append(b.length() > 0 ? " " : "").append(m).append(" phút");
        if (h == 0 && sec > 0) b.append(b.length() > 0 ? " " : "").append(sec).append(" giây");
        return b.length() == 0 ? "0 giây" : b.toString();
    }
}
