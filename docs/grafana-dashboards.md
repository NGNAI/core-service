# Grafana — Dashboard & điều hướng

Tài liệu về cấu trúc dashboard, dashboard tổng quan và cách điều hướng trong bộ monitoring của `core-service`.

---

## 1. Cấu trúc folder

Dashboard được provision từ file JSON, chia làm **3 folder** theo mục đích:

| Folder | Thư mục | Dashboard | uid |
|---|---|---|---|
| **0. Monitoring** | `overview/` | Monitoring Overview (trang chủ) | `monitoring-overview` |
| **1. Core Service** | `core-service/` | Spring Boot — core-service | `spring-boot-core` |
| | | Business Metrics — core-service | `core-service-business` |
| | | **Business Data — core-service (PostgreSQL)** | `core-service-data` |
| | | **Loki — core-service (log)** | `loki-core-service` |
| | | Alerting — core-service | `core-service-alerting` |
| | | Audit Security — core-service | `core-service-audit` |
| **2. Infrastructure** | `infrastructure/` | Blackbox — UP/DOWN dịch vụ | `blackbox-targets` |

### Cấu trúc dashboard `spring-boot-core` (9 row)

Dựng theo mẫu *Spring Boot 3.x Statistics* nhưng chỉ dùng metric mà `core-service` **thật sự có** (Micrometer + HikariCP + Tomcat + Logback):

| Row | Nội dung | Metric chính |
|---|---|---|
| ① Basic Statistics | 4 stat: Uptime, Heap %, Non-Heap, Live Threads + CPU + JVM Memory theo vùng | `process_uptime_seconds`, `jvm_memory_*`, `jvm_threads_live_threads`, `process_cpu_usage`, `system_cpu_usage` |
| ② JVM Memory & Classes | Heap/non-heap theo pool, classes loaded/unloaded, GC overhead | `jvm_memory_used_bytes{area,id}`, `jvm_classes_*`, `jvm_gc_overhead` |
| ③ JVM GC | Tần suất + thời gian pause, allocated/promoted, live/max data | `jvm_gc_pause_seconds_*`, `jvm_gc_memory_*`, `jvm_gc_live_data_size_bytes` |
| ④ **HikariCP** | Active/Idle/Pending/Timeouts + pool size + acquire time | `hikaricp_connections_*` |
| ⑤ HTTP | Rate/latency p95 theo URI, 4xx-5xx, concurrent, Tomcat executor + session | `http_server_requests_*`, `http_server_requests_active_*`, `executor_*`, `tomcat_sessions_*` |
| ⑥ Logback | Log events theo level + tổng ERROR/WARN trong range | `logback_events_total` |
| ⑦ Business — Auth | Login rate, success/failure, latency p95 | `auth_login_attempts_total`, `auth_login_seconds_*` |
| ⑧ Business — API list | Call rate + latency p95 Topic/Notebook/Draft | `api_*_list_*` |
| ⑨ Logs (Loki) | Log volume theo level, ERROR theo host, log stream | LogQL `{app="NGN AI core"}` |

> **Row ④ HikariCP là bổ sung quan trọng nhất** — connection pool cạn là nguyên nhân phổ biến nhất gây 5xx/timeout trong app dùng PostgreSQL. Panel `hikaricp_connections_pending` > 0 là **dấu hiệu sớm nhất** của sự cố, trước cả khi 5xx xuất hiện.

### Quy tắc khi sửa dashboard này

Dashboard được sinh từ script (layout tính toán tự động để **không chồng, không hở cột**). Nếu sửa tay:

1. Mỗi hàng panel phải có **tổng `w` = 24** — thiếu/sai sẽ tạo khoảng trống hoặc panel tràn
2. `y` của panel sau = `y` panel trước + `h` — sai sẽ chồng lên nhau
3. Row (`type: "row"`) chiếm `h: 1`
4. Stat panel: `unit` phải khớp `thresholds`. ⚠️ Lỗi đã gặp: `unit: "bytes"` nhưng threshold `85` (dành cho %) → panel hiển thị `344 MiB` và **luôn đỏ** vì 344 > 85.
5. Stat panel: `colorMode: "value"` (chỉ tô chữ) dịu mắt hơn `"background"` (tô kín ô) khi có nhiều ô cạnh nhau

