# 3.4 Mô hình vật lý của hệ thống

## 3.4.1 Định nghĩa và phạm vi

Mô hình vật lý mô tả **cách bố trí hệ thống trên hạ tầng thực tế**: vùng mạng nào, máy chủ nào, địa chỉ gì, cổng nào, thành phần nào chạy trên cùng một máy, lưu lượng đi qua thiết bị nào theo thứ tự nào.

Mô hình vật lý dưới đây được xây dựng từ **cấu hình triển khai hiện hành** của hệ thống (`application.yml`, `Dockerfile`, `docker-compose.yml`, `monitoring/docker-compose.yml`). Các thông số địa chỉ, cổng là **số liệu thực tế** trong tệp cấu hình.

Các nội dung liên quan cấu hình thiết bị bảo mật được trình bày ở mức chức năng, không nêu chi tiết kỹ thuật 🔒.

> **Ghi chú ký hiệu:** ⚠️ = thông số suy luận từ cấu hình, cần cán bộ vận hành xác nhận trước khi ban hành hồ sơ.

## 3.4.2 Sơ đồ vùng mạng và luồng lưu lượng

```mermaid
flowchart TB
    INT(["Internet"])

    subgraph Z0["VÙNG BIÊN — Edge / Perimeter 🔒"]
        direction LR
        FW["Thiết bị tường lửa<br/>Firewall"]
        WAF["Thiết bị bảo vệ ứng dụng web<br/>WAF<br/><i>Kết thúc TLS</i>"]
        LB["Cân bằng tải /<br/>Reverse Proxy<br/><i>Định tuyến theo tiền tố /api/v1</i>"]
    end

    subgraph ZAPP["VÙNG ỨNG DỤNG — 192.168.30.0/24"]
        direction LR
        CORE["Máy chủ Core Service<br/>Cổng 8080<br/>Tiền tố /api/v1 ⚠️"]
        MON["Bộ giám sát<br/>Prometheus 9090<br/>Grafana 3000<br/>Loki 3100<br/>Alertmanager 9093"]
    end

    subgraph ZDATA["VÙNG DỮ LIỆU"]
        direction LR
        PGS[("PostgreSQL<br/>192.168.30.72:5432<br/>cơ sở dữ liệu core_service_3")]
        RDS[("Redis<br/>192.168.30.71:6379")]
        MIN[("MinIO<br/>192.168.30.71:9000<br/>3 kho: knowledgetopics<br/>notebookllm<br/>knowledgedrafts")]
    end

    subgraph ZAI["VÙNG AI VÀ XỬ LÝ — 192.168.30.0/24"]
        direction LR
        RAG["Dịch vụ RAG<br/>192.168.30.75:8002<br/><i>Hỏi đáp · Soạn thảo<br/>Sinh văn bản phụ trợ</i>"]
        ING["Dịch vụ Ingestion<br/>192.168.30.73:8000<br/><i>Trích xuất · Nhúng vector</i>"]
        VS[("Vector Store<br/>chỉ mục ngữ nghĩa ⚠️")]
        GPU["Máy chủ AI GPU<br/><i>Suy luận mô hình ngôn ngữ</i> ⚠️"]
    end

    subgraph ZSEC["VÙNG BẢO MẬT — 192.168.200.0/24"]
        direction LR
        OTP["Cổng OTP / LDAP<br/>192.168.200.42:16500<br/><i>Mã khách hàng: ngn</i>"]
    end

    INT --> FW
    FW --> WAF
    WAF --> LB
    LB --> CORE
    LB -.->|"trang xem công khai"| CORE
    CORE --> PGS
    CORE --> RDS
    CORE --> MIN
    CORE <-->|"HTTPS · SSE"| RAG
    CORE <-->|"HTTPS · webhook"| ING
    CORE <-->|"HTTPS · khoá API"| OTP
    RAG --> VS
    ING --> VS
    RAG --> GPU
    MON -.->|"scrape chỉ số"| CORE

    style Z0 fill:#fce4ec,stroke:#ad1457
    style ZAPP fill:#e8f5e9,stroke:#2e7d32
    style ZDATA fill:#fff3e0,stroke:#ef6c00
    style ZAI fill:#e3f2fd,stroke:#1565c0
    style ZSEC fill:#f3e5f5,stroke:#6a1b9a
```

