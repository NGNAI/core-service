# Dashboard Loki — core-service

Dashboard riêng cho Loki, **khớp đúng schema label mà `core-service` push lên** (không dùng label chuẩn của Promtail/Alloy).

**URL:** http://localhost:3000/d/loki-core-service
**File:** `monitoring/grafana/provisioning/dashboards/core-service/loki-core-service.json`
**UID:** `loki-core-service`

---

## 1. Vì sao KHÔNG dùng được dashboard import từ grafana.com

Đây là câu hỏi phổ biến nhất. Dashboard Loki trên grafana.com gần như 100% giả định hệ thống dùng **Promtail / Grafana Alloy / Fluent Bit** (đọc file log trong container). Repo này dùng **`loki4j` appender** (push thẳng từ JVM) → label schema khác hoàn toàn.

### Label thực tế của repo (đã verify bằng `/loki/api/v1/labels`)

```
app          = "NGN AI core"
host         = "DESKTOP-U0I62AA"
level        = "INFO" | "WARN" | "ERROR"
service_name = "NGN AI core"
```

| Label dashboard online dùng | Repo có? | Kết quả |
|---|---|---|
| `job` | ❌ | `{job="..."}` → **0 kết quả** |
| `instance` | ❌ | 0 |
| `container` / `pod` / `namespace` / `cluster` | ❌ | 0 |
| `filename` / `stream` (stdout/stderr) | ❌ | 0 |
| `app` | ✅ | nhưng giá trị là `"NGN AI core"` (có dấu cách) |
| `level` | ⚠️ | **VIẾT HOA**. `level="error"` → 0 dòng |

Thêm 2 khác biệt nữa:

- **Message là plaintext** (`%d [%thread] %-5level %logger - %msg`), KHÔNG phải JSON → `| json` không parse được gì. Phải dùng `| pattern` hoặc `| regexp`.
- **Khối lượng log nhỏ**: ~85.000 dòng / 30 ngày (~120 dòng/giờ), ERROR chỉ ~11 dòng. Dashboard online có panel `rate(...[1m])` hay `topk by (filename)` sẽ phẳng/lỗi.

### Ngoại lệ: audit log

Audit log ghi bằng logger `AUDIT_TRAIL` dùng định dạng **logfmt**:

```
audit action="LOGIN" resource="AUTH" status=FAILED user="admin" ip="0:0:0:0:0:0:0:1" org="" method="POST" path="/api/v1/auth" error="Authentication failed"
```

Nên `| logfmt` parse được và lọc theo từng field (`| status="FAILED" | user != ""`). Đây là lý do dashboard `audit-security-core-service` hoạt động.

---

## 2. Cấu trúc dashboard (23 panel / 5 row)

| Row | Panel | type | Ghi chú |
|---|---|---|---|
| **① Tổng quan log** | Tổng log / ERROR / WARN / INFO / Tỉ lệ ERROR / Dòng có Exception | 6 × stat | Dùng `[$__range]`; `or vector(0)` cho panel đếm |
| **② Volume theo thời gian** | Log volume theo level | timeseries (stacked bars) | `[$__interval]` — Loki tự chọn bucket |
| | Log volume theo host | timeseries | Có series rác `test`/`authtest` (xem §5) |
| | Top 10 class ghi log | bargauge | `\| regexp` extract logger — **cửa sổ cố định 7d** |
| | Top 10 thread ghi log | bargauge | `\| regexp` extract thread — **cửa sổ cố định 7d** |
| **③ Lỗi & cảnh báo** | ERROR / WARN theo thời gian | timeseries | Lọc cố định `ERROR\|WARN`, KHÔNG theo `$level` |
| | Top class exception | bargauge | `\| regexp (?P<exception>...)` |
| **④ Audit trail** | Top user đăng nhập thất bại | bargauge | `\| logfmt \| status="FAILED"` — **cửa sổ cố định 14d** |
| | Top IP đăng nhập thất bại | bargauge | như trên |
| | Audit theo action | bargauge | `\| logfmt \| action != ""` — **cửa sổ cố định 14d** |
| **⑤ Log stream** | Log stream (theo level) | logs | Nặng — chỉ range ≤ 7d |
| | Chỉ ERROR / WARN (logger \| message) | logs | `\| pattern` + `line_format` |
| | Audit stream (logfmt đã parse) | logs | Hiện từng field thành cột |