### Gauge vs Stat — khi nào dùng cái nào

Row ① dùng **3 gauge** (Heap Used, Non-Heap Used, Live Threads) + **1 stat** (Uptime).

| Panel | type | min–max | Lý do |
|---|---|---|---|
| Heap Used | gauge | 0–100 % | Có ngưỡng tự nhiên (phần trăm heap max) |
| Non-Heap Used | gauge | 0–512 MiB | ⚠️ **không dùng %** — xem cảnh báo dưới |
| Live Threads | gauge | 0–200 | Có trần cảnh báo ý nghĩa |
| Uptime | **stat** | — | Gauge cần min/max **có ý nghĩa**; "chạy 15 phút" hay "15 ngày" đều tốt → kim gauge vô nghĩa |

> ⚠️ **KHÔNG tính % cho non-heap**: `jvm_memory_max_bytes{area="nonheap", id="Metaspace"}` = **`-1`** (Metaspace mặc định không giới hạn). Chia used cho max sẽ ra số âm vô nghĩa. Dùng thang **bytes tuyệt đối** với trần thực tế (512 MiB).

Gauge options khác stat hoàn toàn — `options` của gauge:

```json
{
  "reduceOptions": { "calcs": ["lastNotNull"], "fields": "", "values": false },
  "showThresholdMarkers": true,
  "showThresholdLabels": false,
  "sizing": "auto",
  "minVizWidth": 75, "minVizHeight": 75,
  "orientation": "auto"
}
```

Và **bỏ** `fieldConfig.defaults.custom` (chỉ dùng cho timeseries) + `mappings: []`.

---

### Cấu trúc dashboard `business-metrics-core-service` (4 row)

| Row | Stat (h=5) | Timeseries (h=7) |
|---|---|---|
| ① Đăng nhập (Auth) | Login thất bại (5m), Tỷ lệ thất bại, Login thành công, Tổng login | Login theo kết quả (stacked bars), Login latency p95 |
| ② RAG — chat & sinh văn bản | Chat Topic p95, Lượt chat (5m), Stream lỗi/huỷ, RAG completion p95 | Số lượt theo loại, Kết thúc stream, So sánh p95 theo luồng, So sánh rate |
| ③ Ingestion pipeline | Upload thất bại, Retry (15m), Tổng upload (15m) | Lưu lượng gọi ingestion, Poll & callback, Dispatch p95, Delete RAG rate |
| ④ OTP Service | OTP lỗi (5m), Tỷ lệ OTP lỗi, Tổng OTP (5m) | OTP latency p95, OTP theo kết quả |

**Quy tắc layout đã áp dụng:** mỗi hàng panel **`h` đồng nhất** + **tổng `w` = 24**. Lỗi cũ là `stat h=6` chen `timeseries h=7` cùng hàng → panel cao thấp so le.

### ⚠️ Metric lazy-register — panel trống KHÔNG phải lỗi

Chỉ `auth_*` metric có sẵn ngay khi app chạy. Các metric `rag_*`, `ingestion_*`, `otp_*`, `notebook_source_*` **chỉ xuất hiện sau lần tính năng đó được dùng** (Micrometer lazy-register).

→ Đã thêm `or vector(0)` cho **stat panel** để hiện `0` / `0.0%` thay vì `No data` (0 lỗi là thông tin có nghĩa).

**NHƯNG KHÔNG thêm cho latency panel** — `histogram_quantile(...) or vector(0)` sẽ hiện **`0s`**, gây hiểu nhầm "latency cực tốt" trong khi thực ra **thiếu dữ liệu**. Latency giữ `No data` và có `mappings` giải thích.

| Loại panel | `or vector(0)`? | Lý do |
|---|---|---|
| Count (số lỗi, số lượt) | ✅ có | "0 lượt lỗi" là câu trả lời đúng |
| Latency (`histogram_quantile`) | ❌ không | `0s` ≠ "không có dữ liệu" |
| Timeseries | ❌ không | Nếu thêm sẽ thành đường phẳng 0, trông như "đang có 0 req/s" |