## 3.4.3 Bảng phân bổ máy chủ và cổng ✅

| Thành phần | Địa chỉ / Cổng | Căn cứ |
|---|---|---|
| **Core Service** | Cổng `8080`, tiền tố `/api/v1` | `application.yml` |
| **PostgreSQL** | `192.168.30.72:5432`, cơ sở dữ liệu `core_service_3` | `application.yml` |
| **Redis** | `192.168.30.71:6379`, thời gian chờ kết nối 60 giây | `application.yml` |
| **MinIO** | `192.168.30.71:9000`, 3 kho: `knowledgetopics`, `notebookllm`, `knowledgedrafts` | `application.yml` |
| **Dịch vụ RAG** | `192.168.30.75:8002`, thời gian chờ kết nối 60 giây, chờ phản hồi 360 giây | `application.yml` |
| **Dịch vụ Ingestion** | `192.168.30.73:8000`, thời gian chờ phản hồi 180 giây | `application.yml` |
| **OTP / LDAP** | `192.168.200.42:16500`, thời gian chờ phản hồi 180 giây | `application.yml` |
| **Prometheus** | `9090` | `monitoring/docker-compose.yml` |
| **Grafana** | `3000` | `monitoring/docker-compose.yml` |
| **Loki** | `3100` | `monitoring/docker-compose.yml` |
| **Alertmanager** | `9093` | `monitoring/docker-compose.yml` |

**Nhận xét về bố trí:** ứng dụng và các dịch vụ dữ liệu nằm **cùng dải mạng 192.168.30.0/24** nhưng khác máy chủ; dịch vụ OTP/LDAP nằm **dải mạng riêng 192.168.200.0/24** — thể hiện việc tách vùng bảo mật cho hệ thống định danh dùng chung của tỉnh. Đây là bố trí hợp lý: dịch vụ định danh là tài sản dùng chung, cần kiểm soát chặt hơn ứng dụng nghiệp vụ.

## 3.4.4 Sơ đồ triển khai container

```mermaid
flowchart TB
    subgraph HOST["Máy chủ ứng dụng — Docker Engine"]
        subgraph NET["Mạng nội bộ: core-network (bridge)"]
            C1["Container: core-service<br/>image: eclipse-temurin:25-jre-alpine<br/>cổng 8080:8080<br/>chạy non-root: appuser<br/>múi giờ: Asia/Ho_Chi_Minh"]
        end
        HC["Health check<br/>GET /api/v1/actuator/health/readiness<br/>chu kỳ 30 giây<br/>khởi động chờ 60 giây<br/>3 lần thử"]
    end

    subgraph MONSTACK["Bộ giám sát — Docker Compose riêng"]
        PR["Prometheus<br/>9090"]
        GF["Grafana<br/>3000"]
        LK["Loki<br/>3100"]
        AM["Alertmanager<br/>9093"]
    end

    subgraph EXTDB["Hạ tầng dữ liệu (ngoài container)"]
        DB[("PostgreSQL")]
        RD[("Redis")]
        MN[("MinIO")]
    end

    subgraph EXTSVC["Dịch vụ AI (ngoài container)"]
        RG["RAG 8002"]
        IG["Ingestion 8000"]
        GP["AI GPU"]
    end

    C1 --> DB
    C1 --> RD
    C1 --> MN
    C1 <--> RG
    C1 <--> IG
    RG --> GP
    PR -.->|"scrape chỉ số"| C1
    LK -.->|"nhận log"| C1
    PR --> AM
    GF --> PR
    GF --> LK
    HC -.->|"kiểm tra"| C1

    style C1 fill:#1f4e79,color:#fff
    style HOST fill:#e8f5e9,stroke:#2e7d32
    style MONSTACK fill:#f3e5f5,stroke:#6a1b9a
```

