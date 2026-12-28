# Monitoring: Prometheus + Grafana cho core-service

Hướng dẫn bật giám sát (metrics) cho `core-service` bằng **Prometheus** (thu thập metrics) và **Grafana** (dashboard trực quan).

## 1. Tổng quan

```
core-service (/api/v1/actuator/prometheus)  --scrape(basic auth)-->  Prometheus (:9090)  --query-->  Grafana (:3000)
```

- **Micrometer + `micrometer-registry-prometheus`**: expose metrics chuẩn (JVM, HTTP, process, v.v.) tại `/api/v1/actuator/prometheus`.
- **Spring Security**: endpoint prometheus nằm trong chain `/actuator/**`, yêu cầu **basic auth** bằng user `monitor`.
  - User được định nghĩa **tường minh** trong `ApplicationConfig#actuatorUserDetailsService` (`InMemoryUserDetailsManager`),
    username `monitor`, password lấy từ env `ACTUATOR_USER_PASSWORD` (mặc định `changeme`).
  - KHÔNG dùng `spring.security.user` trong yml vì project có bean `PasswordEncoder` tùy chỉnh
    khiến auto-config có thể không tạo user → basic auth luôn trả 401.
- `/actuator/health` và `/actuator/info` vẫn `permitAll` để các công cụ monitoring/health check
  truy cập không cần xác thực.

## 2. Thay đổi trong code

### `core/pom.xml`
Thêm dependency (version do Spring Boot parent quản lý):

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

### `core/src/main/java/ai/configuration/ApplicationConfig.java`
User actuator được định nghĩa **tường minh** (không phụ thuộc auto-config `spring.security.user`):

```java
@Bean
UserDetailsService actuatorUserDetailsService(
        PasswordEncoder passwordEncoder,
        @Value("${ACTUATOR_USER_PASSWORD:changeme}") String actuatorPassword) {
    return new InMemoryUserDetailsManager(
            User.withUsername("monitor")
                    .password(passwordEncoder.encode(actuatorPassword))
                    .roles("ACTUATOR")
                    .build());
}
```

### `core/src/main/resources/application.yml`
- `management.endpoints.web.exposure.include` đã có sẵn `prometheus` (không cần sửa).
- Không cần `spring.security.user` — user do bean ở trên quản lý.

> **Lưu ý bảo mật:** user này chỉ dùng cho basic auth của Actuator, KHÔNG liên quan login người dùng (JWT). Trước khi lên production, đổi password qua biến môi trường `ACTUATOR_USER_PASSWORD` và không commit giá trị thật vào git.

## 3. Chạy Prometheus + Grafana

Từ thư mục gốc repo:

```bash
docker compose -f monitoring/docker-compose.yml up -d
```

- Prometheus: http://localhost:9090
- Grafana: http://localhost:3000 (admin / admin — đổi ngay sau lần đăng nhập đầu)
- Loki: http://localhost:3100
- Alertmanager: http://localhost:9093

### 3.1. Profile `monitoring` — FULL STANDALONE, chạy một mình

`core/src/main/resources/application-monitoring.yml` là profile **đầy đủ** (giống
`application-win.yml`): có datasource, redis, minio, rag, ingestion, otp, integration,
auto-ingestion, maintenance, security, ldap, share, sse, springdoc — **không cần**
kết hợp profile khác.

> **Quan trọng:** docker compose chỉ là *máy thu thập*. App **phải** được cấu hình
> đúng (port, quyền actuator, bật Loki) thì dữ liệu mới chảy. Đó là việc của
> profile `monitoring`.

| Việc | Giá trị trong profile |
|---|---|
| Port khớp Prometheus target | `server.port: 8081` |
| Bật đẩy log sang Loki | `logging.loki.level: INFO` |
| Log level "production-like" | root `INFO`, bỏ DEBUG của profile `win` |
| Metric + histogram cho p95 | `management.metrics.distribution` |
| `spring.application.name` | **KHÔNG đổi** — là label `app` của Loki + tag `application` của metric, alert + dashboard filter theo giá trị này |
| Callback URL | `192.168.30.16:8081` (đúng IP + port máy chạy app) |

