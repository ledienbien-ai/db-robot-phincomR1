package info.dourok.voicebot.market;

import info.dourok.voicebot.media.RadioStations;
import info.dourok.voicebot.net.Https;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Results of the state lotteries (xổ số kiến thiết) in words, from the RSS feeds of xosodaiphat.com:
 * one per region and one per province, each holding the last few draws, filled in while a draw is
 * under way. A province draws once or twice a week, so its own feed is read, not its region's.
 *
 * xskt.com.vn has the same feeds but only speaks TLS 1.3, which Android 5.1 does not.
 */
public final class LotteryResults {
    private static final String BASE = "https://xosodaiphat.com/";
    private static final long CACHE_MS = 2 * 60 * 1000L;   // short: results come in during the draw

    // name as normalise() leaves it (several may share a feed), feed, name as read out
    private static final String[][] PLACES = {
        {"mienbac", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"}, {"hanoi", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"},
        {"thudo", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"}, {"haiphong", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"},
        {"namdinh", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"}, {"quangninh", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"},
        {"bacninh", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"}, {"thaibinh", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"},
        {"xsmb", "ket-qua-xo-so-mien-bac-xsmb", "miền Bắc"}, {"miennam", "ket-qua-xo-so-mien-nam-xsmn", "miền Nam"},
        {"xsmn", "ket-qua-xo-so-mien-nam-xsmn", "miền Nam"}, {"mientrung", "ket-qua-xo-so-mien-trung-xsmt", "miền Trung"},
        {"xsmt", "ket-qua-xo-so-mien-trung-xsmt", "miền Trung"}, {"hochiminh", "tp.hcm-hcm", "Thành phố Hồ Chí Minh"},
        {"tphcm", "tp.hcm-hcm", "Thành phố Hồ Chí Minh"}, {"saigon", "HCMFEED", "Thành phố Hồ Chí Minh"},
        {"angiang", "an-giang-ag", "An Giang"}, {"baclieu", "bac-lieu-bl", "Bạc Liêu"},
        {"bentre", "ben-tre-btr", "Bến Tre"}, {"binhdinh", "binh-dinh-bdi", "Bình Định"},
        {"binhduong", "binh-duong-bd", "Bình Dương"}, {"binhphuoc", "binh-phuoc-bp", "Bình Phước"},
        {"binhthuan", "binh-thuan-bth", "Bình Thuận"}, {"camau", "ca-mau-cm", "Cà Mau"},
        {"cantho", "can-tho-ct", "Cần Thơ"}, {"dalat", "da-lat-dl", "Đà Lạt"},
        {"lamdong", "da-lat-dl", "Đà Lạt"}, {"danang", "da-nang-dna", "Đà Nẵng"},
        {"daklak", "dak-lak-dlk", "Đắk Lắk"}, {"daclac", "dak-lak-dlk", "Đắk Lắk"},
        {"daknong", "dak-nong-dno", "Đắk Nông"}, {"dacnong", "dak-nong-dno", "Đắk Nông"},
        {"dongnai", "dong-nai-dn", "Đồng Nai"}, {"dongthap", "dong-thap-dt", "Đồng Tháp"},
        {"gialai", "gia-lai-gl", "Gia Lai"}, {"haugiang", "hau-giang-hg", "Hậu Giang"},
        {"hue", "hue-tth", "Thừa Thiên Huế"}, {"khanhhoa", "khanh-hoa-kh", "Khánh Hòa"},
        {"nhatrang", "khanh-hoa-kh", "Khánh Hòa"}, {"kiengiang", "kien-giang-kg", "Kiên Giang"},
        {"kontum", "kon-tum-kt", "Kon Tum"}, {"longan", "long-an-la", "Long An"},
        {"ninhthuan", "ninh-thuan-nt", "Ninh Thuận"}, {"phuyen", "phu-yen-py", "Phú Yên"},
        {"quangbinh", "quang-binh-qb", "Quảng Bình"}, {"quangnam", "quang-nam-qna", "Quảng Nam"},
        {"quangngai", "quang-ngai-qng", "Quảng Ngãi"}, {"quangtri", "quang-tri-qt", "Quảng Trị"},
        {"soctrang", "soc-trang-st", "Sóc Trăng"}, {"tayninh", "tay-ninh-tn", "Tây Ninh"},
        {"tiengiang", "tien-giang-tg", "Tiền Giang"}, {"travinh", "tra-vinh-tv", "Trà Vinh"},
        {"vinhlong", "vinh-long-vl", "Vĩnh Long"}, {"vungtau", "vung-tau-vt", "Vũng Tàu"},
    };

