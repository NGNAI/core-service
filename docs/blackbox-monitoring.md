# Blackbox — Giám sát UP/DOWN dịch vụ tập trung

Giám sát tình trạng UP/DOWN của service trên **nhiều máy chủ** trong LAN, hiển thị timeline tập trung trên Grafana, alert qua email khi service down.

> **Thay thế** cho agent Node.js ghi PostgreSQL (`health-agent/`) trước đây.

---

## 1. Vì sao dùng blackbox thay vì tự viết agent

Trước đây mỗi máy chủ phải chạy 1 agent Node.js, agent này tự kết nối PostgreSQL trung tâm để ghi trạng thái. Nhược điểm:

| Vấn đề của agent cũ | Hệ quả |
|---|---|
| Mỗi server phải có credential PostgreSQL | Phải dùng user `postgres` superuser → **rủi ro bảo mật** |
| Agent chết = **im lặng hoàn toàn** | Không phân biệt được "service down" vs "agent không gửi được" |
| HTTP lỗi nhưng port mở → **báo UP** | **Che giấu** app chết thật (503 do mất DB, deadlock...) |
| Phải tự viết schema, retention, dashboard SQL | Cồng kềnh, dữ liệu phình vô hạn |
| Không có metric latency, DNS, TLS cert | Thiếu thông tin chẩn đoán |

Với `blackbox_exporter`:

| | Agent cũ | Blackbox |
|---|---|---|
| Thành phần mỗi server | Phải cài 1 agent | **Không cần gì** |
| Credential trên server | PostgreSQL password | **Không có** |
| Code phải viết | ~270 dòng JS | **0 dòng** |
| Phát hiện app chết khi port còn mở | ❌ | ✅ |
| Phát hiện chính bộ giám sát chết | ❌ | ✅ (deadman) |
| Latency / HTTP status / DNS / TLS cert | ❌ | ✅ có sẵn |
| Lịch sử | 3.4M row/tháng, không giới hạn | 90 ngày, tự động dọn |

---

## 2. Kiến trúc

```mermaid
flowchart LR
  subgraph DEV["Máy monitoring (192.168.30.16)"]
    P["Prometheus :9090"]
    BB["blackbox_exporter :9115"]
    G["Grafana :3000"]
    AM["Alertmanager :9093"]
  end

  subgraph T1["dev-16 — cùng máy"]
    M["MinIO :9000<br/>/minio/health/live"]
    C["core-service :8081<br/>/api/v1/actuator/health"]
    PG["PostgreSQL :5432"]
  end

  subgraph T2["srv-76 — máy Linux khác"]
    S["Node.js site :3000"]
  end

  P -->|"1. scrape /probe?target=..."| BB
  BB -.->|"2. HTTP GET"| M
  BB -.->|"2. HTTP GET"| C
  BB -.->|"2. TCP connect"| PG
  BB -.->|"2. HTTP GET"| S
  P -->|"3. query"| G
  P -->|"4. alert"| AM
  AM -->|"5. email"| Mail["Gmail"]
```

**Luồng:**
1. Prometheus scrape `/probe?target=<url>&module=<module>` trên blackbox (mỗi 30s)
2. Blackbox thực hiện kết nối tới target rồi trả metric `probe_success`, `probe_duration_seconds`, ...
3. Grafana đọc Prometheus → vẽ timeline
4. Nếu `probe_success == 0` quá 2 phút → alert → Alertmanager → email

> **Điểm cốt lõi:** chỉ MỘT blackbox duy nhất, đặt cạnh Prometheus. Trên `192.168.30.76` và mọi server khác **không cài gì cả**.

---

## 3. Khi nào mới cần blackbox trên từng server

Mặc định **không cần**. Chỉ cần đặt thêm exporter trên server khi:

| Tình huống | Cần exporter riêng? |
|---|---|
| Service bind `127.0.0.1` (chỉ loopback) | ✅ bắt buộc |
| Firewall chặn từ ngoài, chỉ mở nội bộ máy | ✅ bắt buộc |
| Muốn phân biệt "server chết" vs "mạng monitoring→server đứt" | ✅ nên có |
| Service bind `0.0.0.0` + LAN thông | ❌ không cần |

Khi cần, chạy exporter trên máy đó rồi đổi label trong target:

```yaml
- targets: ["http://192.168.30.76:3000/"]
  labels:
    server: srv-76
    service: site
    probe_type: http
    exporter: 192.168.30.76:9115     # ← exporter trên chính máy đó
```