### Biến template

| Biến | Nguồn | `allValue` |
|---|---|---|
| `$app` | `label_values(app)` | `.+` (regex all) |
| `$level` | `label_values(level)` | `.+` |
| `$host` | `label_values(host)` | `.+` |

`allValue: ".+"` để khi chọn "All" thì query thành `app=~".+"` (khớp mọi giá trị) thay vì `app=~""` (không khớp gì).

---

## 3. ⚠️ Cửa sổ thời gian CỐ ĐỊNH cho panel nặng (bài học thực tế)

Đây là vấn đề **khó phát hiện nhất** vì triệu chứng là "No data" — trông như sai filter.

Grafana dataproxy có **timeout 30 giây**. Loki phải quét toàn bộ chunk trong range để tìm text filter và PARSE từng dòng khớp.

Đo thực tế trên máy dev:

| Query | 7d | 14d | 20d | 30d |
|---|---|---|---|---|
| `sum(count_over_time(...))` — không parser | — | — | — | 17s ✅ |
| `\| logfmt` (audit) | 2.1s ✅ | 2.7s ✅ | 17.6s ⚠️ | **TIMEOUT** |
| `\| regexp` (logger) | 1.8s ✅ | — | — | **TIMEOUT** |
| `\| regexp` (exception) | — | — | — | 13s ✅ |

→ **Giải pháp đã áp dụng**: 5 panel nặng dùng **cửa sổ cố định** thay vì `[$__range]`:

| Panel | Cửa sổ | Lý do |
|---|---|---|
| Top class / thread (213, 214) | `[7d]` | `\| regexp` parse từng dòng |
| Audit user / ip / action (231, 232, 233) | `[14d]` | `\| logfmt` parse từng dòng |

**Đánh đổi**: các panel này không đổi theo time range ở góc trên phải. Chấp nhận được vì: (a) Top-N class/thread gần như không đổi theo thời gian, (b) audit chỉ 31 dòng/30 ngày nên 14d là đủ.

**Điều này phải ghi trong `description` của panel** — nếu không, người sau sẽ tưởng dashboard bị lỗi.

---

## 4. Kỹ thuật LogQL đã dùng

### `| pattern` vs `| regexp` — khác nhau ở chỗ nào

Format log: `%d [%thread] %-5level %logger - %msg`
→ kết quả: `2026-12-29 14:36:00.021 [scheduling-4] INFO  ai.service.X - Finished processing...`

Chú ý: `%-5level` **PAD** level thành 5 ký tự → `INFO ` có 1 space cuối, và giữa level với logger có **2 space**.

**Với `| pattern`** — mỗi `<_>` nuốt đúng 1 token (phân tách bởi khoảng trắng):
```
<_> <_> [<_>] <_> <logger> - <_>
             ↑ sau <_> (level) chỉ còn 1 space để tách
```
→ `<logger>` nhận được `" ai.service.X"` — **DÍNH SPACE ĐẦU** → `sum by (logger)` tạo ra 15 series thay vì 10, tên lệch, sort sai.

**Với `| regexp`** — `\s+` nuốt MỌI khoảng trắng:
```logql
| regexp `^\S+ \S+ \[(?P<thread>[^\]]+)\] (?P<level>\w+)\s+(?P<logger>\S+) - `
```
→ logger sạch: `ai.service.DataIngestionService`

**Quy tắc chọn**:
- Cần extract field + `sum by` → dùng **`regexp`** (an toàn với padding)
- Chỉ cần ẩn bớt phần đầu của log để hiển thị (`line_format`) → **`pattern`** gọn hơn, dễ đọc

### Filter rẻ trước, filter đắt sau

```logql
{app="NGN AI core"} |= "audit" | logfmt | status="FAILED"
        ↑ label (index)   ↑ text (rẻ)  ↑ parse (đắt)  ↑ field
```

Loki chạy theo thứ tự pipeline. `|= "audit"` lọc bằng substring TRƯỚC khi `| logfmt` phải parse → giảm số dòng phải parse.