Chạy:

```bash
./mvnw spring-boot:run -pl core -Dspring-boot.run.profiles=monitoring
# hoặc
java -jar core.jar --spring.profiles.active=monitoring
```

Trong VS Code đã có 2 cấu hình:
- *"Spring Boot - MONITORING (standalone)"* — profile `monitoring` (khuyến nghị)
- *"Spring Boot - MONITORING (win + monitoring)"* — nếu muốn override một phần từ `win`

**Override hạ tầng bằng env** (không sửa file) — tiện khi muốn dùng hết dịch vụ local:

```bash
DB_HOST=localhost DB_NAME=core_service_1 \
REDIS_HOST=localhost \
MINIO_ENDPOINT=http://localhost:9000 \
APP_CALLBACK_BASE_URL=http://192.168.30.16:8081 \
LOGGING_LOKI_LEVEL=DEBUG \
./mvnw spring-boot:run -pl core -Dspring-boot.run.profiles=monitoring
```

**Debug nóng không cần restart:** `/actuator/loggers` đã bật —
`POST /api/v1/actuator/loggers/ai.service` với `{"configuredLevel":"DEBUG"}` (basic auth `monitor`).

Tắt/bật Loki không cần sửa file:

```bash
LOGGING_LOKI_LEVEL=OFF      # tắt hoàn toàn (không retry, không ConnectException)
LOGGING_LOKI_LEVEL=DEBUG    # bắt cả DEBUG
```

> **Vì sao profile `win` KHÔNG dùng được trực tiếp cho monitoring?**
> `application-win.yml` đặt `logging.loki.level` mặc định `OFF` (thừa hưởng từ base) và
> bật rất nhiều DEBUG; ngoài ra callback URL của `win` trỏ `192.168.30.71:8080` — sai IP
> và sai port khi app chạy `8081`, khiến callback ingestion không bao giờ tới.

**Lưu ý basic auth scrape:** password `changeme` được **hardcode** trong `monitoring/prometheus/prometheus.yml`
(không dùng `${ACTUATOR_USER_PASSWORD}` vì Prometheus không expand biến môi trường vào `basic_auth.password`
đáng tin cậy — đã kiểm chứng: env trong container = `changeme` nhưng scrape vẫn trả 401).

⚠️ **Bẫy đã gặp:** Prometheus cũng **KHÔNG** expand biến môi trường trong `static_configs`.
Trước đây target khai báo `"host.docker.internal:${PROMETHEUS_APP_PORT:-8080}"` → Prometheus coi là
chuỗi literal và báo lỗi `invalid port ":-8080}" after host ... too many colons` ⇒ target luôn **DOWN**.
Biến `PROMETHEUS_APP_PORT` trong docker-compose đã được **bỏ**; port phải hardcode trong `prometheus.yml`
(hiện là `8081`). Nếu chạy app ở `8080`, sửa trực tiếp file đó.

Kiểm tra scrape:
- Mở Prometheus → **Status → Targets** → job `core-service` phải là **UP**.
- Mở **Graph** và chạy thử query: `process_uptime_seconds`.
- Kiểm tra Loki đã nhận log: http://localhost:3100/loki/api/v1/label/app/values

## 4. Grafana Dashboard

Dashboard **"Spring Boot — core-service"** được tự nạp khi Grafana khởi động nhờ provisioning:
- `monitoring/grafana/provisioning/datasources/datasource.yml` — datasource Prometheus
- `monitoring/grafana/provisioning/dashboards/spring-boot-core.json` — dashboard mẫu (JVM memory, CPU, HTTP rate/latency/error, threads, GC)