    private static final Map<String, Object[]> CACHE = new HashMap<String, Object[]>();

    private LotteryResults() {
    }

    /**
     * @param place a region or a province as said; blank is the northern lottery
     * @param date {day, month, year}, or null for the latest draw
     */
    public static String text(String place, int[] date) throws IOException {
        String[] p = place(place);
        if (p == null) {
            throw new IllegalArgumentException("Không có đài xổ số \"" + place.trim() + "\".");
        }
        return parse(feed(p[1]), p[2], date);
    }

    /** The {name, feed, spoken name} somebody meant; null when there is no such lottery. */
    static String[] place(String said) {
        String n = RadioStations.normalise(said == null ? "" : said);
        if (n.isEmpty()) return PLACES[0];
        String[] best = null;
        for (String[] p : PLACES) {
            if (n.contains(p[0]) && (best == null || p[0].length() > best[0].length())) best = p;
        }
        return best;
    }

    private static String feed(String name) throws IOException {
        synchronized (CACHE) {
            Object[] hit = CACHE.get(name);
            if (hit != null && System.currentTimeMillis() - (Long) hit[1] < CACHE_MS) return (String) hit[0];
        }
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 5.1.1)");
        String raw = Https.readText(Https.get(BASE + name + ".rss", headers), 512 * 1024);
        synchronized (CACHE) {
            CACHE.put(name, new Object[]{raw, System.currentTimeMillis()});
        }
        return raw;
    }

    private static final Pattern ITEM = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern BODY = Pattern.compile("<description>(.*?)</description>", Pattern.DOTALL);
    private static final Pattern DAY = Pattern.compile("<title>[^<]*?(\\d{1,2})/(\\d{1,2})/(\\d{4})");
    // Region feeds put a prize on a line, province feeds run them together: "G.8: 94G.7: 154".
    private static final Pattern PART = Pattern.compile("\\[([^\\]]+)\\]|(DB|G\\.[1-8])6?:([^\\[GD]*)");

    static String parse(String rss, String name, int[] date) throws IOException {
        Matcher items = ITEM.matcher(rss);
        StringBuilder days = new StringBuilder();
        while (items.find()) {
            Matcher day = DAY.matcher(items.group(1));
            Matcher body = BODY.matcher(items.group(1));
            if (!day.find() || !body.find()) continue;
            int d = Integer.parseInt(day.group(1)), m = Integer.parseInt(day.group(2)), y = Integer.parseInt(day.group(3));
            if (date == null || (date[0] == d && date[1] == m && date[2] == y)) {
                String prizes = prizes(body.group(1));
                if (prizes.isEmpty()) continue;
                return "Kết quả xổ số " + name + " ngày " + d + "/" + m + "/" + y + ":\n" + prizes;
            }
            days.append(days.length() > 0 ? ", " : "").append(d).append("/").append(m);
        }
        if (days.length() == 0) throw new IOException("không đọc được kết quả xổ số");
        return "Chưa có kết quả xổ số " + name + " ngày " + date[0] + "/" + date[1] + "/" + date[2]
            + ". Các kỳ gần đây có kết quả: " + days + ".";
    }

    /** The prizes in words, the special one first; "" while no number has been drawn yet. */
    private static String prizes(String body) {
        StringBuilder out = new StringBuilder();
        StringBuilder rest = new StringBuilder();
        boolean any = false;
        Matcher m = PART.matcher(body);
        while (m.find()) {
            if (m.group(1) != null) {
                out.append(rest).append("Đài ").append(m.group(1).trim()).append(":\n");
                rest.setLength(0);
                continue;
            }
            // a number still to come is written "..."
            String numbers = m.group(3).replace("...", "chưa quay").trim().replaceAll("\\s*-\\s*", ", ");
            if (numbers.isEmpty() || numbers.matches("chưa quay(, chưa quay)*")) numbers = "chưa quay";
            else any = true;
            if (m.group(2).equals("DB")) out.append("Giải đặc biệt: ").append(numbers).append("\n");
            else rest.append("Giải ").append(m.group(2).charAt(2)).append(": ").append(numbers).append("\n");
        }
        return any ? out.append(rest).toString().trim() : "";
    }
}