### `or vector(0)` — khi nào cần

| Trường hợp | Có `or vector(0)`? | Lý do |
|---|---|---|
| Panel đếm (ERROR, WARN, Exception) | ✅ | 0 là câu trả lời đúng |
| Tỉ lệ ERROR | ✅ **ở tử số** | Không có ERROR → Loki trả KHÔNG CÓ SERIES → phép chia thành rỗng → panel hiện "chưa có log" dù tổng log > 0. Test thực tế đã xác nhận bug này |
| Timeseries | ❌ | Sẽ thành đường phẳng 0, trông như "đang có 0 log" |
| Latency / quantile | ❌ | 0 khác "không có dữ liệu" |

---

## 5. Những điểm gây hiểu lầm (đã gặp thật)

| Hiện tượng | Nguyên nhân | Có phải lỗi? |
|---|---|---|
| Panel trắng, không báo lỗi | Query chạy OK nhưng 0 series khớp label | ❌ Không |
| `level="error"` → trắng | Loki label **case-sensitive**, data là `ERROR` | ❌ Không |
| Variable dropdown trống | `label_values(job)` — label không tồn tại | ❌ Không |
| Panel audit trắng với 24h | Audit chỉ 31 dòng/30 ngày, cuối là 21/12 | ❌ Không |
| Panel bargauge chỉ 1 thanh | Grafana chỉ vẽ series có giá trị ở bucket cuối khi `queryType=instant` | ✅ Đã xử lý bằng `[$__range]` |
| Panel trắng khi chọn 30 ngày | **Timeout 30s** của dataproxy khi `\| logfmt`/`\| regexp` | ✅ Đã xử lý bằng cửa sổ cố định |
| Series `test`, `authtest` trong "volume theo host" | Log do unit test / lần bật Loki thử (appender lấy `${HOSTNAME}` override) | ❌ Không — tự hết sau retention 30 ngày |

---

## 6. Giới hạn cần biết

- **Không có `request_id`** trong message gửi Loki. `logback-spring.xml` khai báo `<message>%d [%thread] %-5level %logger - %msg</message>` — thiếu `%X{request_id}`. Muốn trace theo request thì phải thêm vào pattern (xem §7).
- **Retention 30 ngày** (`limits_config.retention_period: 720h`). Panel "log 90 ngày" sẽ không có.
- **`max_query_length: 30d1h`** — chọn range > 30 ngày Loki trả lỗi 400 (không phải dashboard lỗi).
- **Không phải realtime** — chỉ làm mới theo `refresh` của dashboard (1m).

---

## 7. Hướng nâng cấp (chưa làm)

Nếu muốn dùng được dashboard cộng đồng (hướng A trong phân tích trước):

**Bước 1 — thêm `request_id` + label chuẩn** trong `logback-spring.xml`:
```xml
<label>
    <pattern>app=${appName},host=${HOSTNAME},level=%level,service=${appName},env=${env}</pattern>
</label>
<message>
    <pattern>%d [%thread] %-5level %logger - [%X{request_id:-no-req}] %msg%n</pattern>
</message>
```

**Bước 2 — chuyển message sang JSON** (dùng `LogstashEncoder` hoặc pattern JSON thủ công) → `| json` hoạt động, filter theo field không cần `pattern`.

⚠️ **Log cũ 85k dòng vẫn plaintext** → dashboard sẽ "nửa có nửa không" cho tới khi hết retention 30 ngày. Cân nhắc `docker compose down -v` nếu chấp nhận mất log cũ.

---

## 8. Vận hành

```powershell
# Áp dashboard mới
docker restart monitoring-grafana

# Kiểm tra label thực tế trong Loki
curl http://localhost:3100/loki/api/v1/labels
curl http://localhost:3100/loki/api/v1/label/level/values

# Kiểm tra series (30 ngày)
curl "http://localhost:3100/loki/api/v1/series?match%5B%5D=%7Bapp%3D%22NGN%20AI%20core%22%7D"
```

Sau khi sửa JSON: **phải tăng `version`** trong file, nếu không Grafana sẽ dùng bản trong DB (xem `docs/grafana-dashboards.md` §"Sửa dashboard trên UI").
