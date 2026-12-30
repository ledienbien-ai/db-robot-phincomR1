<p align="center">
  <img src="docs/images/logo.png" width="140" alt="DB-Robot">
</p>

<h1 align="center">DB-Robot Phicomm R1</h1>

<p align="center">
  Trợ lý giọng nói thông minh dành riêng cho loa Harman Phicomm R1.<br>
  <a href="https://dbrobot.vn/">dbrobot.vn</a> ·
  <a href="https://github.com/ledienbien-ai/db-robot-phincomR1/releases/latest">Tải bản mới nhất</a> ·
  <a href="install/HUONG_DAN_CAI_DAT.md">Hướng dẫn cài đặt</a>
</p>

---

DB-Robot biến chiếc loa Phicomm R1 thành trợ lý ảo nói tiếng Việt: gọi **"OK Nabu"**, hỏi bất cứ
điều gì, nghe nhạc, điều khiển nhà thông minh. Loa chỉ thu âm, nhận từ đánh thức và phát tiếng;
việc nhận dạng giọng nói, suy nghĩ và tổng hợp giọng đọc do máy chủ đảm nhiệm, nên loa đời cũ
(Android 5.1) vẫn chạy mượt.

Mọi thứ được cài đặt và điều khiển từ trình duyệt trên điện thoại hoặc máy tính — loa không cần
màn hình.

## Tính năng

- **Trò chuyện bằng giọng nói** — gọi "OK Nabu" (hoặc "Alexa", "Nabi ơi") rồi nói. Bấm nút trên
  đỉnh loa cũng đánh thức được; bấm lần nữa để ngắt lời hoặc cho loa nghỉ.
- **Trang điều khiển ngay trên loa** — mở `http://<IP-của-loa>:8088` từ bất kỳ thiết bị nào cùng
  mạng Wi-Fi. Có giao diện sáng (xanh, đồng bộ với dbrobot.vn) và tối.
- **Ra lệnh bằng giọng nói** — "mở bài Nơi này có anh", "tăng âm lượng lên 70", "mở VOV giao
  thông Hà Nội", "dừng nhạc" (xem [Lệnh giọng nói](#lệnh-giọng-nói)).