### `noValue` phải dùng `mappings`, không dùng `noValue`

`noValue: "text"` hiển thị text với **màu của threshold thấp nhất** (thường `green`) → "chưa dùng RAG" hiện **màu xanh lá**, gây hiểu nhầm là "mọi thứ OK".

Dùng value mapping thay thế:

```json
"mappings": [{
  "type": "special",
  "options": {
    "match": "null",
    "result": { "color": "text", "index": 0, "text": "chưa dùng RAG" }
  }
}]
```

`color: "text"` = màu chữ mặc định (xám) → trung tính, đúng bản chất "không có dữ liệu". Kèm `text: { valueSize: 18 }` để text không tràn ô.

### Stat panel: `colorMode: "value"` không phải `"background"`

`background` tô kín ô bằng xanh lá tươi → 1 khối màu lớn chiếm mắt, che cả số liệu. `value` chỉ tô màu chữ → dịu hơn nhiều khi có 4 ô liền nhau.

---

## ⚠️ Sửa dashboard trên UI có lưu vào file JSON không?

**KHÔNG.** Đây là điểm gây nhầm lẫn phổ biến nhất.

```mermaid
flowchart LR
  F["File JSON trong repo<br/>(git, review được)"]
  DB[("grafana.db<br/>SQLite")]
  UI["Grafana UI<br/>sửa panel → Save"]

  F -->|"① provisioning LÚC KHỞI ĐỘNG<br/>(30s/lần nếu updateIntervalSeconds)"| DB
  DB -->|"② render"| UI
  UI -->|"③ Save"| DB
  DB -.->|"❌ KHÔNG ghi ngược ra file"| F
```

Grafana **không bao giờ** ghi ra file. One-way sync: file → DB → UI.

### Điều gì xảy ra khi restart Grafana sau khi sửa UI?

| `allowUiUpdates` | `version` trong file | Hành vi |
|---|---|---|
| `true` | file **cao hơn** DB | File **ghi đè** thay đổi UI |
| `true` | file **thấp hơn** DB | Thay đổi UI có thể sống sót (không đảm bảo) |
| `false` | bất kỳ | **Không sửa được trên UI** (nút Save disable) |

→ Đừng dựa vào "có thể sống sót". Luôn quy trình 2 chiều:

### Quy trình đúng khi muốn sửa dashboard bằng UI

1. Sửa panel trên Grafana UI → **Save**
2. `⋮` → **Export** → tab **Dashboard JSON** → copy
3. Ghi đè vào file `spring-boot-core.json`. **Chú ý:**
   - Xoá field `"id"` (phải là `null`)
   - **Giữ nguyên** `"uid"` (đổi uid = link `/d/<uid>` gãy)
   - **Tăng `"version"`** — Grafana dùng version để so sánh
4. `docker compose -f monitoring/docker-compose.yml restart grafana`
5. Kiểm tra UI vẫn đúng → `git add` + commit

> 💡 Không có bước 3, lần restart sau file sẽ ghi đè mọi thay đổi UI của bạn.

### Kiểm tra file có tồn tại / được git track

```powershell
# Đường dẫn ĐÚNG (có 'provisioning' và 'dashboards')
monitoring/grafana/provisioning/dashboards/core-service/spring-boot-core.json

# File mới trong thư mục mới -> git gộp thành 1 dòng, KHÔNG thấy từng file
git status --porcelain monitoring/grafana/provisioning/dashboards/
#  ?? monitoring/grafana/provisioning/dashboards/core-service/

# Dùng -uall để thấy từng file bên trong
git status --porcelain -uall monitoring/grafana/provisioning/dashboards/
```

```
monitoring/grafana/provisioning/dashboards/
├── dashboard.yml                            # 3 provider (mỗi cỗi 1 folder)
├── overview/
│   └── monitoring-overview.json             # ★ trang chủ
├── core-service/
│   ├── spring-boot-core.json
│   ├── business-metrics-core-service.json
│   ├── business-data-core-service.json      # ★ đọc thẳng PostgreSQL
│   ├── loki-core-service.json               # ★ dashboard Loki riêng (xem docs/grafana-loki-dashboard.md)
│   ├── alerting-core-service.json
│   └── audit-security-core-service.json
└── infrastructure/
    └── blackbox-targets.json
```