Dashboard mẫu sẽ nằm trong folder **Spring Boot**. Muốn thêm dashboard khác (đẹp/đầy đủ hơn), import dashboard ID phổ biến trong menu **Dashboards → Import**:
- **12900** — Spring Boot 3.x Statistics
- **19004** — Spring Boot Actuator
- **4701** — JVM (Micrometer)

## 5. Alerting — khai thác Alertmanager qua Grafana

### 5.1. Kiến trúc: CÓ 2 SILO ALERTING tách biệt

Đây là điểm dễ gây nhầm lẫn nhất. Grafana **không** tự thấy alert Prometheus.

```
SILO 1 — PROMETHEUS-MANAGED  (đang dùng, khuyến nghị)
  monitoring/prometheus/rules/core-service.yml
        ↓ Prometheus tự đánh giá mỗi 15s
  Prometheus:9090 ──alert──> Alertmanager:9093 ──> receiver (hiện rỗng)
        ↓ scrape + datasource alertmanager
  Grafana: xem + silence được

SILO 2 — GRAFANA-MANAGED
  Rule tạo trong Grafana UI (/alerting/alert-rules)
        ↓ Grafana scheduler tự đánh giá
  Grafana Alertmanager nội bộ ("local notifier") → contact point
```

Hai silo **không** đồng bộ rule cho nhau. Log Grafana có dòng
`Sending alerts to local notifier` = đang chạy silo 2.

### 5.2. Xem alert Prometheus trong Grafana (đã cấu hình sẵn)

Datasource `alertmanager` đã khai báo trong
`monitoring/grafana/provisioning/datasources/datasource.yml`:

```yaml
- name: Alertmanager
  uid: alertmanager
  type: alertmanager
  url: http://alertmanager:9093
  jsonData:
    implementation: prometheus
```

Sau khi `docker compose ... up -d`, mở:

| Muốn xem | Vào đâu |
|---|---|
| Tất cả rule + trạng thái | **Alerting → Alert rules** (`/alerting/list`) |
| 5 rule Prometheus của core-service | nhóm `core-service.rules` (nguồn `/etc/prometheus/rules/core-service.yml`) |
| Silence (tắt tạm alert) | **Alerting → Silences** → chọn **External Alertmanagers → Alertmanager** |
| Alert đang firing | **Alerting → Active notifications** hoặc dashboard *Alerting — core-service* |
| UI gốc Alertmanager | http://localhost:9093 |

> Đã verify: dropdown Silences hiện `External Alertmanagers → Alertmanager`;
> proxy `/api/datasources/proxy/uid/alertmanager/api/v2/alerts` trả đúng JSON alert
> (kể cả trường `receivers: [{name: "critical"}]` — route theo `severity` hoạt động).

### 5.3. Dashboard Alerting

`monitoring/grafana/provisioning/dashboards/alerting-core-service.json` (uid `core-service-alerting`) gồm:
- **Stat**: alert đang FIRING / PENDING, tổng số rule, core-service UP
- **Time series**: alert firing theo tên, notification rate Prometheus → Alertmanager
- **Sức khỏe Alertmanager**: config reload, notification lỗi, queue length
- **Ngưỡng alert**: tỷ lệ 5xx, latency p95, heap usage — kèm đường ngưỡng để biết sắp fire chưa

Mở: http://localhost:3000/d/core-service-alerting

### 5.4. ⚠️ Bẫy đã gặp: KHÔNG dùng contact point type `alertmanager`

Grafana 13.1.3 **vẫn có** plugin `datasource/alertmanager` (đọc/silence được)
nhưng contact point type `alertmanager` đã **bị loại bỏ**. Đã thử và fail:

```
failure to map file contact-points.yml:
  failure parsing contact points: alertmanager-forward:
  unknown integration type: alertmanager
```

Hệ quả nghiêm trọng: **module `provisioning` của Grafana FAILED HOÀN TOÀN**
(không chỉ alerting) — `/api/datasources` trả 401/500, dashboard không nạp.
Nếu gặp lỗi này, xoá ngay file contact point có `type: alertmanager`.