**Chi tiết Dockerfile** ✅:

| Đặc điểm | Giá trị | Ý nghĩa |
|---|---|---|
| Ảnh build | `maven:3.9.9-eclipse-temurin-25` | Bảo đảm biên dịch bằng đúng JDK 25 |
| Ảnh chạy | `eclipse-temurin:25-jre-alpine` | Chỉ JRE, kích thước nhỏ, ít bề mặt tấn công |
| Tối ưu tầng | Copy `pom.xml` trước, mã nguồn sau | Tận dụng bộ đệm tầng của Docker khi chỉ đổi mã nguồn |
| Người dùng | `appuser` (không đặc quyền) | Giảm thiệt hại nếu bị khai thác lỗ hổng |
| Múi giờ | `Asia/Ho_Chi_Minh` | Log và báo cáo đúng giờ Việt Nam |
| Health check | Gọi endpoint readiness | Bộ điều phối biết khi nào container sẵn sàng nhận tải |

## 3.4.5 Chuỗi xác thực tầng API theo vùng

```mermaid
flowchart LR
    REQ["Yêu cầu vào"] --> P{"Tiền tố đường dẫn?"}
    P -->|"/public/**"| C0["Chuỗi lọc 0<br/>Mở ở tầng khung<br/>+ lọc xác thực token chia sẻ"]
    P -->|"/actuator/**"| C1["Chuỗi lọc 1<br/>Health/Info mở<br/>Còn lại xác thực cơ bản"]
    P -->|"/auth/**"| C2["Chuỗi lọc 2<br/>Đăng nhập mở<br/>Chọn đơn vị yêu cầu JWT"]
    P -->|"/user/** /admin/** /category/**"| C3["Chuỗi lọc 3<br/>Bắt buộc JWT"]

    C3 --> JWT["Giải mã JWT tuỳ biến<br/>Gọi dịch vụ xác thực nội bộ<br/>để kiểm tra hiệu lực"]
    JWT --> PERM["Kiểm tra quyền chi tiết<br/>tài nguyên × hành động × phạm vi"]
    PERM --> SVC["Phương thức nghiệp vụ"]
    C2 --> SVC
    C0 --> SVC
    C1 --> ACT["Endpoint quản trị"]

    style C3 fill:#e8f5e9,stroke:#2e7d32
    style JWT fill:#fff3e0,stroke:#ef6c00
    style PERM fill:#fce4ec,stroke:#ad1457
```

## 3.4.6 Luồng lưu lượng giữa các vùng

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant WAF as WAF / Cân bằng tải
    participant CORE as Core Service
    participant PG as PostgreSQL
    participant RD as Redis
    participant MN as MinIO
    participant RAG as Dịch vụ RAG
    participant ING as Dịch vụ Ingestion

    U->>WAF: HTTPS (đã kết thúc TLS tại WAF)
    WAF->>CORE: HTTP nội bộ, tiền tố /api/v1
    CORE->>RD: Kiểm tra đệm cấu hình
    CORE->>PG: Truy vấn nghiệp vụ
    CORE-->>U: Trả kết quả (qua WAF)

    Note over CORE,MN: Luồng tải tệp
    CORE->>MN: Ghi tệp
    CORE->>ING: HTTPS gửi yêu cầu nạp
    ING-->>CORE: Webhook báo trạng thái
    CORE->>PG: Cập nhật trạng thái

    Note over CORE,RAG: Luồng hỏi đáp
    CORE->>RAG: HTTPS, luồng SSE
    RAG-->>CORE: Đẩy từng đoạn kết quả
    CORE-->>U: Chuyển tiếp SSE
