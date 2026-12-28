# Dashboard dữ liệu nghiệp vụ (PostgreSQL) — core-service

Dashboard `core-service-data` đọc **trực tiếp PostgreSQL** thay vì Prometheus, nên số liệu khớp 100% với DB (đếm bảng thật, không phải metric do app đẩy ra).

**URL:** http://localhost:3000/d/core-service-data

---

## 1. Khác biệt Prometheus vs PostgreSQL datasource

| | Prometheus | PostgreSQL |
|---|---|---|
| Nguồn số liệu | Metric app đẩy ra (`/actuator/prometheus`) | Đọc thẳng bảng DB |
| Độ chính xác | Xấp xỉ (histogram bucket, rate) | Chính xác tuyệt đối |
| Lịch sử | Chỉ từ lúc app start (mất khi restart nếu không có remote storage) | Toàn bộ lịch sử trong DB |
| Metric lazy-register | Panel trống đến khi tính năng được dùng | Không bị (bảng rỗng → count = 0) |
| Tải lên DB | Không | Mỗi lần refresh dashboard = 1 loạt query |
| Realtime | 15s (scrape interval) | Theo `refresh` của dashboard |

→ Dùng **Prometheus** để giám sát *hành vi hệ thống* (latency, lỗi, tài nguyên). Dùng **PostgreSQL** để trả lời *câu hỏi nghiệp vụ* (bao nhiêu topic, ai chat nhiều, tuần này dùng nhiều hơn tuần trước không).

---

## 2. Cấu hình datasource (provision bằng file)

`monitoring/grafana/provisioning/datasources/datasource.yml`:

```yaml
  - name: PostgreSQL core-service
    uid: postgres-core
    type: postgres
    url: "${DB_HOST}:${DB_PORT}"
    user: "${DB_USERNAME}"
    jsonData:
      database: "${DB_NAME}"
      sslmode: disable
      postgresVersion: 1600
      timescaledb: false
      timeInterval: 1m
    secureJsonData:
      password: "${DB_PASSWORD}"
    version: 100
```

Biến `DB_*` được khai báo trong `monitoring/.env` và truyền vào container Grafana qua `environment:` của `monitoring/docker-compose.yml`.

### ⚠️ 3 cái bẫy đã thực sự gặp

| Bẫy | Triệu chứng | Cách xử lý |
|---|---|---|
| **`database` đặt sai chỗ** (top-level thay vì trong `jsonData`) | Panel báo `You do not currently have a default database configured for this data source` | `database` **phải** nằm trong `jsonData` |
| **Không tăng `version`** khi sửa file | Sửa YAML, restart Grafana, cấu hình cũ vẫn nằm nguyên | Grafana chỉ ghi đè khi `version` trong file >= version trong DB (Grafana tự +1 mỗi lần provision) → đặt `version: 100` và +1 mỗi lần sửa |
| **`$` trong password** | Login fail, không log lỗi rõ ràng | Escape thành `$$` (`Pa$$sw0rd`) vì Grafana coi mọi thứ sau `$` là tên biến |

Ngoài ra: **`url` phải quote** trong YAML (`"${DB_HOST}:${DB_PORT}"`) — dấu `:` không quote sẽ làm YAML parse sai.

### User DB chỉ-đọc (khuyến nghị cho production)

Grafana không kiểm tra tính an toàn của SQL → dùng `postgres` là rủi ro. Tạo user riêng:

```sql
CREATE ROLE grafana_ro LOGIN PASSWORD '...';
GRANT CONNECT ON DATABASE core_service_prod TO grafana_ro;
GRANT USAGE ON SCHEMA public TO grafana_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO grafana_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO grafana_ro;
```

---

## 3. Cấu trúc dashboard (3 row, 13 panel)

| Row | Panel | type | Nguồn |
|---|---|---|---|
| **① Tổng quan dữ liệu** | Tổng hội thoại | stat | `count(*)` 3 bảng cha |
| | Tổng messages | stat | `count(*)` message (user+assistant) |
| | Câu hỏi hôm nay | stat | `created_at >= current_date` |
| | Câu hỏi 7 ngày | stat | `now() - interval '7 days'` |
| | Tỉ lệ trả lời (7 ngày) | stat (%) | assistant / user × 100 |
| | Dislike (7 ngày) | stat | `feedback = 'dislike'` |
| | Số chủ đề theo loại | barchart | count 3 bảng cha |
| | Số messages theo loại | barchart | count 3 bảng nối |
| | TB message / chủ đề | barchart | nối / cha |
| **② Lượng message theo thời gian** | Câu hỏi vs Trả lời | timeseries (stacked bar) | `$__timeGroupAlias` |
| | Câu hỏi theo loại hội thoại | timeseries (line) | UNION 3 bảng nối |
| | Hội thoại có câu hỏi mới | timeseries (line) | `count(DISTINCT conv_id)` |
| | Phân bố theo giờ trong ngày | barchart (x = 0–23) | `extract(hour ...)` |
| **③ Chi tiết** | Top 20 hội thoại nhiều message | table | UNION + join title |