=> Không thể "forward" alert Grafana-managed sang Prometheus Alertmanager bằng
provisioning file nữa. Muốn một nơi chứa tất cả alert: khai báo rule ở **silo 1**
(`monitoring/prometheus/rules/*.yml`).

### 5.5. ⚠️ Alert rules provisioning qua file KHÔNG hoạt động

Trên Grafana 13 (alerting mới / unistore), provisioning alert rules qua YAML
báo success trong log nhưng API trả `Groups: 0`. → Tạo rule Grafana-managed qua
UI: **Alerting → Alert rules → New alert rule**.

### 5.6. Alert đang có cho core-service

5 rule trong `monitoring/prometheus/rules/core-service.yml`:

| Alert | Điều kiện | for | Severity |
|---|---|---|---|
| `CoreServiceDown` | `up{job="core-service"} == 0` | 2m | critical |
| `CoreServiceHighErrorRate` | 5xx ratio > 5% (5m) | 5m | warning |
| `CoreServiceHighLatencyP95` | `histogram_quantile(0.95, ...) > 2` | 5m | warning |
| `CoreServiceHighHeapUsage` | heap used/max > 85% | 5m | warning |
| `CoreServiceHealthDown` | vẫn down sau 5m | 5m | critical |

Nên bổ sung (cần Loki → tạo Grafana-managed qua UI):
- Log ERROR tăng đột biến: `sum(count_over_time({app="NGN AI core", level="ERROR"}[5m])) > 20`
- Cảnh báo ingestion: đã có scheduler tự đánh `FAILED`, xem `docs/ingestion-status-fallback.md`

### 5.7. Test alert end-to-end

Kiểm tra pipeline còn thông (không cần chờ app thật sự down):

```bash
# 1. Đẩy alert giả vào Alertmanager
curl -X POST http://localhost:9093/api/v2/alerts \
  -H "Content-Type: application/json" \
  -d '[{"labels":{"alertname":"CoreServiceTestAlert","severity":"critical","service":"core-service"},
       "annotations":{"summary":"test"}}]'

# 2. Xác nhận đã vào Alertmanager
curl -s http://localhost:9093/api/v2/alerts

# 3. Xác nhận Grafana ĐỌC được (qua datasource proxy)
curl -s http://localhost:3000/api/datasources/proxy/uid/alertmanager/api/v2/alerts
```

Kết quả mong đợi: bước 2 và 3 trả cùng nội dung, alert có
`"receivers": [{"name": "critical"}]` (route theo `severity=critical`).

### 5.8. Gửi email qua Gmail SMTP

```
Prometheus ──alert──> Alertmanager:9093 ──SMTP STARTTLS:587──> Hộp thư Gmail
```

**Bước 1 — Tạo `monitoring/.env`** (file này ĐÃ được `.gitignore`, không commit):

```bash
copy monitoring\.env.example monitoring\.env
```

Nội dung:

```dotenv
SMTP_SMARTHOST=smtp.gmail.com:587
SMTP_USER=<gmail-cua-ban>@gmail.com
SMTP_PASSWORD=abcd efgh ijkl mnop     # Gmail App Password 16 ký tự
SMTP_FROM=<gmail-cua-ban>@gmail.com   # Với Gmail PHẢI trùng SMTP_USER
SMTP_TO=<noi-nhan>@gmail.com          # Test nhanh: để trùng SMTP_USER
```

Lấy **App Password** (KHÔNG dùng mật khẩu đăng nhập Gmail):
1. Bật **2-Step Verification** cho tài khoản Google
2. Vào https://myaccount.google.com/apppasswords
3. Tạo App password → dán vào `SMTP_PASSWORD`

**Bước 2 — Khởi động:**

```bash
docker compose -f monitoring/docker-compose.yml up -d
```

**Bước 3 — Kiểm tra đã render đúng chưa:**

