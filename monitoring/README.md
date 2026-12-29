# Monitoring Stack — core-service

Bộ công cụ giám sát (observability) chạy local cho `core-service`, gồm 5 thành phần chính:

| Thành phần | Vai trò | Port | UI |
|-----------|---------|------|----|
| **Prometheus** | Thu thập & lưu trữ **metrics** (số liệu) | `9090` | http://localhost:9090 |
| **Grafana** | **Dashboard** trực quan + **Alerting** | `3000` | http://localhost:3000 |
| **Loki** | Thu thập & lưu trữ **logs** (nhật ký) | `3100` | http://localhost:3100 |
| **Alertmanager** | Nhận alert từ Prometheus, gửi **notification** | `9093` | http://localhost:9093 |
| **Blackbox** | Đo **UP/DOWN** của service trên nhiều máy chủ | `9115` | http://localhost:9115 |
| **PostgreSQL** | Datasource **đọc thẳng DB** cho dashboard nghiệp vụ (không lưu trữ, chỉ query) | — | trong Grafana |

> Tài liệu chi tiết hơn: [`docs/monitoring-prometheus-grafana.md`](../docs/monitoring-prometheus-grafana.md)
> Giám sát UP/DOWN đa máy chủ: [`docs/blackbox-monitoring.md`](../docs/blackbox-monitoring.md)
> Dashboard & điều hướng Grafana: [`docs/grafana-dashboards.md`](../docs/grafana-dashboards.md)

---

## Dashboard Grafana

Mở Grafana → vào thẳng **Monitoring Overview** (dashboard trang chủ):

| Folder | Dashboard | Nội dung |
|---|---|---|
| **0. Monitoring** | `monitoring-overview` | Tổng quan + điều hướng (trang chủ) |
| **1. Core Service** | `spring-boot-core` | JVM, thread, GC, HTTP latency |
| | `core-service-business` | Auth, RAG chat, ingestion, OTP |
| | `core-service-data` | **Số liệu nghiệp vụ từ PostgreSQL**: số topic/notebook/draft, lượng message theo thời gian |
| | `loki-core-service` | **Log từ Loki**: volume theo level/host, top class/thread, exception, audit trail |
| | `core-service-alerting` | Alert firing, rule, notification |
| | `core-service-audit` | Đăng nhập thất bại, brute-force (Loki) |
| **2. Infrastructure** | `blackbox-targets` | Timeline UP/DOWN dịch vụ đa máy chủ |

> Dashboard tổng quan có **6 ô số liệu click được** (drill-down sang dashboard chi tiết, giữ nguyên time range) + bảng điều hướng + timeline UP/DOWN. Xem `docs/grafana-dashboards.md`.

**Lưu ý khi sửa file dashboard JSON:** phải ghi **UTF-8 không BOM**. PowerShell 5.1 `Set-Content -Encoding UTF8` thêm BOM → Grafana báo `invalid character 'ï'`. Xem mục 6 trong `docs/grafana-dashboards.md`.

---

## Kiến trúc tổng quan

```mermaid
flowchart LR
    subgraph App["core-service (chạy trên host)"]
        A["/actuator/prometheus<br/>(Micrometer metrics)"]
        L["Logback → Loki<br/>(log qua HTTP)"]
    end

    subgraph Targets["Máy chủ khác trong LAN"]
        T1["MinIO / PostgreSQL"]
        T2["Node.js site"]
    end

    P["Prometheus :9090"]
    G["Grafana :3000"]
    LK["Loki :3100"]
    AM["Alertmanager :9093"]
    BB["Blackbox :9115"]

    A -->|"scrape 15s<br/>basic auth"| P
    L -->|"push log"| LK
    BB -.->|"probe"| T1
    BB -.->|"probe"| T2
    P -->|"scrape /probe"| BB
    P -->|"query"| G
    LK -->|"query"| G
    P -->|"alert"| AM
    AM -->|"notification<br/>(email/slack...)"| N["Email / Slack / ..."]
```

**Luồng dữ liệu:**
1. **Metrics**: `core-service` expose metrics qua `/api/v1/actuator/prometheus` (Micrometer). Prometheus **kéo (scrape)** mỗi 15s.
2. **Logs**: ứng dụng gửi log tới Loki (qua Logback appender HTTP).
3. **UP/DOWN**: Prometheus gọi `blackbox_exporter` (`/probe?target=...`), blackbox kết nối tới service trên các máy chủ rồi trả `probe_success`. Danh sách target ở `prometheus/targets/servers.yml` — sửa **không cần restart**.
4. **Hiển thị**: Grafana query cả Prometheus (metrics) và Loki (logs) để vẽ dashboard.
5. **Cảnh báo**: Prometheus đánh giá alert rules → gửi sang Alertmanager → Alertmanager gửi notification.

---

## Cách chạy

```bash
# Từ thư mục gốc repo
docker compose -f monitoring/docker-compose.yml up -d

# Xem log
docker compose -f monitoring/docker-compose.yml logs -f

# Dừng
docker compose -f monitoring/docker-compose.yml down
```

> **Lưu ý:** `core-service` phải đang chạy **trên host** (không phải trong container) để Prometheus scrape được qua `host.docker.internal`.

---

## Cấu trúc thư mục

```
monitoring/
├── docker-compose.yml          # Định nghĩa 5 service + network + volumes
├── prometheus/
│   ├── prometheus.yml          # Cấu hình scrape + alerting + rule_files
│   ├── targets/
│   │   └── servers.yml         # ★ DANH SÁCH TARGET cho blackbox (sửa không cần restart)
│   └── rules/
│       ├── blackbox.yml        # Alert UP/DOWN + deadman + TLS cert
│       └── core-service.yml    # Alert 5xx, latency, heap, business metrics
├── blackbox/
│   └── blackbox.yml            # Module http_2xx / http_2xx_insecure / tcp_connect
├── grafana/
│   └── provisioning/           # Tự nạp khi Grafana khởi động
│       ├── datasources/        # Datasource Prometheus + Loki + Alertmanager
│       ├── dashboards/
│       │   ├── dashboard.yml   # 3 provider = 3 folder
│       │   ├── overview/       # ★ Monitoring Overview (trang chủ)
│       │   ├── core-service/   # JVM, business, alerting, audit
│       │   └── infrastructure/ # blackbox UP/DOWN
│       └── alerting/           # (chỉ hướng dẫn — alert tạo qua UI)
├── loki/
│   └── loki-config.yml         # Cấu hình Loki (dev, không auth)
└── alertmanager/
    └── alertmanager.yml        # Routing + receivers (Gmail SMTP)
```

---

## Hướng dẫn từng module

- [**Prometheus**](./prometheus/README.md) — thu thập metrics, alert rules
- [**Grafana**](./grafana/README.md) — dashboard, datasource, alerting
- [**Loki**](./loki/README.md) — lưu trữ & truy vấn log
- [**Alertmanager**](./alertmanager/README.md) — routing & gửi notification

---

## Các biến môi trường quan trọng

| Biến | Mặc định | Ý nghĩa |
|------|---------|---------|
| `ACTUATOR_USER_PASSWORD` | `changeme` | Password basic auth để scrape `/actuator/prometheus` (phải khớp với app) |
| `PROMETHEUS_APP_PORT` | `8080` | Port core-service trên host (8081 khi chạy profile `win`) |

> **Production:** bắt buộc đổi `changeme` và đặt cùng giá trị với biến môi trường của `core-service`. Nên dùng `password_file` thay vì password trực tiếp trong `prometheus.yml`.