Không phải sửa `prometheus.yml`.

---

## 4. Cấu trúc file

```
monitoring/
├── blackbox/
│   └── blackbox.yml                      # module: http_2xx, http_2xx_insecure, tcp_connect
├── prometheus/
│   ├── prometheus.yml                    # job blackbox-http + blackbox-tcp
│   ├── targets/
│   │   └── servers.yml                   # ★ DANH SÁCH TARGET — sửa ở đây
│   └── rules/
│       ├── blackbox.yml                  # 5 alert up/down
│       └── core-service.yml              # alert nghiệp vụ (giữ nguyên)
└── grafana/provisioning/dashboards/
    └── blackbox-targets.json             # dashboard uid=blackbox-targets
```

---

## 5. Thêm / sửa target

Sửa `monitoring/prometheus/targets/servers.yml`, **không cần restart** Prometheus (tự reload mỗi 5s).

### HTTP target (có health endpoint)

```yaml
- targets: ["http://192.168.30.99:8080/health"]
  labels:
    server: srv-99              # nhóm trên dashboard
    service: api-moi            # dùng cho alert + inhibit
    env: prod
    probe_type: http
    exporter: blackbox:9115
```

### TCP target (không có HTTP)

```yaml
- targets: ["192.168.30.99:6379"]
  labels:
    server: srv-99
    service: redis
    env: prod
    probe_type: tcp
    exporter: blackbox:9115
```

### Quy ước label

| Label | Ý nghĩa | Ghi chú |
|---|---|---|
| `server` | Máy chủ | Dùng để nhóm trên dashboard |
| `service` | Tên logic | **Phải khớp** label `service` trong alert để inhibit hoạt động |
| `env` | `prod` / `staging` / `dev` | |
| `probe_type` | `http` hoặc `tcp` | Quyết định job nào scrape |
| `exporter` | Địa chỉ blackbox | `blackbox:9115` = dùng chung |
| `module` | (tuỳ chọn) | Override module, vd `http_2xx_insecure` |

### Kiểm tra đã nạp chưa

```
http://localhost:9090/targets?search=blackbox
```

Hoặc: `curl -X POST http://localhost:9090/-/reload`

---

## 6. Hai probe cho cùng một service — tại sao?

Khai báo **cả HTTP và TCP** cho cùng service giúp phân biệt nguyên nhân:

| HTTP | TCP | Ý nghĩa | Alert |
|---|---|---|---|
| ✅ | ✅ | Bình thường | — |
| ❌ | ✅ | **Port mở nhưng app lỗi** (503, mất DB, hết connection pool) | `BlackboxHttpDownPortOpen` (warning) |
| ❌ | ❌ | Process chết / máy tắt | `BlackboxTargetDown` (critical) |

Đây chính là trường hợp agent cũ **che giấu**: HTTP fail → fallback TCP → port mở → báo UP.

---

## 7. Dashboard

**URL:** http://localhost:3000/d/blackbox-targets

| Panel | Nội dung |
|---|---|
| Số target DOWN | Đếm `probe_success == 0` |
| Số target UP | Đếm `probe_success == 1` |
| Exporter (deadman) | `up{job="blackbox-*"}` — **0 = exporter chết**, dữ liệu bên dưới vô nghĩa |
| Số lần UP↔DOWN | Flapping theo service |
| **State timeline (gộp)** | Xanh/đỏ theo `server / service` |
| **State timeline (tách)** | Tách `http` vs `tcp` → đọc được nguyên nhân |
| Uptime % | Tỷ lệ UP trong khoảng thời gian |
| Latency probe | `probe_duration_seconds` |
| Target đang DOWN | Bảng hiện trạng |
| HTTP status code | 200/503/0... |

Có biến `Server` và `Service` để lọc.

### Đọc timeline có khoảng trống

**Gap = không có dữ liệu**, không phải DOWN. Kiểm tra panel "Exporter (deadman)":
- `OK` → gap do mạng/restart, service vẫn ổn
- `EXPORTER CHẾT` → toàn bộ dữ liệu mất, không kết luận được gì về service

---

## 8. Alert

File `monitoring/prometheus/rules/blackbox.yml` — 5 alert:

| Alert | Điều kiện | Severity | Ý nghĩa |
|---|---|---|---|
| `BlackboxTargetDown` | `probe_success == 0` 2m | critical | Service DOWN |
| `BlackboxHttpDownPortOpen` | HTTP fail + TCP OK 3m | warning | Port mở, app lỗi |
| `BlackboxExporterDown` | `up{job="blackbox-*"} == 0` 2m | critical | **Mất giám sát** |
| `BlackboxSslCertExpiringSoon` | cert < 14 ngày | warning | Sắp hết hạn TLS |
| `BlackboxProbeSlow` | `probe_duration_seconds > 5` 10m | warning | Gần ngưỡng timeout |