```bash
docker logs monitoring-alertmanager --tail 20
```
Log mong đợi:
```
[entrypoint] Rendering alertmanager.yml with SMTP env...
Checking '/tmp/alertmanager.rendered.yml'  SUCCESS
[entrypoint] Config OK. Starting Alertmanager...
```

**Bước 4 — Test gửi:**

```bash
curl -X POST http://localhost:9093/api/v2/alerts \
  -H "Content-Type: application/json" \
  -d '[{"labels":{"alertname":"CoreServiceGmailTest","severity":"critical",
        "service":"core-service"},
       "annotations":{"summary":"TEST Gmail SMTP","description":"Kiem tra gui mail."}}]'

# Xác nhận qua metric (chắc chắn hơn đọc log):
curl -s http://localhost:9093/metrics | grep 'notifications_total{integration="email"}'
# -> alertmanager_notifications_total{integration="email"} 1
```

Mail tới sau ~10s (`group_wait` của route critical).

#### ⚠️ Tại sao phải dùng placeholder `__SMTP_*__` + entrypoint

**Alertmanager KHÔNG có `--config.expand-env`.** Đã kiểm chứng:

```
$ alertmanager --config.expand-env
alertmanager: error: unknown long flag '--config.expand-env'
```

Nghĩa là **không thể** viết `${SMTP_PASSWORD}` trong `alertmanager.yml` — nó sẽ
được gửi nguyên chuỗi literal và Gmail trả `authError`.

Giải pháp đang dùng: `alertmanager.yml` chỉ chứa placeholder `__SMTP_*__`, và
`entrypoint` của container dùng `sed` thay giá trị thật từ env rồi validate bằng
`amtool check-config` trước khi chạy:

```yaml
entrypoint:
  - /bin/sh
  - -c
  - |
    sed -e "s|__SMTP_PASSWORD__|$$SMTP_PASSWORD|g" \
        /etc/alertmanager/alertmanager.yml > /tmp/alertmanager.rendered.yml
    amtool check-config /tmp/alertmanager.rendered.yml
    exec /bin/alertmanager --config.file=/tmp/alertmanager.rendered.yml
```

> ℹ️ Mật khẩu Gmail có **dấu cách** (`abcd efgh ijkl mnop`) vẫn hoạt động —
> placeholder được bọc trong dấu nháy kép `"..."` trong YAML nên `sed` render
> ra đúng. Đã verify bằng `amtool check-config` + test gửi mail thật.

> 🔒 **Production:** dùng `auth_password_file` thay cho `auth_password` (mount
> file secret, chmod 600) — tránh password nằm trong biến môi trường. Xem ghi
> chú cuối `monitoring/alertmanager/alertmanager.yml`.

> ⚠️ **Bug template đã gặp & đã sửa:** `{{ if .EndsAt }}` **không** hoạt động vì
> `.EndsAt` là `time.Time` zero-value (truthy) chứ không phải nil → mail FIRING
> vẫn hiện `Ended 0001-01-01`. Phải dùng `{{ if not .EndsAt.IsZero }}`.

### 5.9. Gửi thêm Slack / Telegram

Thêm block vào receiver `critical` trong `monitoring/alertmanager/alertmanager.yml`:

```yaml
    slack_configs:
      - api_url: "__SLACK_WEBHOOK__"      # hoặc hardcode URL
        channel: "#alerts"
        send_resolved: true
        title: '[CRITICAL] {{ .GroupLabels.alertname }}'
        text: '{{ range .Alerts }}{{ .Annotations.summary }}{{ end }}'
```

Nếu dùng placeholder `__SLACK_WEBHOOK__`, thêm biến vào `monitoring/.env` và
thêm dòng `sed` tương ứng trong `entrypoint` của service `alertmanager`.

Telegram cần `telegram_configs` với `bot_token` + `chat_id`. Sau khi sửa →
`docker compose ... up -d` → kiểm tra `GET /api/v2/receivers`.


## 6. Cấu trúc thư mục monitoring