> ⚠️ **Mỗi provider = 1 folder.** Grafana KHÔNG hỗ trợ 1 provider quản lý nhiều folder. `dashboard.yml` khai báo 3 provider, mỗi provider trỏ 1 thư mục con. Thêm dashboard mới: bỏ file vào đúng thư mục — không cần sửa `dashboard.yml`.

---

## 2. Dashboard tổng quan (`monitoring-overview`)

**URL:** http://localhost:3000/d/monitoring-overview

Được đặt làm **trang chủ mặc định** (`GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH` trong `monitoring/docker-compose.yml`).

### 5 tầng

| Tầng | Nội dung | Loại panel | Click được? |
|---|---|---|---|
| **① Sức khoẻ hạ tầng** | 6 ô: Target DOWN, Alert firing, Service UP, HTTP 5xx, Latency p95, Heap JVM | stat | ✅ drill-down |
| **② Log & nghiệp vụ** | 6 ô: Log ERROR, Log WARN (Loki) + Login thất bại, Chat RAG, Ingestion lỗi, OTP lỗi | stat | ✅ drill-down |
| **③ Điều hướng** | Bảng 5 dashboard kèm mô tả "khi nào mở" | text (markdown) | ✅ link |
| **④ Tình trạng** | Timeline UP/DOWN mọi service + bảng alert đang firing | state-timeline + table | ✅ drill-down |
| **⑤ Tự động** | Danh sách mọi dashboard tag `core-service` | dashlist | ✅ link |

### 12 ô số liệu và drill-down

**Tầng ① — hạ tầng (Prometheus):**

| Ô | PromQL | Link tới |
|---|---|---|
| Target DOWN | `count(probe_success == 0) or vector(0)` | `/d/blackbox-targets` |
| Alert firing | `sum(ALERTS{alertstate="firing"}) or vector(0)` | `/d/core-service-alerting` |
| Service UP | `count(probe_success == 1) or vector(0)` | `/d/blackbox-targets` |
| HTTP 5xx | `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m])) / clamp_min(sum(rate(...[5m])), 0.0001) * 100` | `/d/spring-boot-core` |
| Latency p95 | `histogram_quantile(0.95, sum(rate(http_server_requests_seconds_bucket[5m])) by (le))` | `/d/spring-boot-core` |
| Heap JVM | `sum(jvm_memory_used_bytes{area="heap"}) / sum(jvm_memory_max_bytes{area="heap"}) * 100` | `/d/spring-boot-core` |

**Tầng ② — log & nghiệp vụ:**

| Ô | Nguồn | Query | Link tới |
|---|---|---|---|
| Log ERROR | **Loki** | `sum(count_over_time({app="NGN AI core", level="ERROR"} [$__range])) or vector(0)` | `/d/core-service-audit` |
| Log WARN | **Loki** | `sum(count_over_time({app="NGN AI core", level="WARN"} [$__range])) or vector(0)` | `/d/core-service-audit` |
| Login thất bại | Prometheus | `sum(increase(auth_login_attempts_total{result="failure"}[5m])) or vector(0)` | `/d/core-service-audit` |
| Chat RAG | Prometheus | `sum(increase(rag_chat_topic_calls_total[5m])) or vector(0)` | `/d/core-service-business` |
| Ingestion lỗi | Prometheus | `sum(increase(ingestion_upload_rag_calls_total{result="failure"}[5m])) or vector(0)` | `/d/core-service-business` |
| OTP lỗi | Prometheus | `sum(increase(otp_auth_calls_total{result="failure"}[5m])) or vector(0)` | `/d/core-service-business` |

> **`or vector(0)` là bắt buộc** với query `count()`/`increase()`/`sum()`: không có nó, panel hiện `No data` thay vì `0` — khó đọc khi hệ thống khoẻ.

### LogQL cho ô Loki — lưu ý quan trọng

Ô Loki dùng **`queryType: "instant"`** + `$__range` (biến Grafana, render thành khoảng thời gian đang xem):

```
sum(count_over_time({app="NGN AI core", level="WARN"} [$__range])) or vector(0)
```