- **Radio** — 8 kênh VOV, mở bằng giọng nói hoặc bấm trong tab Media.
- **Nhóm loa** — nhiều loa DB-Robot phát cùng một bài, một kênh radio cùng lúc ở các phòng
  (xem [Nhóm loa](#nhóm-loa)).
- **Màn hình phụ** — một mạch ESP32-S3 gắn màn 2.8" cảm ứng hiển thị lời trò chuyện, bài đang
  phát, đồng hồ, thời tiết, báo thức của loa (xem [Màn hình phụ](#màn-hình-phụ-esp32-s3)).
- **Báo thức** — đặt giờ, chọn ngày lặp lại, báo bằng tiếng mặc định hoặc tệp âm thanh của bạn;
  bấm nút trên đỉnh loa để tắt (xem [Báo thức](#báo-thức)).
- **Podcast** — 15 chương trình podcast miễn phí bằng tiếng Việt và tiếng Anh, chạm là loa phát
  tập mới nhất; tìm thêm podcast khác ngay trong tab Media.
- **YouTube Music** — tìm trên YouTube và phát ra loa, hoặc xem video ngay trên trang điều khiển
  (xem [YouTube và Podcast](#youtube-và-podcast)).
- **Tắt nghe và gọi loa bằng tay** — hai nút trên trang điều khiển để tắt từ đánh thức khi
  không muốn loa xen vào (lúc nghe nhạc, xem tivi) và gọi loa khi cần.
- **Nghe nhạc** — tìm bài hát và phát ngay trên loa, có quang phổ theo nhạc, thanh âm lượng, nút
  phát / tạm dừng / bài kế. Nhạc tự tạm dừng khi bạn nói chuyện với loa và phát tiếp sau đó.
- **Đổi mạng Wi-Fi từ trang điều khiển** — quét các mạng quanh loa và chuyển loa sang mạng khác;
  sai mật khẩu thì loa tự quay lại mạng cũ.
- **Cài được cho loa mới chưa có Wi-Fi** — bộ cài cài qua mạng "Phicomm R1" do loa phát ra khi giữ
  nút 5 giây, rồi đưa loa vào Wi-Fi nhà. Loa mất mạng cũng đổi Wi-Fi được theo cách đó.
- **Chọn máy chủ bằng một nút bấm** — máy chủ DB-Robot hoặc Xiaozhi có sẵn, và ô nhập cho máy chủ
  riêng. Mã kích hoạt hiện ngay trên trang.
- **Dùng model AI của riêng bạn** — nhập API key của OpenAI, Google Gemini, OpenRouter, DeepSeek,
  Groq… và chọn model (cần máy chủ hỗ trợ, xem [bên dưới](#model-ai-riêng)).
- **Đúng giờ, đúng thời tiết nơi bạn ở** — nhập thành phố một lần; hỏi "mấy giờ rồi", "thời tiết
  hôm nay thế nào" là trợ lý trả lời theo nơi đặt loa (cần máy chủ hỗ trợ, xem
  [bên dưới](#vị-trí-và-thời-tiết)).
- **Giá vàng, giá xăng, lịch âm** — hỏi "giá vàng SJC hôm nay", "giá xăng RON 95", "hôm nay mùng
  mấy âm", "còn bao lâu tới Tết", "xem tử vi hôm nay cho người sinh 31/7/1999"; loa lấy giá thật và
  tự tính lịch âm (xem [bên dưới](#giá-vàng-giá-xăng-và-lịch-âm)).
- **Tự cập nhật qua mạng (OTA)** — loa tự kiểm tra bản mới; cập nhật bằng một nút bấm, hoặc bật
  tự động.
- **Phát ra loa Bluetooth** — ghép đôi loa hoặc tai nghe ngoài và phát mọi âm thanh ra đó.
- **Chỉnh âm thanh** — âm lượng, độ to, equalizer 5 dải, khuếch đại micro cho người nói từ xa,
  thu thử micro để nghe lại.
- **Đèn LED** — vòng đèn của loa đổi hiệu ứng theo trạng thái: đang nghe, đang trả lời, phát nhạc.
  Chọn hiệu ứng cho từng trạng thái trong danh sách có sẵn.
- **Home Assistant** — nối loa với Home Assistant trong nhà bằng token truy cập dài hạn (kể cả
  `http://homeassistant.local:8123`), chọn thiết bị rồi bảo trợ lý bật/tắt, chỉnh, hỏi trạng thái.
- **Thêm công cụ từ máy chủ MCP bất kỳ** — dán địa chỉ một máy chủ MCP (tìm kiếm web, lịch, ghi
  chú, nhà thông minh…), trợ lý dùng được công cụ của nó ngay (xem [Máy chủ MCP](#máy-chủ-mcp)).
- **Tự chạy khi cắm điện**, kèm khung chat và nhật ký hoạt động ngay trên trang điều khiển.

## Hình ảnh

<table>
  <tr>
    <td align="center"><img src="docs/images/settings.png" width="260" alt="Tab Settings"><br><b>Settings</b> — âm thanh, micro, đèn</td>
    <td align="center"><img src="docs/images/setup.png" width="260" alt="Tab System"><br><b>System</b> — máy chủ, máy chủ nhạc</td>
    <td align="center"><img src="docs/images/media.png" width="260" alt="Tab Media"><br><b>Media</b> — nhạc, radio, nút Tắt nghe / Gọi loa</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/ai-model.png" width="260" alt="Thẻ AI Model"><br><b>AI Model</b> — dùng API key riêng</td>
    <td align="center"><img src="docs/images/update.png" width="260" alt="Cập nhật phần mềm"><br><b>Cập nhật</b> — thông báo và nút cập nhật</td>
    <td align="center"><img src="docs/images/weather.png" width="260" alt="Vị trí và thời tiết"><br><b>Vị trí &amp; thời tiết</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/wifi.png" width="260" alt="Thẻ Wi-Fi"><br><b>Wi-Fi</b> — quét và đổi mạng cho loa</td>
    <td align="center"><img src="docs/images/chat.png" width="260" alt="Khung Chat có ảnh nền"><br><b>Chat</b> — nền hologram động hoặc ảnh tuỳ chọn</td>
    <td align="center"><img src="docs/images/media-dark.png" width="260" alt="Giao diện tối"><br><b>Giao diện tối</b></td>
  </tr>
</table>

## Cài đặt vào loa

Cần loa R1 và một máy tính hoặc điện thoại Android có Wi-Fi (cùng mạng với loa, nếu loa đã vào
Wi-Fi nhà bạn). Chỉ phải cài bằng cách này một lần; các bản sau cập nhật ngay trên trang điều khiển.

| Thiết bị | Cách cài |
|---|---|
| **Windows** | Tải [DB-Robot-R1-Setup.exe](https://github.com/ledienbien-ai/db-robot-phincomR1/releases/latest/download/DB-Robot-R1-Setup.exe) rồi bấm đúp. Nếu tệp .exe bị chặn, dùng [bản zip](https://github.com/ledienbien-ai/db-robot-phincomR1/releases/latest/download/DB-Robot-R1-Windows.zip): giải nén, bấm đúp `Cai-dat-DB-Robot.bat` |
| **Điện thoại Android** | Cài [Termux](https://f-droid.org/packages/com.termux/), dán lệnh bên dưới |
| **macOS, Linux** | Mở Terminal, dán lệnh bên dưới |

```
curl -fsSL https://github.com/ledienbien-ai/db-robot-phincomR1/releases/latest/download/install.sh | bash
```

Bộ cài tự tìm loa trong mạng và cài đặt (khoảng 2–3 phút). Tệp .exe chưa có chữ ký số nên Windows
có thể hiện "Windows protected your PC": bấm *More info* → *Run anyway*.

**Loa mới, chưa vào Wi-Fi nào?** Gõ `M` khi bộ cài hỏi địa chỉ loa. Bộ cài hướng dẫn giữ nút trên
đỉnh loa 5 giây để loa phát mạng Wi-Fi "Phicomm R1", cài qua địa chỉ `192.168.43.1`, rồi hỏi
tên và mật khẩu Wi-Fi nhà để chuyển loa sang.

Hướng dẫn từng bước và cách xử lý trục trặc: [install/HUONG_DAN_CAI_DAT.md](install/HUONG_DAN_CAI_DAT.md).

## Bắt đầu sử dụng

1. Mở `http://<IP-của-loa>:8088` trên trình duyệt.
2. Vào tab **System** → thẻ **Server** → bấm **DB-Robot**.
3. Nếu loa chưa được kích hoạt, mã kích hoạt hiện ngay bên dưới — nhập mã đó trên trang quản lý
   của máy chủ.
4. Trong thẻ **Vị trí & thời tiết**, nhập thành phố của bạn và chọn trong danh sách.
5. Gọi **"OK Nabu"** và bắt đầu trò chuyện.

### Trang điều khiển

| Tab | Có gì |
|---|---|
| **Settings** | Âm lượng và độ to · Equalizer · Nguồn mic · Khuếch đại mic (AGC) · Kiểm tra mic · Đèn LED · Định dạng âm thanh |
| **System** | Server · Máy chủ nhạc · Vị trí & thời tiết · Wi-Fi · Bluetooth · AI Model · Home Assistant · Wake word · Cập nhật phần mềm · Khởi động lại ứng dụng |
| **Media** | Trình phát nhạc, quang phổ, âm lượng, ô tìm bài hát; hàng YouTube, Radio, Podcast |

Hai nút nổi ở góc dưới bên phải mở khung **Chat** (gõ chữ thay cho nói, xem lại hội thoại) và
**Log** (nhật ký hoạt động của loa). Hai nút ở góc dưới bên trái là **Tắt nghe** và **Gọi loa**
(xem [Tắt nghe và gọi loa](#tắt-nghe-và-gọi-loa)). Trong khung Chat, nút hình ảnh ở góc trên cho
phép chọn **nền**: một trong 6 nền hologram động do trang tự vẽ, ảnh từ máy (JPG, PNG, GIF, WebP) hoặc link ảnh trên Internet. Lựa chọn được lưu trên loa nên thiết bị nào mở trang cũng thấy. Mỗi thẻ có dòng mô tả ngắn và mục **Chi tiết** giải thích cách chỉnh.

### Từ đánh thức

| Tên | Ghi chú |
|---|---|
| **OK Nabu** (mặc định) | Ổn định, không cần chỉnh |
| **Alexa** | Chỉnh được độ nhạy, riêng cho lúc yên lặng và lúc loa đang phát tiếng |
| **Nabi ơi** (thử nghiệm) | Chỉnh được ngưỡng |

Đổi từ đánh thức trong tab System → **Wake word**, rồi khởi động lại ứng dụng.

### Tắt nghe và gọi loa

Loa chỉ có micro, không có mạch khử tiếng vọng, nên tiếng nhạc hay tiếng tivi đôi khi bị nghe nhầm
thành từ đánh thức. Hai nút ở góc dưới bên trái trang điều khiển dành cho lúc đó:

| Nút | Tác dụng |
|---|---|
| **Tắt nghe** | Tắt từ đánh thức và kết thúc cuộc trò chuyện đang diễn ra. Nút chuyển sang màu đỏ "Đang tắt nghe"; bấm lần nữa để loa nghe lại. Loa tự nghe lại sau khi khởi động lại. |
| **Gọi loa** | Loa bắt đầu nghe ngay, giống như vừa được gọi tên — dùng được cả khi đang tắt nghe. |

Nút trên đỉnh loa vẫn đánh thức được trong mọi trường hợp. Muốn loa tự làm việc này mỗi khi phát
nhạc, bật **Tắt khi phát nhạc** trong tab System → **Wake word**: trong lúc có nhạc hoặc radio, loa
bỏ qua từ đánh thức, và nghe lại khi nhạc dừng.

## Máy chủ

DB-Robot nói chuyện với máy chủ theo giao thức [xiaozhi](https://github.com/78/xiaozhi-esp32). Thẻ
**Server** có ba lựa chọn:

| Máy chủ | Địa chỉ OTA | Âm thanh |
|---|---|---|
| **DB-Robot** (mặc định) | `https://sv1.dbrobot.vn/xiaozhi/ota/` | 16 kHz mono |
| **Xiaozhi** | `https://api.tenclass.net/xiaozhi/ota/` | 24 kHz mono |
| **Tuỳ chỉnh** | OTA URL của máy chủ xiaozhi-esp32-server của bạn | chỉnh ở tab Settings → Hệ thống |

Cách tạo tài khoản và gắn loa vào máy chủ DB-Robot (đăng nhập Console, lấy mã 6 số, thêm loa):
[Hướng dẫn kết nối máy chủ DB-Robot](https://dbrobot.vn/huongdan.html#huong-dan-console) — link
này cũng có ở cuối thẻ Server trên trang điều khiển.

Bấm một trong hai máy chủ có sẵn là kết nối ngay và loa tự đặt đúng định dạng âm thanh. Với máy chủ
tuỳ chỉnh, tốc độ lấy mẫu và số kênh ở tab Settings phải khớp với định dạng máy chủ gửi về; trang
điều khiển hiện cảnh báo đỏ khi hai bên lệch nhau.

### Model AI riêng

Thẻ **AI Model** cho phép dùng model và API key của chính bạn thay cho model của máy chủ. Chọn nhà
cung cấp (hoặc nhập địa chỉ tương thích OpenAI), dán API key, tải danh sách model, bấm **Test** để
kiểm tra rồi **Save**.

- Nút **Test** gọi thẳng nhà cung cấp từ loa, nên kiểm tra được key và model mà không cần máy chủ.
- Khi trò chuyện, loa gửi cấu hình này (trường `llm_config` trong gói `hello`, gồm cả API key) cho
  máy chủ đang kết nối. **Máy chủ phải đọc trường này thì model của bạn mới được dùng**; máy chủ
  xiaozhi-esp32-server nguyên bản bỏ qua nó.
- Loa không gửi API key hay token Home Assistant cho máy chủ Xiaozhi công cộng.
- **Dùng model của máy chủ** xoá cấu hình và key đã lưu trên loa.

## Home Assistant (nhà thông minh)

Loa tự gọi Home Assistant qua REST API với một token truy cập dài hạn, theo hai địa chỉ:

- **Trong nhà**: `http://homeassistant.local:8123` hoặc IP như `http://192.168.1.10:8123` — địa chỉ mà
  máy chủ trên Internet không với tới, nhưng loa thì có vì nó ở trong nhà.
- **Từ xa** (tuỳ chọn): địa chỉ Internet có HTTPS của cùng Home Assistant — Home Assistant Cloud
  (`https://xxxx.ui.nabu.casa`), DuckDNS + Let's Encrypt, hoặc Cloudflare Tunnel. Loa dùng địa chỉ này
  khi địa chỉ trong nhà không nối được, nên vẫn điều khiển được khi đặt ở nhà khác, văn phòng… Chứng
  chỉ được kiểm bằng danh sách gốc mới của ứng dụng (Android 5.1 không biết Let's Encrypt). Chứng chỉ
  tự ký và địa chỉ chỉ có trong VPN (Tailscale, ZeroTier) thì không dùng được.

Có thể chỉ điền một trong hai. Địa chỉ trả lời gần nhất được dùng trước trong 5 phút, để địa chỉ đang
hỏng không làm mỗi lệnh chậm thêm vài giây.

1. Trong Home Assistant: Hồ sơ (tên tài khoản, góc dưới bên trái) › **Bảo mật** › **Token truy cập dài
   hạn** › **Tạo token**, sao chép chuỗi token (chỉ hiện một lần).
2. Trang điều khiển của loa › tab **System** › thẻ **Home Assistant**: nhập địa chỉ **Trong nhà**,
   **Từ xa** (nếu có) và token, bấm **Kiểm tra** (kiểm từng địa chỉ, hiện phiên bản và tên nhà).
3. **Tải thiết bị**, đánh dấu những thiết bị loa được điều khiển, đặt **tên phòng** và **tên gọi** dễ
   nói (ví dụ `Phòng khách`, `Đèn trần`), bấm **Lưu**. Mục **Điều khiển thử** bật/tắt từng thiết bị
   ngay trên trang để kiểm tra.
4. Gọi loa và nói: "bật đèn phòng khách", "tắt tất cả đèn", "tắt hết đồ phòng ngủ", "đặt điều hoà 26
   độ", "đèn trần sáng 30 phần trăm", "mở rèm", "quạt tốc độ 50", "phòng ngủ đang bao nhiêu độ?".

Loa khai báo hai công cụ MCP cho trợ lý: `self.home.control` (`device`, `action`, `value`) và
`self.home.get_state` (`device`). Danh sách thiết bị đã lưu (phòng / tên / entity_id) nằm trong mô tả
công cụ, gửi lại mỗi phiên, nên trợ lý biết đúng tên và mã từng thiết bị. Loa tìm thiết bị theo tên
không dấu: tên phòng một mình là mọi thiết bị trong phòng, "tất cả …" là mọi thiết bị khớp, hai thiết
bị trùng tên thì trợ lý hỏi lại. Chưa chọn thiết bị nào thì loa tìm trong mọi thiết bị điều khiển được
của Home Assistant.

### Trợ lý của chính Home Assistant (Agent / Assist)

Thẻ Home Assistant còn có **Agent ID** (ví dụ `conversation.google_ai_conversation`) và **Assist** (bấm
**Quét Assist** để lấy danh sách trợ lý Assist và agent của Home Assistant). Có hai cách dùng:

- **Cùng máy chủ DB-Robot/Xiaozhi**: trợ lý có thêm công cụ `self.home.assist` — chuyển nguyên câu
  của người dùng cho agent của Home Assistant (agent đã chọn, hoặc agent của Assist đã chọn, hoặc mặc
  định) rồi đọc lại câu trả lời. Đã chọn agent hay Assist riêng thì trợ lý ưu tiên đường này cho mọi
  lệnh nhà thông minh; Home Assistant tự hiểu khu vực, tên gọi khác (alias) và thiết bị đã lộ diện.
  Nút **Thử Assist** gửi một câu thử.
- **Home Assistant làm máy chủ** (thẻ Server › **Home Assistant**): bỏ hẳn máy chủ xiaozhi. Gọi
  loa xong, loa mở WebSocket tới Home Assistant và chạy Assist đã chọn (`assist_pipeline/run`
  stt → intent → tts): micro gửi lên dạng PCM 16 kHz, STT và phát hiện im lặng của Home Assistant tìm
  câu nói, agent trả lời và điều khiển nhà, tiếng TTS tải về rồi phát trên loa. Nói tiếp được nếu
  agent còn chờ câu (`continue_conversation`), im 8 giây thì kết thúc. Assist phải có STT và TTS tiếng
  Việt (Home Assistant Cloud, hoặc Whisper/Piper). Ở chế độ này không có nhạc, radio, thời tiết của
  DB-Robot. Đổi lại bằng nút DB-Robot / Xiaozhi; áp dụng từ lần gọi loa kế tiếp, không cần khởi động lại.

`homeassistant.local` được tìm bằng một câu hỏi mDNS (Android 5.1 không tự làm được). Token chỉ đi
tới Home Assistant của bạn; từ 1.5.32 loa không gửi cấu hình Home Assistant (`ha_config`) cho máy chủ
trò chuyện nữa — mọi lệnh đều do loa tự làm.

## Lệnh giọng nói

Loa khai báo với máy chủ một bộ công cụ theo chuẩn MCP của xiaozhi (`"features":{"mcp":true}` trong
gói `hello`). Tên và tham số giống các thiết bị xiaozhi ESP32, nên máy chủ và lời nhắc viết cho
những thiết bị đó dùng được ngay với loa.

| Bạn nói | Công cụ | Tham số |
|---|---|---|
| "Mở bài …", "phát nhạc …" | `self.music.play_song` | `song_name`, `artist_name` (tuỳ chọn) |
| "Mở video …", "xem phim hoạt hình …" | `self.video.play` | `query` |
| "Dừng nhạc", "tắt radio", "tắt video" | `self.music.stop` | — |
| "Tăng/giảm âm lượng", "âm lượng 50" | `self.audio_speaker.set_volume` | `volume` 0–100 |
| "30 phút nữa tắt nhạc", "bỏ hẹn giờ tắt nhạc" | `self.music.sleep_timer` | `minutes` (0 = bỏ hẹn) |
| "Báo thức 6 giờ sáng mai", "3 giờ chiều nhắc tôi gọi cho mẹ" | `self.alarm.set` | `time` HH:mm, `days`, `date`, `label` (tuỳ chọn) |
| "Hẹn 10 phút luộc trứng" | `self.timer.set` | `hours`, `minutes`, `seconds`, `label` (tuỳ chọn) |
| "Có báo thức nào không?", "còn bao lâu nữa?" | `self.alarm.list` | — |
| "Bỏ báo thức 6 giờ" | `self.alarm.cancel` | `id` hoặc `all` |
| "Tắt chuông" (khi đang trò chuyện) | `self.alarm.stop_ringing` | — |
| "Âm lượng đang bao nhiêu?" | `self.get_device_status` | — |
| "Mở VOV1", "mở kênh giao thông" | `self.radio.play_station` | `station_name` |
| "Có những kênh radio nào?" | `self.radio.get_stations` | — |
| "Mấy giờ rồi?" | `self.get_local_time` | — |
| "Thời tiết hôm nay?" | `self.get_weather` | `city` (tuỳ chọn) |
| "Địa chỉ IP của bạn là gì?" | `self.network.get_ip_address` | — |
| "Bật đèn phòng khách", "đặt điều hoà 26 độ" | `self.home.control` | `device`, `action`, `value` |
| "Phòng ngủ đang bao nhiêu độ?", "đèn có bật không?" | `self.home.get_state` | `device` (tuỳ chọn) |
| "Giá vàng SJC hôm nay?", "vàng nhẫn bao nhiêu?" | `self.market.get_gold_price` | — |
| "Giá xăng RON 95?", "xăng tăng hay giảm?" | `self.market.get_fuel_price` | — |
| "Hôm nay mùng mấy âm?", "giờ hoàng đạo hôm nay?" | `self.calendar.get_lunar_date` | `date` dd/mm/yyyy (tuỳ chọn) |
| "Còn bao lâu tới Tết?", "rằm tháng giêng là ngày nào?" | `self.calendar.lunar_to_solar` | `day`, `month`, `year` và `leap` (tuỳ chọn) |
| "Xem tử vi hôm nay cho người sinh 31/7/1999" | `self.calendar.get_horoscope_facts` | `birth_date` dd/mm/yyyy |

`self.music.set_display_mode` cũng được khai báo cho tương thích, nhưng loa không có màn hình nên
nó chỉ trả lời rằng không có gì để đổi.

**Địa chỉ IP.** Loa không có màn hình, nên muốn biết địa chỉ để mở trang điều khiển thì hỏi loa:
"địa chỉ IP của bạn là gì?". Loa đọc từng chữ số ("một chín hai, chấm, một sáu tám…") và cách mở
trang điều khiển. Khi địa chỉ thay đổi — đổi mạng Wi-Fi, bộ phát cấp địa chỉ khác, hoặc loa vừa được
kích hoạt lại với máy chủ — loa tự đọc địa chỉ mới một lần, trừ khoảng 22 giờ đến 7 giờ sáng. Tắt
việc tự đọc bằng công tắc **Đọc to địa chỉ IP khi địa chỉ thay đổi** trong thẻ Wi-Fi.

Nhạc và radio bắt đầu ngay sau khi trợ lý nói xong câu trả lời. Máy chủ phải hỗ trợ MCP trên thiết
bị; các bản xiaozhi-esp32-server gần đây có sẵn.

Radio gồm 8 kênh: VOV1, VOV2, VOV3, VOV4, VOV5, VOV Giao thông Hà Nội, VOV Giao thông TP.HCM và
VOV Mekong FM. Đài phát các kênh này dưới dạng HLS qua https; loa tự đọc luồng đó và chuyển cho
trình phát trên máy (`media/HlsAudioStream.java`), mỗi kênh có địa chỉ dự phòng.

## Máy chủ MCP

Ngoài các công cụ có sẵn ở trên, trợ lý có thể dùng công cụ của **bất kỳ máy chủ MCP nào** bạn thêm
vào thẻ **Máy chủ MCP** (tab System): đặt tên, dán địa chỉ, thêm token nếu máy chủ cần, bấm
**Test** để xem danh sách công cụ rồi **Save**. Công cụ `search` của máy chủ tên `web` hiện với trợ
lý là `web.search`, cạnh các công cụ `self.*` của loa.

- **Kiểu kết nối:** Streamable HTTP (địa chỉ thường kết thúc bằng `/mcp`) và kiểu cũ HTTP+SSE (địa
  chỉ kết thúc bằng `/sse`). Ví dụ không cần key: `https://mcp.deepwiki.com/mcp` (hỏi về tài liệu
  của một repo GitHub).
- **Máy chủ chạy bằng dòng lệnh** (stdio, phần lớn máy chủ cài bằng `npx` hay `uvx`): loa không chạy
  được chúng, nên chạy chúng trên máy tính hoặc NAS cùng mạng qua một cổng chuyển, ví dụ
  ```
  npx -y supergateway --stdio "npx -y @modelcontextprotocol/server-everything" --outputTransport streamableHttp --stateful --port 8000
  ```
  rồi nhập `http://<IP-máy-đó>:8000/mcp`.
- **Token** được gửi dưới dạng `Authorization: Bearer …`, lưu trên loa, không hiện lại trên trang
  điều khiển; để trống ô token khi sửa là giữ token đã lưu.
- **Không làm chậm loa:** máy chủ trợ lý hỏi danh sách công cụ mỗi lần bắt đầu trò chuyện, và loa
  trả lời ngay từ bản đã lưu; danh sách được lấy lại ở nền 10 phút một lần và mỗi khi bấm Save. Máy
  chủ MCP tạm tắt thì loa vẫn trả lời bình thường, chỉ công cụ của nó báo lỗi khi được gọi.

Cần máy chủ trợ lý hỗ trợ MCP trên thiết bị (xiaozhi-esp32-server bản gần đây có sẵn), như các công
cụ có sẵn.

## Vị trí và thời tiết

Máy chủ không biết loa của bạn đặt ở đâu, nên khi được hỏi giờ nó trả lời theo đồng hồ của chính
nó — có thể lệch múi giờ. Thẻ **Vị trí & thời tiết** trong tab System khắc phục việc đó: nhập tên
thành phố, chọn đúng nơi trong danh sách, loa lưu toạ độ và múi giờ rồi tự lấy thời tiết (từ
[Open-Meteo](https://open-meteo.com/), không cần API key).

Loa đưa thông tin này cho trợ lý qua hai công cụ `self.get_local_time` và `self.get_weather` (xem
[Lệnh giọng nói](#lệnh-giọng-nói)); hỏi thời tiết của một thành phố khác cũng được. Chưa chọn thành phố thì loa dùng múi
giờ Việt Nam và chưa có thời tiết.

## Giá vàng, giá xăng và lịch âm

Hỏi giá hôm nay thì mô hình AI thường đoán theo dữ liệu nó đã học, nên loa tự đi lấy giá:

- **Giá vàng** từ bảng giá của PNJ (`edge-api.pnj.io`, không cần key): vàng miếng SJC, nhẫn trơn
  999.9, vàng nữ trang 24K, 18K, 14K…, mua vào và bán ra, đọc theo triệu đồng một lượng và một chỉ.
  Trang của SJC chặn truy cập tự động (Cloudflare), nên loa dùng PNJ, bảng này có cả vàng miếng SJC.
- **Giá xăng dầu** Petrolimex vùng 1, vùng 2 và PVOIL, kèm mức tăng giảm của kỳ điều chỉnh gần nhất,
  đọc từ bảng của [giaxanghomnay.com](https://giaxanghomnay.com/) (trang của Petrolimex mã hoá yêu
  cầu, PVOIL chặn truy cập tự động).

Giá được giữ 10 phút, nên hỏi tiếp ("còn vàng nhẫn thì sao?") không phải tải lại. Nguồn đổi giao
diện thì công cụ báo lỗi chứ không đọc sai giá; phần đọc nằm trong `market/MarketPrices.java`, có
test chạy trên dữ liệu thật đã lưu.

**Lịch âm** được tính ngay trên loa, không cần mạng, theo thuật toán của Hồ Ngọc Đức ở múi giờ
UTC+7 (lịch Việt Nam, có năm lệch một ngày so với lịch Trung Quốc như Tết 1985). Loa trả lời ngày
âm, tháng nhuận, can chi, giờ hoàng đạo, đổi ngày âm sang dương ("còn bao nhiêu ngày tới Tết"), và
đưa cho trợ lý các dữ kiện để xem tử vi hằng ngày theo ngày sinh: tuổi, mệnh, cung hoàng đạo, ngày
hôm nay hợp hay xung với tuổi. "Hôm nay" là theo múi giờ của thành phố đã chọn ở thẻ
[Vị trí & thời tiết](#vị-trí-và-thời-tiết).

## Đổi mạng Wi-Fi

Thẻ **Wi-Fi** trong tab System cho biết loa đang dùng mạng nào (tên mạng, địa chỉ IP, băng tần) và
liệt kê các mạng trong vùng sóng. Bấm **Quét mạng**, chọn mạng, nhập mật khẩu rồi bấm **Kết nối**;
**Mạng ẩn…** dành cho mạng không phát tên.

Loa được điều khiển qua chính kết nối Wi-Fi đang đổi, nên việc đổi mạng được làm theo cách luôn có
đường lui:

- Nếu sau khoảng 30 giây loa chưa vào được mạng mới (sai mật khẩu, sóng yếu), nó quay lại mạng cũ
  và trang điều khiển báo lỗi.
- Mạng loa đang dùng không đổi mật khẩu hay xoá được từ trang này.
- Các mạng đã lưu khác vẫn được giữ, loa có thể tự vào lại khi mạng mới biến mất.

Khi đã sang mạng mới, loa có thể nhận địa chỉ IP khác: nối điện thoại vào cùng mạng đó rồi tìm địa
chỉ của loa trong danh sách thiết bị của bộ phát Wi-Fi. Mạng doanh nghiệp (802.1X) chưa được hỗ trợ.

### Khi loa không vào được mạng nào

Đổi bộ phát, đổi mật khẩu Wi-Fi hay mang loa đi nơi khác thì loa không còn mạng để vào, và trang
điều khiển ở địa chỉ cũ không mở được nữa. Đưa loa về chế độ cài đặt mạng:

1. Giữ nút trên đỉnh loa (nút nguồn) khoảng 5 giây: loa phát mạng Wi-Fi **Phicomm R1**. Ở chế độ
   này loa có địa chỉ `192.168.43.1`.
2. Nối điện thoại hoặc máy tính vào mạng **Phicomm R1**, mở `http://192.168.43.1:8088` → tab
   **System** → thẻ **Wi-Fi**.
3. Bấm **Quét mạng** hoặc **Mạng ẩn…** để gõ tên mạng, nhập mật khẩu, bấm **Kết nối**. Loa ngừng
   phát và vào mạng đó; sai mật khẩu thì sau khoảng một phút loa phát lại mạng **Phicomm R1** để
   bạn thử lần nữa.
4. Nối thiết bị trở lại Wi-Fi nhà. Trang điều khiển đang mở tự tìm loa trong mạng và hiện địa chỉ mới.

Loa không vừa phát Wi-Fi vừa nghe được các mạng xung quanh, nên **Quét mạng** trong chế độ này làm
mạng của loa tắt khoảng 15 giây rồi hiện lại. Việc phát mạng "Phicomm R1" là của phần mềm gốc trên
loa (bật bằng nút bấm); DB-Robot không tự phát Wi-Fi, nó chỉ làm cho thẻ Wi-Fi dùng được ở chế độ đó.

## Máy chủ nhạc

Tab Media và lệnh "mở bài …" phát nhạc từ một máy chủ nhạc qua HTTP. Bản phát hành chính thức
(tải ở mục Releases hoặc tự cập nhật trên loa) đã kèm máy chủ nhạc của DB-ROBOT, lấy nhạc từ
**YouTube** — dùng ngay, không phải cài gì.

**Bản tự build từ mã nguồn không kèm máy chủ nhạc** (địa chỉ không nằm trong mã, xem
[Build](#build)): hãy dựng máy chủ nhạc riêng rồi nhập địa chỉ vào ô **Tuỳ chỉnh** của thẻ **Máy
chủ nhạc** trong tab System. Máy chủ nhạc của DB-ROBOT là dịch vụ riêng cho bản phát hành chính
thức, vui lòng không dùng cho bản build khác. Máy chủ cần các địa chỉ:

| Địa chỉ | Trả về |
|---|---|
| `GET /stream_pcm?song=<tên bài>` | Bài khớp nhất: JSON `{"success":true,"title":…,"artist":…,"thumbnail":…,"audio_url":"/stream_mp3?id=…"}` |
| `GET <audio_url>` | Luồng MP3 của bài hát |
| `GET /youtube?id=<mã video>` | Chuẩn bị một video đã chọn trên trang điều khiển; JSON như trên, `audio_url` = `/stream_mp3?id=yt_<mã>` |
| `GET /video_mjpeg?id=<mã>&ss=<giây>` | Hình của bài đang phát cho màn hình phụ (nút "Hình") |
| `GET /yt/search?q=` và `GET /yt/play?id=&w=&h=&fps=&rate=&t=` | Video YouTube: tìm, rồi một luồng "DBYT" gồm ảnh JPEG và tiếng PCM xen kẽ (lệnh "mở video …") |

Loa tự giải mã và phát MP3, nên nhạc không đi qua đường thoại của trợ lý.

### Video YouTube (1.5.35)

"Mở video …" (công cụ `self.video.play`) hoặc nút **loa + màn hình** ở một video trong mục YouTube
của tab Media: loa hỏi `/yt/search` của máy chủ nhạc, rồi mở `/yt/play` cho video tìm được (video
bị YouTube chặn thì thử video kế). Loa phát phần tiếng (44,1 kHz mono) và giữ phần hình; màn hình
phụ tự mở hình, lấy từ chính loa ở `http://<loa>:8088/video_mjpeg` — mỗi ảnh chỉ được gửi khi tiếng
đã phát tới đó, nên hình và tiếng khớp nhau, và tạm dừng là hình đứng theo. Một video chỉ chiếm
một luồng của máy chủ nhạc (máy chủ cho tối đa hai), các thiết bị xiaozhi khác dùng máy chủ như cũ.
Khi trò chuyện, màn hình phụ vẽ câu trả lời thành hình (1.5.38): thời tiết, giá vàng, giá xăng,
lịch âm, phép tính, quốc kỳ, lệnh nhà thông minh; câu trả lời chạy thành phụ đề bên dưới.

Trên màn hình phụ còn có ứng dụng **YouTube** trong menu Ứng dụng (1.5.36): chọn chủ đề có sẵn
hoặc gõ tên video, chạm một video để mở. Video không phát chung cho nhóm loa. Không tua được video. Luồng đứt giữa chừng thì loa tự nối lại
từ chỗ đang phát (`media/YtVideoEngine.kt`, `media/VideoRelay.kt`).

## Báo thức

Thẻ **Báo thức** trong tab System:

- **+ Thêm** → chọn giờ, các ngày lặp lại (T2…CN; không chọn ngày nào = báo một lần rồi tự tắt),
  âm thanh và ghi chú, rồi **Lưu**. Tối đa 12 báo thức; công tắc bên phải bật/tắt từng cái.
- **Âm thanh**: tiếng mặc định có sẵn trong ứng dụng, hoặc **Tải âm thanh lên…** một tệp MP3, M4A,
  AAC, OGG, WAV hay FLAC (tối đa 15 MB, 10 tệp, lưu trên loa). Nút ▶ phát thử 12 giây trên loa.
- **Âm lượng báo**: loa chuyển sang mức này khi báo (tiếng to dần trong 20 giây đầu) rồi trả lại
  âm lượng cũ khi tắt.
- **Tắt**: bấm nút trên đỉnh loa, hoặc thanh **Tắt báo thức** hiện ở đầu trang điều khiển. Không ai
  tắt thì loa tự tắt sau 10 phút. Nhạc đang phát tạm dừng và phát tiếp sau đó; trong lúc báo, loa
  không nghe từ đánh thức.

- **Bằng giọng nói**: "báo thức 6 giờ sáng mai", "hẹn 10 phút", "30 phút nữa tắt nhạc", "bỏ báo thức
  6 giờ" (xem [Lệnh giọng nói](#lệnh-giọng-nói)). Hẹn giờ đang chạy hiện trong thẻ này, bấm ✕ để huỷ.
  Đến giờ loa đổ chuông, không đọc lời nhắc. Huỷ một báo thức lặp lại bằng giọng nói chỉ tắt nó đi.

Giờ báo theo múi giờ của thẻ **Vị trí & thời tiết**. Báo thức nằm trên loa (AlarmManager), không cần
máy chủ hay Internet; sau khi mất điện, loa tự hẹn lại khi đồng hồ đã đúng giờ.

## Nhóm loa

Thẻ **Nhóm loa & màn hình phụ** trong tab System:

- **Tên loa này** — tên hiện ở các loa khác và trên màn hình phụ.
- **Tìm loa trong mạng** — liệt kê các loa DB-Robot khác cùng Wi-Fi (cần bản 1.5.15 trở lên).
  Đánh dấu loa muốn phát cùng, rồi bật **Phát cùng các loa trong nhóm**.
- Từ đó loa này là **loa chính**: bài hát (từ tab Media hay ra lệnh bằng giọng nói), kênh radio,
  tập podcast phát ở đây được gửi sang các loa đã chọn. Mọi loa chuẩn bị xong rồi **cùng bắt đầu**
  theo hiệu lệnh của loa chính; tạm dừng, phát tiếp, bài kế, dừng, tua đều đi theo. Thanh trượt
  cạnh mỗi loa chỉnh âm lượng loa đó.

Các loa lệch nhau chỉ vài chục mili giây — đủ cho nhạc ở nhiều phòng, nhưng không dùng để ghép
hai loa thành cặp stereo đặt cạnh nhau. Lời trò chuyện với trợ lý vẫn chỉ phát ở loa được gọi.

## Màn hình phụ ESP32-S3

Loa không có màn hình, nên có thể gắn thêm một màn hình phụ: mạch **ESP32-S3-DevKitC-1 N16R8** và
màn **2.8" SPI TFT 240×320 cảm ứng** (ST7789 hoặc ILI9341). Màn hình vào cùng Wi-Fi, tự tìm loa và
hiển thị: khuôn mặt và lời trò chuyện khi đang nói chuyện; tên bài, phổ âm thanh, thời gian và nút
điều khiển khi phát nhạc; đồng hồ lớn, thời tiết, báo thức sắp tới lúc rảnh; nút tắt khi báo thức
reo. Một loa có thể có nhiều màn hình.

Nối dây, nạp firmware (`DBR1-Display-ESP32S3.bin` trong mỗi bản phát hành, nạp bằng trình duyệt
được) và cài đặt: [display-esp32s3/README.md](display-esp32s3/README.md).

| Màn hình | ESP32-S3 | | Màn hình | ESP32-S3 |
|---|---|---|---|---|
| VCC | 3V3 | | LED | GPIO 21 |
| GND | GND | | SDO (MISO) | để trống |
| CS | GPIO 10 | | T_CLK | GPIO 12 |
| RESET | GPIO 14 | | T_CS | GPIO 1 |
| DC | GPIO 9 | | T_DIN | GPIO 11 |
| SDI (MOSI) | GPIO 11 | | T_DO | GPIO 13 |
| SCK | GPIO 12 | | T_IRQ | GPIO 2 |

## YouTube và Podcast

Hai hàng mới trong tab Media, ngay trên và dưới hàng Radio:

- **YouTube** — bấm **YouTube Music**: ô tìm kiếm chuyển sang tìm trên YouTube (dán link video cũng
  được). Bấm **Tìm** là loa phát ngay bài khớp nhất, như khi ra lệnh "mở bài …"; các kết quả còn
  lại hiện bên dưới và nằm trong danh sách phát tiếp. Mỗi kết quả có hai nút:
  - **▶ — phát ra loa** (bấm lần nữa để tạm dừng). Máy chủ nhạc lấy âm thanh của video và đổi sang
    MP3, đúng đường của lệnh phát nhạc bằng giọng nói.
  - **Nút loa + màn hình — phát video**: tiếng ra loa, hình lên màn hình phụ (xem
    [Video YouTube](#video-youtube-1535)). Không có cho video LIVE.
  - **Nút màn hình — xem trên thiết bị này.** Trình phát nhúng của YouTube thế chỗ trình phát của
    loa cho tới khi bấm ✕; hết video thì tự sang video kế. Phát trên điện thoại hoặc máy tính đang
    mở trang, loa không bị đụng tới. Một số video bị chủ kênh chặn phát nhúng; khi đó trang báo lỗi
    và có nút mở trên YouTube.

  Việc tìm kiếm do loa làm hộ (trình duyệt không được phép tự hỏi YouTube), xem
  `media/YouTubeSearch.java`.
- **Podcast** — chạm một chương trình là loa phát tập mới nhất, như chạm một kênh radio; danh sách
  60 tập gần nhất hiện bên dưới để chọn tập khác, và nút Bài kế đi lần lượt các tập cũ hơn. **Tìm
  podcast** tìm trong danh bạ Apple Podcasts (miễn phí, không cần tài khoản). Mỗi chương trình được
  ghi bằng mã Apple Podcasts nên khi chương trình đổi nơi lưu trữ, loa vẫn tìm được địa chỉ mới.
  Tập podcast được loa tải qua chứng chỉ gốc riêng của ứng dụng rồi chuyển cho trình phát trên máy,
  có hỗ trợ tua (`media/Podcasts.java`, `/podcast/stream`).

Chương trình có sẵn: Tri Kỷ Cảm Xúc, Have A Sip, Giang ơi Radio, Đọc truyện đêm khuya (Đài Hà
Nội), Thời sự VOV, VnExpress Hôm nay, Podcast VietNamNet, 5 Phút Chuyện Thị Trường, Spiderum, HIEU.TV, Better
Version, Minh Niệm, Vì sao thế nhỉ!, Kho truyện cổ tích, 6 Minute English (BBC).

## Cập nhật phần mềm

Loa đọc tệp `update.json` của bản phát hành mới nhất trên GitHub vài giờ một lần. (Android 5.1 của
loa không còn tin được chứng chỉ của nhiều trang web ngày nay, nên ứng dụng mang theo danh sách
chứng chỉ gốc hiện hành trong `assets/cacert.pem` — xem `net/Https.java`.) Khi có bản mới,
trang điều khiển hiện thông báo ở đầu trang; vào tab System → **Cập nhật phần mềm** → **Cập nhật
ngay**. Loa tải bản mới, đối chiếu mã SHA-256, cài đặt rồi tự chạy lại sau 2–3 phút; mọi cài đặt
được giữ nguyên. Bật **Tự động cập nhật** thì loa tự cài khi đang rảnh (không trò chuyện, không
phát nhạc).

Loa chỉ nhận một kết nối adb tại một thời điểm, và việc tự cài đặt cần chính kết nối đó. Nếu một
máy tính trong mạng đang nối adb tới loa, trang điều khiển sẽ báo "Loa đang được một máy tính điều
khiển qua adb": chạy `adb disconnect` trên máy tính đó (hoặc tắt máy) rồi bấm **Cập nhật ngay**
lần nữa. Bộ cài trong thư mục `install/` tự ngắt kết nối khi chạy xong.

## Dành cho nhà phát triển

### Build

GitHub Actions build APK mỗi lần đẩy lên `main` (tải ở mục *Artifacts* của lần chạy). Build trên
máy cần JDK 17, Android SDK 35, NDK 27 và CMake 3.22.1:

```
./gradlew :app:assembleRelease
```

Máy chủ nhạc mặc định **không nằm trong mã nguồn**. Lúc build, `app/build.gradle.kts` lấy nó từ
biến môi trường `DBR_MUSIC_URL`, hoặc từ dòng `dbr.musicUrl=<địa chỉ>` trong `local.properties`
(tệp này không được commit). Không có cả hai thì bản build không có máy chủ nhạc mặc định; người
dùng nhập địa chỉ máy chủ của mình trên trang điều khiển. Workflow GitHub Actions đọc secret
`DBR_MUSIC_URL` của repo (Settings → Secrets and variables → Actions); fork không có secret này.
Ở repo gốc, workflow từ chối phát hành (tag `v*`) khi chưa đặt secret này, để bản phát hành chính
thức luôn có máy chủ nhạc.

Máy chủ nhạc dùng HTTPS với chứng chỉ Let's Encrypt (hoặc CA mới khác mà Android 5.1 không có)
vẫn chạy được từ 1.5.39: loa hỏi máy chủ bằng bộ chứng chỉ gốc kèm trong ứng dụng, và bài hát được
phát qua `http://127.0.0.1:8088/music/stream` trên chính loa (chỉ chuyển tiếp địa chỉ thuộc máy
chủ nhạc đã cài).

Bản release là bản để chạy trên loa (đã tối ưu bằng R8). `applicationId` là `vn.dbrobot.r1`,
`minSdk` 22.

### Cấu trúc mã nguồn

| Đường dẫn | Nội dung |
|---|---|
| `app/src/main/assets/control.html` | Toàn bộ trang điều khiển (một tệp, không dùng framework) |
| `…/voicebot/control/ControlServer.kt` | Máy chủ web trên loa (cổng 8088) và các địa chỉ `/api/*` |
| `…/voicebot/data/AppConfig.kt`, `Settings.kt` | Giá trị mặc định và cài đặt lưu trên loa |
| `…/voicebot/data/ServerProvisioner.kt` | Hỏi OTA, lấy địa chỉ WebSocket và mã kích hoạt |
| `…/voicebot/protocol/WebsocketProtocol.kt` | Kết nối tới máy chủ xiaozhi |
| `…/voicebot/domain/voice/VoiceAssistant.kt` | Vòng đời đánh thức → nghe → trả lời |
| `…/voicebot/data/voice/` | Từ đánh thức, thu âm, phát âm, đèn LED |
| `…/voicebot/media/LocalMusicPlayer.kt` | Phát nhạc từ máy chủ nhạc, lấy quang phổ |
| `…/voicebot/weather/` | Vị trí, múi giờ, thời tiết (`Weather.java`, `LocationManager.kt`) |
| `…/voicebot/mcp/` | Công cụ MCP cho trợ lý (`DeviceMcp.java`, `DeviceTools.kt`); kết nối tới máy chủ MCP khác (`RemoteMcpClient.java`, `RemoteMcpServers.java`) |
| `…/voicebot/market/MarketPrices.java` | Giá vàng (PNJ) và giá xăng dầu (Petrolimex, PVOIL) |
| `…/voicebot/lunar/` | Lịch âm Việt Nam, can chi, giờ hoàng đạo, dữ kiện tử vi (`LunarCalendar.java`, `LunarAnswers.java`) |
| `…/voicebot/alarm/AlarmBook.java`, `AlarmScheduler.kt`, `AlarmRinger.kt` | Báo thức: quy tắc giờ báo, hẹn giờ, phát chuông |
| `…/voicebot/media/Podcasts.java`, `YouTubeSearch.java` | Danh sách podcast, đọc RSS, chuyển tập cho trình phát; tìm video YouTube cho trang điều khiển |
| `…/voicebot/media/RadioStations.java`, `HlsAudioStream.java`, `MusicService.kt` | Danh sách kênh radio, đọc luồng HLS của đài; phát nhạc/radio theo lệnh giọng nói |
| `…/voicebot/domain/voice/VoiceGate.kt` | Tắt nghe từ đánh thức và gọi loa từ trang điều khiển |
| `…/voicebot/link/SpeakerLink.kt` | Dịch vụ UDP cổng 8089: các loa tìm nhau, màn hình phụ nhận trạng thái và phổ âm thanh |
| `…/voicebot/link/GroupSync.kt` | Nhóm loa: loa chính gửi bài cho các loa khác, cùng bắt đầu, chuyển lệnh tạm dừng/tua |
| `display-esp32s3/` | Firmware màn hình phụ ESP32-S3 (ESP-IDF, LVGL) và tệp `.bin` đã build |
| `…/voicebot/net/Https.java` | Kết nối https với danh sách chứng chỉ gốc đi kèm ứng dụng |
| `…/voicebot/net/WifiSetup.java` | Quét Wi-Fi và chuyển loa sang mạng khác, kể cả từ chế độ cài đặt mạng "Phicomm R1"; thất bại thì quay lại trạng thái cũ |
| `…/voicebot/net/SpeakerAddress.java` | Địa chỉ IP của loa và cách đọc nó thành lời |
| `…/voicebot/control/ChatBackground.java` | Lưu lựa chọn nền và ảnh nền của khung Chat trên loa |
| `…/voicebot/update/` | Tự cập nhật: `Updater.java`, `AdbLoopback.java`, `UpdateManager.kt` |
| `install/` | Bộ cài cho người dùng và script đóng gói bản phát hành |
| `install/win/`, `install/make-setup-exe.py` | Chương trình khởi chạy của bộ cài Windows một tệp và công cụ ghép tệp vào nó |
| `.github/workflows/build-apk.yml` | Build và phát hành |

(`…/voicebot` là `app/src/main/java/info/dourok/voicebot`.)

### Phát hành bản mới

1. Tăng `versionCode` **và** `versionName` trong `app/build.gradle.kts`; thêm mục
   `## v<versionName>` vào `RELEASE_NOTES.md`.
2. Đẩy lên `main` và chờ build xong.
3. `git tag v<versionName>` rồi `git push origin v<versionName>` (hoặc bấm *Run workflow* và tích
   *Phát hành*). Workflow gắn APK, `update.json` và bộ cài vào một GitHub Release; các loa thấy bản
   mới trong vòng vài giờ.

Bộ cài Windows một tệp (`DB-Robot-R1-Setup.exe`) là chương trình khởi chạy dựng sẵn
`install/win/setup-stub.exe` với `install.ps1`, APK và tệp hướng dẫn dán vào cuối
(`install/make-setup-exe.py`). Khi chạy, nó chép các tệp đó ra `%LOCALAPPDATA%\DB-Robot-R1` rồi
chạy `install.ps1`; không ghi registry, không cần quyền quản trị. Mã nguồn của chương trình khởi
chạy là `install/win/setup-stub.c`; chỉ khi sửa nó mới phải dựng lại bằng `install/win/build-stub.sh`
(cần trình biên dịch Zig) rồi commit tệp `.exe` mới.

Khoá ký APK (`app/dbrobot.keystore`) nằm công khai trong repo để bản nào cũng cài đè được lên bản
nào, nên chữ ký không chứng minh APK do ai làm ra. Thứ bảo vệ đường cập nhật là `update.json` chỉ
được tải qua https từ repo này, kèm SHA-256 của APK — đừng đổi `AppConfig.UPDATE_URL` sang http.

## Giấy phép và thương hiệu

Phần mã do DB-ROBOT viết được cấp phép theo [Apache License 2.0](LICENSE): được dùng, sửa và phân
phối lại, kể cả cho mục đích thương mại, miễn là **giữ nguyên tệp [NOTICE](NOTICE)** và ghi rõ
những chỗ đã sửa. Mã kế thừa và thư viện của bên thứ ba thuộc về tác giả của chúng, liệt kê trong
NOTICE và mục [Ghi công và nguồn](#ghi-công-và-nguồn).

**Thương hiệu.** Tên "DB-Robot" / "DB-ROBOT", logo và tên miền dbrobot.vn **không** nằm trong
giấy phép (Apache-2.0, điều 6). Nếu bạn phát hành bản đã sửa:

- đổi tên ứng dụng và `applicationId`, không dùng logo DB-Robot;
- không trỏ tới các máy chủ của DB-ROBOT (máy chủ trợ lý, máy chủ nhạc, máy chủ cập nhật) nếu
  chưa được DB-ROBOT đồng ý — hãy dựng máy chủ của riêng bạn;
- được ghi "dựa trên DB-Robot R1" kèm liên kết về kho mã này.

**Đóng góp.** Pull request được nhận theo cùng giấy phép Apache-2.0 (điều 5).

## Liên hệ

**DB-ROBOT** — cộng đồng phát triển chatbot AI Xiaozhi tại Việt Nam. Theo dõi và liên hệ để nhận
hỗ trợ và bản cập nhật mới nhất:

- Trang chủ: [dbrobot.vn](https://dbrobot.vn) · [Hướng dẫn](https://dbrobot.vn/huongdan.html) · [Liên hệ](https://dbrobot.vn/lienhe.html)
- Facebook: [hoanganhsell](https://www.facebook.com/hoanganhsell)
- Zalo: [nhóm DB-ROBOT](https://zalo.me/g/pn14qw8qjp7iveodvyny)
- YouTube: [@hoanganhsell](https://www.youtube.com/@hoanganhsell)
- TikTok: [@hoanganhsell0612](https://www.tiktok.com/@hoanganhsell0612)

Thiết kế và phát triển: DB_ROBOT — Copyright © 2026 - by @hoanganhsell.

## Ghi công và nguồn

DB-Robot Phicomm R1 được phát triển từ các dự án nguồn mở sau; xin cảm ơn các tác giả.

- [kuteo-git/xiaozhi-android](https://github.com/kuteo-git/xiaozhi-android) — bản xiaozhi cho loa
  R1 mà dự án này kế thừa trực tiếp: kiến trúc ứng dụng, trang điều khiển, ba engine từ đánh thức,
  nút cứng, đèn LED, Bluetooth.
- [douo/xiaozhi-android](https://github.com/douo/xiaozhi-android) — ứng dụng xiaozhi cho Android
  mà bản trên phát triển từ đó.
- [78/xiaozhi-esp32](https://github.com/78/xiaozhi-esp32) và
  [xinnan-tech/xiaozhi-esp32-server](https://github.com/xinnan-tech/xiaozhi-esp32-server) — giao
  thức và máy chủ xiaozhi.
- [Snowboy](https://github.com/Kitt-AI/snowboy) (từ đánh thức "Alexa") và
  [microWakeWord](https://github.com/kahrendt/microWakeWord) (từ đánh thức "OK Nabu"). Thư viện
  `libmicro_wake_word_jni.so` của "OK Nabu" là bản dựng sẵn đi kèm mã nguồn kuteo-git, có nguồn gốc
  từ ứng dụng AI Box Plus.
- [TienHuyIoT/xiaozhi-esp32_vietnam](https://github.com/TienHuyIoT/xiaozhi-esp32_vietnam) (MIT) —
  danh sách kênh radio VOV và mô tả các công cụ nhạc, radio.
- [certifi](https://github.com/certifi/python-certifi) — danh sách chứng chỉ gốc của Mozilla
  (`assets/cacert.pem`).
- [Open-Meteo](https://open-meteo.com/) — dữ liệu thời tiết và tìm địa danh (miễn phí cho mục đích
  phi thương mại).
- [Opus](https://opus-codec.org/), [OkHttp](https://square.github.io/okhttp/),
  [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd), [TensorFlow Lite](https://www.tensorflow.org/lite).

- Cộng đồng: [hoanglt1223](https://github.com/hoanglt1223) — công cụ giá vàng, giá xăng, lịch âm,
  tử vi và kết nối máy chủ MCP bất kỳ (#1, #2).
- Firmware màn hình phụ: [LVGL](https://lvgl.io) (MIT), [Be Vietnam Pro](https://github.com/bettergui/BeVietnamPro)
  (SIL OFL 1.1), [Font Awesome Free](https://fontawesome.com) (biểu tượng CC BY 4.0),
  [Twemoji](https://github.com/twitter/twemoji) (Twitter, Inc. và các tác giả khác, CC BY 4.0).

Tại thời điểm viết, kho mã kuteo-git/xiaozhi-android và douo/xiaozhi-android không kèm tệp giấy
phép. Phần mã do DB-Robot viết thêm nằm trong kho này và theo giấy phép Apache-2.0; các phần kế thừa
thuộc về tác giả của chúng và không được cấp phép lại.