```
monitoring/
├── .env.example                              # Mẫu cấu hình SMTP (copy → .env)
├── .env                                      # Secret thật (ĐÃ .gitignore)
├── docker-compose.yml                        # Prometheus + Grafana + Loki + Alertmanager
├── prometheus/
│   ├── prometheus.yml                        # scrape config (basic auth hardcode, target :8081)
│   └── rules/core-service.yml                # 12 alert rule (5 hạ tầng + 7 nghiệp vụ)
├── alertmanager/
│   └── alertmanager.yml                      # route + receiver EMAIL (placeholder __SMTP_*__)
└── grafana/
    └── provisioning/
        ├── datasources/datasource.yml        # Prometheus + Loki + Alertmanager
        ├── alerting/alerting.yml             # CHỈ comments (rules tạo qua UI)
        └── dashboards/
            ├── dashboard.yml                 # provider nạp dashboard tự động
            ├── spring-boot-core.json         # dashboard metrics/logs
            ├── alerting-core-service.json    # dashboard alerting
            ├── business-metrics-core-service.json  # dashboard nghiệp vụ
            └── audit-security-core-service.json    # dashboard audit (Loki)
```

## 7. Gỡ cài đặt

```bash
docker compose -f monitoring/docker-compose.yml down -v   # -v xóa luôn volume data
```

## 8. Business metrics tùy chỉnh (@Timed / @Counted)

Ngoài metrics HTTP mặc định (`http.server.requests`), ta đo riêng các nghiệp vụ quan trọng bằng annotation Micrometer.

### Kích hoạt aspect — `core/src/main/java/ai/configuration/MetricsConfig.java`

```java
@Configuration
public class MetricsConfig {
    @Bean public TimedAspect timedAspect(MeterRegistry registry) { return new TimedAspect(registry); }
    @Bean public CountedAspect countedAspect(MeterRegistry registry) { return new CountedAspect(registry); }
}
```

### Các method đang được đo

| Method | @Counted | @Timed | Metric Prometheus |
|---|---|---|---|
| `AuthService.auth` (login) | `auth.login.attempts` | `auth.login` | `auth_login_attempts_total`, `auth_login_seconds_*` |
| `TopicService.getAll` | `api.topic.list.calls` | `api.topic.list` | `api_topic_list_calls_total`, `api_topic_list_seconds_*` |
| `NoteBookService.getAll` | `api.notebook.list.calls` | `api.notebook.list` | `api_notebook_list_calls_total`, `api_notebook_list_seconds_*` |
| `DraftService.getAll` | `api.draft.list.calls` | `api.draft.list` | `api_draft_list_calls_total`, `api_draft_list_seconds_*` |

- Tag tự động của @Counted/@Timed: `class`, `method`, `exception`, `result` (`success`/`failure`).
- Counter đếm thất bại qua `exception` (vd login sai → `exception="AppException"`, `result="failure"`).
- Timer có histogram (`_bucket`) vì đã bật `management.metrics.distribution.percentiles-histogram` cho các tên này trong `application.yml` → Grafana tính được p95.

### Cách thêm metric cho API/service khác

```java
@Counted(value = "api.orders.fetch.calls", description = "Số lần get list đơn hàng")
@Timed(value = "api.orders.fetch", description = "Thời gian get list đơn hàng")
public List<OrderDto> getAll(OrderFilterDto filterDto) { ... }
```

Rồi thêm panel vào `spring-boot-core.json` với query:
```promql
sum(rate(api_orders_fetch_calls_total[$__rate_interval]))            # rate
histogram_quantile(0.95, sum(rate(api_orders_fetch_seconds_bucket[$__rate_interval])) by (le))  # p95
```

> Ghi chú: metric chỉ xuất hiện sau khi method được gọi lần đầu (Micrometer lazy-register), và Prometheus tự nhận metric mới khi scrape lại (mỗi 15s) — không cần sửa config Prometheus.