- Label dùng được: `app`, `host`, `level`, `service_name`
- `level` có giá trị: `INFO`, `WARN`, `ERROR`
- ⚠️ **KHÔNG test LogQL này qua API Loki trực tiếp** — `$__range` chỉ tồn tại trong Grafana; gọi `/loki/api/v1/query` sẽ trả 400. Test bằng range cố định (`[1h]`).
- `noValue` đặt `"0"`/`"n/a"` (ngắn) — câu dài sẽ tràn ô ở font size lớn.

### Font chữ ô số liệu

Stat panel dùng `"textMode": "value"` + `"text": { "valueSize": 22, "titleSize": 12 }` để chữ `n/a` không chiếm toàn bộ ô. Mặc định `textMode: "auto"` render `noValue` ở font rất lớn, tràn khung.

### Full-width cho bảng điều hướng (Text panel)

**Vấn đề:** markdown table trong Text panel **luôn co theo nội dung** — dù `gridPos.w = 24` thì bảng vẫn chỉ rộng ~600px, để trống nửa phải.

**Nguyên nhân:** Grafana 11+ **sanitize HTML** mặc định (`GF_PANELS_DISABLE_SANITIZE_HTML=false`) → mọi `style` attribute bị strip khỏi HTML trong Text panel.

**Giải pháp (đang dùng):**

1. Bật env trong `monitoring/docker-compose.yml` (service `grafana`):

```yaml
GF_PANELS_DISABLE_SANITIZE_HTML: "true"
```

2. Dùng `"mode": "html"` + `<table style="width:100%">` thay vì markdown:

```json
{
  "type": "text",
  "options": { "mode": "html", "content": "<table style=\"width:100%;border-collapse:collapse\">..." }
}
```

3. Đặt `gridPos.h` đủ lớn (hiện `h: 10`) — thiếu chiều cao sẽ xuất hiện **scrollbar dọc** và dòng cuối bị cắt.

**Kiểm chứng:** `table.getBoundingClientRect().width` ≈ `panel.width - padding` (1178 / 1209 px), `scrollHeight === clientHeight` (không overflow).

⚠️ **Đánh đổi bảo mật:** `disable_sanitize_html` cho phép HTML/JS tuỳ ý trong Text panel → chỉ bật khi dashboard provision từ file trong repo (nguồn tin cậy), **không** cho user tự tạo Text panel. Nếu môi trường nhiều người dùng, dùng `mode: "markdown"` và chấp nhận bảng co theo nội dung.

> 💡 `GF_PANELS_DISABLE_SANITIZE_HTML` là **env var**, phải `docker compose up -d grafana` (recreate) — `restart` KHÔNG nhận env mới. Sửa dashboard JSON thì `restart` đủ.

### Drill-down giữ nguyên time range

Link dùng biến `${__url_time_range}`:

```
/d/blackbox-targets?${__url_time_range}
```

Đang xem overview "6 giờ qua" → click ô "Target DOWN" → sang Blackbox **đã ở đúng 6 giờ**. Đã verify hoạt động.

---

## 3. Điều hướng từ mọi dashboard

Ngoài overview, **mỗi dashboard** đều có:

1. **Dropdown "Core Service"** (góc phải trên) — danh sách mọi dashboard tag `core-service`, giữ nguyên time range
2. Khai báo trong `links` của dashboard JSON:

```json
"links": [{
  "asDropdown": true,
  "tags": ["core-service"],
  "keepTime": true,
  "includeVars": false,
  "type": "dashboards",
  "title": "Core Service"
}]
```

Overiew có thêm link trực tiếp tới Alertmanager (`http://localhost:9093`).

---

## 4. Ba loại link — đừng nhầm

| Loại | Khai báo ở | Hiển thị | Dùng cho |
|---|---|---|---|
| **Data link** | `fieldConfig.defaults.links` | Click vào **số liệu** | Drill-down từ metric |
| **Dashboard link** | `dashboard.links[]` | Dropdown/icon **góc phải trên** | Điều hướng giữa dashboard |
| **Panel link** | `panel.links[]` | Icon trên **tiêu đề panel** | Mở URL liên quan |