### Vì sao tách "Số chủ đề" và "Số messages" thành 2 panel?

Barchart của Grafana **chỉ hỗ trợ MỘT trục Y**. Số chủ đề (~200) nhỏ hơn số message (~2000) khoảng 10 lần → vẽ chung thì cột chủ đề bị bẹp. Hai panel riêng thì mỗi panel tự co giãn theo thang của nó.

### `$__timeFilter` vs mốc tuyệt đối

| Panel | Có `$__timeFilter`? | Lý do |
|---|---|---|
| Câu hỏi hôm nay / 7 ngày / Tỉ lệ / Dislike | ❌ | Phải là mốc **tuyệt đối**, không phụ thuộc time range đang chọn (chọn "last 6h" mà "hôm nay" chỉ còn 6h là sai nghĩa) |
| Tổng hội thoại / Tổng messages | ❌ | All-time |
| Các panel time series | ✅ | Phải tôn trọng time range |
| Phân bố theo giờ | ✅ | Cần mẫu đủ lớn; chọn "7 ngày" mới có ý nghĩa (1h thì chỉ 1 cột) |

### Sắc thái đọc số

| Dấu hiệu | Ý nghĩa |
|---|---|
| Tỉ lệ trả lời **< 90%** | Có câu hỏi bị lỗi/stream đứt → soi Loki |
| Tỉ lệ trả lời **= 100%** | Bình thường (1 hỏi ↔ 1 đáp) |
| Cột user cao **vượt trội** so với assistant trên timeseries | Cùng lý do: bot không trả lời được |
| Dislike tăng đột biến | Đổi prompt/model có vấn đề |
| "Hội thoại có câu hỏi mới" cao nhưng "số câu hỏi" thấp | Nhiều người dùng thử 1–2 câu rồi bỏ (chưa đủ hấp dẫn) |
| Ngược lại | Người dùng ở lại chat sâu (tốt) |

---

## 4. Index bắt buộc — migration V37

`message` là bảng **lớn nhất** và mọi panel time series đều lọc `WHERE created_at >= ...`. V1 **không** tạo index cho cột này → trước V37 mọi query đều **SEQ SCAN**.

```sql
-- core/src/main/resources/db/migration/V37__add_message_created_at_indexes.sql
CREATE INDEX IF NOT EXISTS idx_message_created_at ON public.message (created_at);
CREATE INDEX IF NOT EXISTS idx_message_type_created_at ON public.message (type, created_at);
```

Kiểm chứng:

```sql
EXPLAIN ANALYZE SELECT count(*) FROM public.message
WHERE type = 'user' AND created_at >= now() - interval '7 days';
-- → Bitmap Index Scan on idx_message_type_created_at
```

⚠️ `CREATE INDEX` (không CONCURRENTLY) giữ lock ghi trên bảng trong lúc build. Bảng hiện <10k dòng → vài chục ms. Nếu sau này lên hàng triệu dòng, chạy tay `CREATE INDEX CONCURRENTLY` trước.

---

## 5. Vận hành

```powershell
# Áp cấu hình mới (datasource + dashboard)
docker compose -f monitoring/docker-compose.yml up -d grafana

# Chỉ reload config, không restart container
docker exec monitoring-grafana kill -HUP 1

# Kiểm tra datasource đã lưu đúng DB chưa
docker cp monitoring-grafana:/var/lib/grafana/grafana.db $env:TEMP\grafana.db
# (dùng sqlite3 hoặc python để đọc bảng data_source)
```

Đổi DB: sửa `DB_NAME` trong `monitoring/.env` → `up -d grafana`. Không cần sửa file provisioning.

---

## 6. Giới hạn

- **Không realtime thật** — chỉ làm mới theo `refresh` (mặc định 1m). Muốn realtime đúng nghĩa phải thêm Micrometer counter trong code rồi xem trên Prometheus.
- **Mỗi panel = 1 query** khi refresh → 13 query/lần. `refresh: 1m` là hợp lý; đặt 5s sẽ tạo tải không cần thiết.
- **Cột `created_at` có thể NULL** (`message` cho phép NULL) → message thiếu `created_at` sẽ **không xuất hiện** trên panel thời gian nhưng vẫn được tính ở panel all-time. Nếu số liệu lệch, kiểm tra:
  ```sql
  SELECT count(*) FROM public.message WHERE created_at IS NULL;
  ```