```

## 3.4.7 Yêu cầu tài nguyên (khuyến nghị) ⚠️

Các giá trị dưới đây là **khuyến nghị tham khảo**, cần cán bộ vận hành hiệu chỉnh theo tải thực tế:

| Thành phần | CPU | Bộ nhớ | Ổ đĩa | Ghi chú |
|---|---|---|---|---|
| Core Service | 2 nhân | 4 GB | 20 GB | Cấu hình bộ nhớ máy ảo Java nên đặt 2–3 GB |
| PostgreSQL | 4 nhân | 8 GB | 500 GB SSD | Dữ liệu nghiệp vụ + nhật ký kiểm toán tăng liên tục |
| Redis | 1 nhân | 2 GB | 5 GB | Bộ nhớ đệm + semaphore |
| MinIO | 2 nhân | 4 GB | Theo nhu cầu | Phụ thuộc dung lượng tệp nguồn |
| Dịch vụ RAG | 4 nhân | 8 GB | 50 GB | Không tính GPU |
| Dịch vụ Ingestion | 4 nhân | 8 GB | 50 GB | Xử lý tệp lớn cần bộ nhớ |
| Máy chủ AI GPU | Theo mô hình | Theo mô hình | 200 GB | **Hạ tầng dùng chung** |
| Bộ giám sát | 2 nhân | 4 GB | 100 GB | Lưu chỉ số 15–30 ngày |

## 3.4.8 Yêu cầu bảo mật hạ tầng 🔒

Các yêu cầu dưới đây thuộc phạm vi tài liệu an toàn thông tin, nêu ở mức chức năng:

1. **Phân vùng mạng**: ứng dụng, dữ liệu, dịch vụ định danh nằm ở các vùng mạng khác nhau; luật tường lửa chỉ mở đúng cổng cần thiết giữa các vùng.
2. **Không lộ dịch vụ nội bộ ra Internet**: PostgreSQL, Redis, MinIO, RAG, Ingestion **không** được công bố trực tiếp; chỉ Core Service nhận lưu lượng từ vùng biên.
3. **Bí mật tách khỏi mã nguồn**: toàn bộ mật khẩu, khoá API, khoá ký JWT đọc từ **biến môi trường** với giá trị mặc định chỉ dùng cho phát triển. Mười nhóm bí mật cần đặt riêng khi vận hành thật: mật khẩu cơ sở dữ liệu, mật khẩu Redis, khoá ký JWT, khoá API OTP, khoá truy cập MinIO, khoá API đính kèm, khoá API nạp dữ liệu, chữ ký callback nạp dữ liệu, chữ ký callback nguồn Notebook, mật khẩu Loki.
4. **Kiểm soát nguồn gốc yêu cầu (CORS)**: danh sách tên miền được phép cấu hình được; để trống nghĩa là cho phép tất cả (chỉ dùng khi phát triển).
5. **Chạy không đặc quyền**: container ứng dụng chạy bằng người dùng `appuser`, không phải `root`.
6. **Ghi vết đầy đủ**: mọi hành động nghiệp vụ quan trọng đều sinh bản ghi kiểm toán có địa chỉ IP và tác nhân người dùng.

## 3.4.9 Cấu hình bảo trì và giới hạn vận hành ✅

| Tham số | Giá trị mặc định | Ý nghĩa |
|---|---:|---|
| Bể luồng tác vụ định kỳ | 5 | Số tác vụ nền chạy song song |
| Giới hạn tệp mỗi yêu cầu (HTTP) | 100 MB | Chặn trước khi vào tầng nghiệp vụ |
| Giới hạn tổng yêu cầu (HTTP) | 100 MB | Chặn trước khi vào tầng nghiệp vụ |
| Chu kỳ quét thư mục tự động | 60 giây | Tần suất phát hiện tệp mới |
| Thời gian tệp phải ổn định | 60 giây | Tránh nạp tệp đang sao chép dở |
| Số tệp tối đa mỗi lượt quét | 30 | Chống quá tải đột biến |
| Số lần thử lại tự động | 3 | Ngân sách thử cho một tệp |
| Số lần thử xoá tối đa | 5 | Ngân sách thử cho hàng đợi xoá |
| Số lần thử gửi lại tối đa | 5 | Ngân sách thử cho việc gửi lại nguồn |
| Ngưỡng lỗi đồng bộ liên tiếp | 5 | Vượt ngưỡng → đánh dấu thất bại |
| Ngưỡng tác vụ kẹt | 180 phút | Vượt ngưỡng → đánh dấu thất bại |
| Thời gian sống token | 216.000 giây (60 giờ) | Buộc đăng nhập lại định kỳ |
| Thời gian chờ phiên SSE | 30 phút | Giao diện chủ động mở lại sau khi hết |
| Cửa sổ tin nhắn gần nhất — Topic | 10 | Số tin nhắn đưa vào ngữ cảnh |
| Cửa sổ tin nhắn gần nhất — Notebook | 14 | Số tin nhắn đưa vào ngữ cảnh |
| Ngưỡng nén hội thoại | 4 | Số tin nhắn tối thiểu trước khi nén lịch sử |

## 3.4.10 Phương án dự phòng và tính sẵn sàng

| Lớp | Phương án |
|---|---|
| **Ứng dụng** | Triển khai nhiều tiến trình sau Cân bằng tải; health check để tự loại bỏ tiến trình lỗi |
| **Cơ sở dữ liệu** | Sao lưu định kỳ + nhật ký giao dịch; có thể dựng bản sao chờ (standby) |
| **Bộ nhớ đệm** | Redis mất kết nối chỉ mất phần tăng tốc — **hệ thống vẫn chạy** (đệm cấu hình có giá trị mặc định; đệm gợi ý câu hỏi là tuỳ chọn) |
| **Lưu trữ tệp** | MinIO chạy cụm nhiều ổ theo mô hình phân tán |
| **Dịch vụ AI** | Lỗi dịch vụ AI trả thông điệp nghiệp vụ rõ ràng, không treo giao diện; tác vụ phụ trợ hỏng không ảnh hưởng chức năng chính |
| **Nạp dữ liệu** | Hàng đợi xoá + tác vụ định kỳ đối soát; retry thủ công có điểm vào rõ ràng |
| **Giám sát** | Cảnh báo tự động theo quy tắc: ứng dụng ngừng phản hồi, tỉ lệ lỗi 5xx, độ trễ phân vị 95, sử dụng bộ nhớ |

---

# Phụ lục A — Bảng tổng hợp thông số kỹ thuật

| Nhóm | Thông số | Giá trị |
|---|---|---|
| **Nền tảng** | Ngôn ngữ | Java 25 (Temurin) |
| | Khung ứng dụng | Spring Boot 4.0.6 |
| | Kiến trúc mã nguồn | Maven đa mô-đun (core, common) |
| **Bảo mật** | Cơ chế xác thực | OAuth2 Resource Server + JWT (Nimbus JOSE) |
| | Số chuỗi lọc | 4 |
| | Ma trận quyền | 11 tài nguyên × 7 hành động |
| | Chống dò mật khẩu | Đếm số lần sai + khoá có thời hạn |
| **Dữ liệu** | Cơ sở dữ liệu chính | PostgreSQL |
| | Quản lý lược đồ | Flyway, 36 phiên bản, 25 bảng |
| | Bộ nhớ đệm | Redis |
| | Lưu trữ tệp | MinIO (S3-compatible), 3 kho |
| **Tích hợp** | Dịch vụ AI | RAG service (8002), Ingestion service (8000) |
| | Dịch vụ định danh | OTP / LDAP (16500) |
| | Giao thức hỏi đáp | HTTPS + Server-Sent Events |
| | Giao thức báo trạng thái | Webhook có chữ ký chia sẻ |
| **Giám sát** | Chỉ số | Prometheus |
| | Trực quan hoá | Grafana |
| | Log tập trung | Loki |
| | Cảnh báo | Alertmanager |
| **Vận hành** | Đóng gói | Docker (multi-stage, non-root, alpine) |
| | Health check | Endpoint readiness, 30 giây/lần |
| | Tác vụ định kỳ | 3 bộ lập lịch, bể luồng 5 |
| **Quy mô** | Dòng mã Java | ~29.000 (413 tệp) |
| | Điểm cung cấp API | 228 (35 lớp controller) |
| | Lớp nghiệp vụ | 40 |
