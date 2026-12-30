package info.dourok.voicebot.market;

import info.dourok.voicebot.net.Https;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vietcombank's exchange rates in words, from the JSON its own rate page reads (no key). Cached for
 * ten minutes, like {@link MarketPrices}; parsing is plain Java and runs on the JDK in tests.
 */
public final class ExchangeRates {
    static final String URL = "https://www.vietcombank.com.vn/api/exchangerates?date=now";
    private static final long CACHE_MS = 10 * 60 * 1000L;

    /** Code -> Vietnamese name, in the order the full list is read out. */
    private static final Map<String, String> NAMES = new LinkedHashMap<String, String>();

    static {
        String[] n = {"USD", "đô la Mỹ", "EUR", "euro", "GBP", "bảng Anh", "JPY", "yên Nhật", "CNY", "nhân dân tệ",
            "KRW", "won Hàn Quốc", "AUD", "đô la Úc", "SGD", "đô la Singapore", "THB", "baht Thái", "CAD", "đô la Canada",
            "CHF", "franc Thụy Sĩ", "HKD", "đô la Hồng Kông", "TWD", "đô la Đài Loan", "MYR", "ringgit Malaysia",
            "INR", "rupee Ấn Độ", "RUB", "rúp Nga", "SEK", "krona Thụy Điển", "NOK", "krone Na Uy", "DKK", "krone Đan Mạch",
            "KWD", "dinar Kuwait", "SAR", "riyal Ả Rập Xê Út"};
        for (int i = 0; i < n.length; i += 2) NAMES.put(n[i], n[i + 1]);
    }

    private static String cache;
    private static long cachedAt;

    private ExchangeRates() {
    }

    private static synchronized String raw() throws IOException {
        long now = System.currentTimeMillis();
        if (cache == null || now - cachedAt > CACHE_MS) {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 5.1.1) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36");
            headers.put("Accept", "application/json");
            cache = Https.readText(Https.get(URL, headers), 512 * 1024);
            cachedAt = now;
        }
        return cache;
    }

    /** @param code an ISO code ("USD"), or blank for the whole list */
    public static String text(String code) throws IOException, JSONException {
        return parse(raw(), code);
    }

    /** Rows [name, buy, sell] of the last answer, for the display. */
    public static List<String[]> table() throws IOException, JSONException {
        List<String[]> rows = new ArrayList<String[]>();
        for (Map.Entry<String, JSONObject> e : rates(raw()).entrySet()) {
            JSONObject r = e.getValue();
            double buy = number(r, "cash") > 0 ? number(r, "cash") : number(r, "transfer");
            rows.add(new String[]{e.getKey(), dong(buy), dong(number(r, "sell"))});
        }
        return rows;
    }

    static String parse(String json, String code) throws JSONException {
        Map<String, JSONObject> rates = rates(json);
        String want = code == null ? "" : code.trim().toUpperCase(Locale.US);
        if (!want.isEmpty() && !rates.containsKey(want)) {
            throw new IllegalArgumentException("Vietcombank không niêm yết \"" + want + "\". Có: "
                + join(rates.keySet()) + ".");
        }
        StringBuilder out = new StringBuilder("Tỷ giá Vietcombank");
        String updated = new JSONObject(json).optString("UpdatedDate", "");
        // 2026-12-30T14:13:56+07:00
        if (updated.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}.*")) {
            out.append(", cập nhật ").append(updated, 11, 16).append(" ngày ").append(updated, 8, 10).append("/")
                .append(updated, 5, 7).append("/").append(updated, 0, 4);
        }
        out.append(". Đơn vị: đồng Việt Nam cho một đơn vị ngoại tệ.\n");
        for (Map.Entry<String, JSONObject> e : rates.entrySet()) {
            if (!want.isEmpty() && !want.equals(e.getKey())) continue;
            JSONObject r = e.getValue();
            out.append("- ").append(NAMES.containsKey(e.getKey()) ? NAMES.get(e.getKey()) : r.optString("currencyName").trim())
                .append(" (").append(e.getKey()).append("):");
            String sep = " ";
            String[][] kinds = {{"cash", "mua tiền mặt "}, {"transfer", "mua chuyển khoản "}, {"sell", "bán ra "}};
            for (String[] k : kinds) {
                double v = number(r, k[0]);
                if (v <= 0) continue;   // not every currency is bought in cash
                out.append(sep).append(k[1]).append(dong(v));
                sep = ", ";
            }
            out.append(".\n");
        }
        return out.toString().trim();
    }

    private static Map<String, JSONObject> rates(String json) throws JSONException {
        JSONArray data = new JSONObject(json).getJSONArray("Data");
        Map<String, JSONObject> given = new LinkedHashMap<String, JSONObject>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject r = data.getJSONObject(i);
            String code = r.optString("currencyCode", "").trim();
            if (!code.isEmpty() && number(r, "sell") > 0) given.put(code, r);
        }
        if (given.isEmpty()) throw new JSONException("bảng tỷ giá trống");
        Map<String, JSONObject> out = new LinkedHashMap<String, JSONObject>();
        for (String code : NAMES.keySet()) if (given.containsKey(code)) out.put(code, given.remove(code));
        out.putAll(given);
        return out;
    }

    private static double number(JSONObject r, String key) {
        try {
            return Double.parseDouble(r.optString(key, "").replace(",", "").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 26160 -> "26.160", 164.52 -> "164,52": the Vietnamese way, decimals only on small rates. */
    static String dong(double v) {
        if (v <= 0) return "—";
        String s = String.format(Locale.US, v >= 1000 ? "%,.0f" : "%,.2f", v);
        s = s.replace(',', ' ').replace('.', ',').replace(' ', '.');
        return s.endsWith(",00") ? s.substring(0, s.length() - 3) : s;
    }

    private static String join(Iterable<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) b.append(b.length() > 0 ? ", " : "").append(p);
        return b.toString();
    }
}