Không cần sửa `alertmanager.yml` cho route — đã khớp `group_by: [alertname, severity, service]`.

### Thay đổi so với trước

Đã **xoá** `CoreServiceDown` và `CoreServiceHealthDown` khỏi `rules/core-service.yml` (trùng nguồn với blackbox). `inhibit_rules` trong `alertmanager.yml` đã đổi source sang `BlackboxTargetDown`.

---

## 9. Vận hành

### Khởi động

```bash
docker compose -f monitoring/docker-compose.yml up -d
```

### Reload cấu hình

| Sửa file | Cần làm gì |
|---|---|
| `targets/servers.yml` | **Không cần gì** (tự reload 5s) |
| `prometheus.yml`, `rules/*.yml` | `curl -X POST http://localhost:9090/-/reload` |
| `blackbox/blackbox.yml` | `docker compose restart blackbox` |

### ⚠ Mật khẩu Actuator (job `core-service`)

Job `core-service` scrape `/api/v1/actuator/prometheus` với basic auth user `monitor`. Password **hardcode** trong `prometheus.yml` (`basic_auth.password: "changeme"`).

**Vì sao hardcode (đánh đổi đã chấp nhận):**

- Prometheus bản 3.13.2 **không có** flag `--config.expand-env` (kiểm chứng: `prometheus --help-long` → chỉ có `--config.file`, `--config.auto-reload`, `--config.auto-reload-interval`). Truyền qua `environment:` của container **cũng vô nghĩa** vì lý do tương tự.
- Các cách khác (`password_file` + script sync, hay secret mount) đều cần **bước trung gian** → dễ lệch config gây 401 khó debug.
- Đây là password **chỉ đọc metrics** (`monitor`), không phải DB/admin password.

**Đổi password phải sửa CẢ 2 nơi:**

1. `monitoring/prometheus/prometheus.yml` → `basic_auth.password`
2. env `ACTUATOR_USER_PASSWORD` của core-service (`.env` gốc repo hoặc env container)

Nếu lệch → scrape 401 → target `core-service` DOWN.

> **Production quy mô lớn:** đổi sang `password_file: "/etc/prometheus/actuator_password.txt"`, mount từ Docker/K8s Secret → đổi password không cần sửa file trong repo.

### ⚠ Health indicator làm service báo DOWN dù đang chạy

`/actuator/health` là **aggregate**: bất kỳ component nào DOWN → HTTP **503** → `probe_success=0` → alert firing. Đây là **hành vi đúng**, nhưng dễ gây hiểu nhầm "service chết" trong khi app vẫn phục vụ request.

**Kiểm tra nhanh:**

```bash
# Tổng thể (có thể 503)
curl -s -o /dev/null -w "%{http_code}\n" localhost:8081/api/v1/actuator/health

# Component nào DOWN
curl -s localhost:8081/api/v1/actuator/health | jq '.components'

# App còn sống? (luôn 200 nếu process OK)
curl -s -o /dev/null -w "%{http_code}\n" localhost:8081/api/v1/actuator/health/liveness
```

**Phân biệt triệu chứng:**

| `up{job="core-service"}` | `probe_success{service="core-service"}` | Ý nghĩa |
|---|---|---|
| 1 | 1 | Bình thường |
| **1** | **0** | App chạy + auth OK, nhưng **một dependency DOWN** (db/minio/rag/ingestion) |
| 0 | 0 | App chết hoặc auth sai |

**Bug đã gặp (2026-12-18):** `HealthIndicatorConfig` gọi `/health` cho Ingestion Service, nhưng service này expose tại **`/api/health`** → 404 → indicator DOWN vĩnh viễn. Đã sửa bằng cấu hình `ingestion.health-path` (mặc định `/api/health`).

> **Muốn tách "app sống" khỏi "dependency lỗi":** đổi target trong `targets/servers.yml` sang `/api/v1/actuator/health/liveness`. Đánh đổi: sẽ **không** phát hiện được db/minio/ingestion chết. Với mục tiêu giám sát toàn hệ thống thì **giữ aggregate là đúng**.

### Validate trước khi apply