---

## 5. Thêm dashboard mới

1. Tạo file JSON trong thư mục phù hợp:
   - Dashboard về app/nghiệp vụ → `core-service/`
   - Dashboard về hạ tầng/máy chủ → `infrastructure/`
2. Đặt `uid` duy nhất, `title` rõ ràng
3. Thêm tag `core-service` nếu muốn xuất hiện trong dropdown điều hướng + dashlist
4. Thêm block `links` dropdown (copy từ dashboard khác)
5. Grafana tự nạp sau ≤ 30s (`updateIntervalSeconds`). Không cần restart.

---

## 6. ⚠️ Bẫy khi sửa file dashboard JSON

| Bẫy | Triệu chứng | Cách tránh |
|---|---|---|
| **BOM (UTF-8 with BOM)** | Grafana log: `invalid character 'ï' looking for beginning of value` — dashboard KHÔNG nạp | Ghi UTF-8 **không BOM**. PowerShell 5.1 `Set-Content -Encoding UTF8` **thêm BOM** → dùng `[System.IO.File]::WriteAllText(path, text, (New-Object System.Text.UTF8Encoding($false)))` hoặc Node.js `fs.writeFileSync(p, s, 'utf8')` |
| **`ConvertTo-Json` làm hỏng cấu trúc** | JSON parse fail, dashboard mất | Dùng Node.js `JSON.parse` / `JSON.stringify` |
| **Text-replace thủ công** | Dấu phẩy/ngoặc sai → JSON invalid | Không sửa JSON lớn bằng regex; dùng script parse/serialize |
| **Trùng `uid`** | Dashboard ghi đè nhau | uid phải duy nhất toàn Grafana |
| **2 provider cùng quản lý 1 dashboard** | Dashboard nhảy folder liên tục mỗi lần reload | Mỗi uid chỉ thuộc 1 provider |

### Kiểm tra nhanh sau khi sửa

```powershell
Get-ChildItem monitoring/grafana/provisioning/dashboards -Recurse -Filter *.json | ForEach-Object {
  $b = [System.IO.File]::ReadAllBytes($_.FullName)
  $bom = ($b[0] -eq 0xEF -and $b[1] -eq 0xBB -and $b[2] -eq 0xBF)
  try { $null = Get-Content $_.FullName -Raw | ConvertFrom-Json; "{0} OK BOM={1}" -f $_.Name, $bom }
  catch { "{0} FAIL" -f $_.Name }
}
```

### Xác nhận Grafana đã nạp

```bash
docker logs monitoring-grafana --since 2m 2>&1 | grep provisioning.dashboard
# Phải thấy: "finished to provision dashboards" và KHÔNG có "failed to load dashboard"
```

---

## 7. Trang chủ

```yaml
# monitoring/docker-compose.yml (service grafana)
GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH: /etc/grafana/provisioning/dashboards/overview/monitoring-overview.json
```

⚠️ Hai lưu ý:

1. Đường dẫn là **path trong container** (đã mount), không phải path Windows
2. Nếu user đã tự đặt "Home Dashboard" trong **Preferences** của Grafana, setting **user-level thắng** env var → phải bỏ chọn ở UI thì mới thấy tác dụng

Nếu file không tồn tại, Grafana fallback về trang Home mặc định (không lỗi).

---

## 8. Panel hiện "no data" / "chưa có request" — có phải lỗi?

**Không.** Đây là các trường hợp bình thường:

| Panel | Điều kiện có dữ liệu |
|---|---|
| HTTP 5xx %, Latency p95 | App phải nhận **ít nhất 1 request** trong 5 phút |
| Heap %, JVM metrics | App phải **đang chạy** và scrape thành công |
| Business metrics (auth, RAG) | Phải có **hoạt động tương ứng** xảy ra (metric lazy-register) |
| Target DOWN = 0 | Đúng khi mọi service khoẻ — dùng `or vector(0)` nên hiện `0` chứ không `No data` |

Kiểm tra app có đang chạy:

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://192.168.30.16:8081/api/v1/actuator/health
```

Kiểm tra Prometheus scrape được không:

```
http://localhost:9090/targets?search=core-service
```