```bash
# Rules
docker run --rm --entrypoint /bin/promtool \
  -v "$PWD/monitoring/prometheus:/etc/prometheus:ro" \
  prom/prometheus:latest check rules /etc/prometheus/rules/*.yml

# Prometheus config
docker run --rm --entrypoint /bin/promtool \
  -v "$PWD/monitoring/prometheus:/etc/prometheus:ro" \
  prom/prometheus:latest check config /etc/prometheus/prometheus.yml

# Blackbox config
docker run --rm -v "$PWD/monitoring/blackbox/blackbox.yml:/etc/blackbox_exporter/config.yml:ro" \
  prom/blackbox-exporter:latest \
  --config.file=/etc/blackbox_exporter/config.yml --config.check
```

### Retention

Prometheus giữ **90 ngày** (`--storage.tsdb.retention.time=90d` trong `docker-compose.yml`).

### Test thủ công một target

```bash
# HTTP
curl "http://localhost:9115/probe?target=http://192.168.30.76:3000/&module=http_2xx"

# TCP
curl "http://localhost:9115/probe?target=192.168.30.16:5432&module=tcp_connect"
```

Tìm `probe_success 1` (UP) hoặc `0` (DOWN) trong output.

---

## 10. Troubleshooting

| Triệu chứng | Nguyên nhân | Cách xử lý |
|---|---|---|
| Target không xuất hiện trong `/targets` | Sai `probe_type` (phải là `http`/`tcp`) hoặc YAML lỗi | Kiểm tra label; xem log Prometheus |
| Target xuất hiện nhưng `health=down` | Prometheus không gọi được blackbox | `docker ps` xem blackbox có chạy |
| `probe_success=0` dù service vẫn truy cập được | Probe dùng `127.0.0.1` từ trong container | Dùng IP LAN, không dùng `127.0.0.1` |
| Timeline có gap | Exporter/Prometheus restart | Bình thường, xem panel deadman |
| Không nhận email | `monitoring/.env` thiếu SMTP | Xem `docs/monitoring-prometheus-grafana.md` |
| `count(probe_success == 1)` hiện 0 trên dashboard | Panel dùng range query thay vì instant | Đã fix — dùng `instant: true` |
| **`probe_success=0` + `up{job="core-service"}=1`** | App sống, auth OK, nhưng 1 **dependency** health DOWN | `curl .../actuator/health` xem `.components` để tìm component DOWN |
| **`ingestionApi` DOWN, log "404 Not Found"** | Ingestion Service expose ở `/api/health`, core-service còn gọi `/health` | Đã fix: cấu hình `ingestion.health-path` (mặc định `/api/health`) |
| **job `core-service` DOWN, lỗi 401** | Password lệch giữa `prometheus.yml` và env app | Sửa `basic_auth.password` + `ACTUATOR_USER_PASSWORD` cho khớp, restart app |
| **job `core-service` DOWN, "stopped after 10 redirects"** | App đang chạy **build cũ** thiếu `actuatorFilterChain` → bị chain khác redirect sang `/login` | Rebuild (`mvnw clean compile`) và **restart app**. Kiểm chứng: `jcmd <pid> GC.class_histogram \| Select-String InMemoryUserDetailsManager` — nếu 0 dòng là build cũ |
| Panel "Số target UP" hiện 0 nhưng Prometheus trả đúng | Panel stat dùng range query | Thêm `"instant": true, "range": false` |

### Giới hạn cần biết

- **Blackbox không đo tải** — chỉ biết UP/DOWN, không biết CPU/RAM/queue. Với service Java, dùng thêm Micrometer (như `core-service`).
- **Monitoring là single point of failure** — máy dev tắt thì mất cả Prometheus + Grafana + blackbox. Cần độ sẵn sàng cao hơn thì phải đặt monitoring ở máy riêng.
- **`probe_success` biến mất khi exporter chết**, không thành `0`. Đó là lý do có alert `BlackboxExporterDown`.

---

## 11. Mẫu target hiện tại

| server | service | target | module | Kết quả |
|---|---|---|---|---|
| dev-16 | minio | `http://192.168.30.16:9000/minio/health/live` | `http_2xx` | 200 |
| dev-16 | core-service | `http://192.168.30.16:8081/api/v1/actuator/health` | `http_2xx` | 200 |
| dev-16 | postgres | `192.168.30.16:5432` | `tcp_connect` | TCP OK |
| srv-76 | site | `http://192.168.30.76:3000/` | `http_2xx` | 200 |
| srv-76 | site | `192.168.30.76:3000` | `tcp_connect` | TCP OK |
