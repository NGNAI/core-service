# 3.1 Mô hình tổng thể

## 3.1.1 Định nghĩa

Mô hình tổng thể mô tả hệ thống ở **góc nhìn kiến trúc**: hệ thống gồm những khối chức năng lớn nào, chúng thuộc tầng nào, giao tiếp với nhau bằng giao thức gì, và hệ thống liên kết với những hệ thống bên ngoài nào. Mô hình **không** quan tâm khối đó chạy trên máy chủ nào, địa chỉ IP bao nhiêu — những nội dung đó thuộc mô hình vật lý (mục 3.4).

Trong kiến trúc tổng thể của sản phẩm Trợ lý ảo, **`core-service` đóng vai trò lớp trung gian nghiệp vụ (Business Middleware)**: hai cổng giao diện (người dùng và quản trị) **không** gọi trực tiếp các dịch vụ AI; mọi yêu cầu đều đi qua `core-service`. Lớp này chịu trách nhiệm định danh, phân quyền, quản lý dữ liệu nghiệp vụ, điều phối luồng gọi AI và lưu vết kiểm toán.

## 3.1.2 Sơ đồ ngữ cảnh (Context Diagram)

Sơ đồ ngữ cảnh xác định **ranh giới hệ thống**: cái gì thuộc hệ thống, cái gì là tác nhân bên ngoài.

```mermaid
flowchart LR
    subgraph Actors["Tác nhân người dùng"]
        A1["Cán bộ / Người dùng nghiệp vụ<br/>soạn thảo, hỏi đáp, tra cứu"]
        A2["Quản trị viên hệ thống<br/>phân quyền, cấu hình, giám sát"]
        A3["Người xem công khai<br/>qua liên kết chia sẻ"]
    end

    SYS["HỆ THỐNG TRỢ LÝ ẢO AI<br/>NGNAI Core Service<br/>(lớp trung gian nghiệp vụ)"]

    subgraph Ext["Hệ thống và dịch vụ bên ngoài"]
        E1["Dịch vụ RAG<br/>truy xuất tăng cường + mô hình ngôn ngữ"]
        E2["Dịch vụ Ingestion<br/>trích xuất · chia nhỏ · nhúng vector"]
        E3["Dịch vụ OTP / LDAP<br/>xác thực dùng chung"]
        E4["MinIO<br/>lưu trữ tệp đối tượng"]
        E5["Máy chủ AI GPU<br/>suy luận mô hình"]
        E6["Bộ giám sát<br/>Prometheus · Grafana · Loki"]
        E7["WAF / Cân bằng tải<br/>bảo vệ vùng biên"]
    end

    A1 -->|"Đăng nhập, hỏi đáp, soạn thảo,<br/>tải tài liệu"| SYS
    A2 -->|"Cấu hình hệ thống, phân quyền,<br/>xem báo cáo, giám sát"| SYS
    A3 -->|"Xem nội dung qua liên kết chia sẻ"| SYS
    SYS -->|"Hiển thị kết quả, trạng thái xử lý"| A1
    SYS -->|"Số liệu vận hành"| A2

    SYS <-->|"Hỏi đáp RAG, sinh tiêu đề,<br/>tóm tắt, gợi ý câu hỏi, xuất Word"| E1
    SYS <-->|"Nạp tài liệu, tra trạng thái,<br/>xoá vector"| E2
    SYS <-->|"Xác thực tài khoản,<br/>tra nhóm người dùng"| E3
    SYS <-->|"Tải lên / tải xuống tệp nguồn"| E4
    E1 -->|"Suy luận mô hình"| E5
    SYS -.->|"Chỉ số vận hành"| E6
    E7 -.->|"Bảo vệ luồng truy cập"| SYS

    style SYS fill:#1f4e79,color:#fff,stroke:#0d2b45,stroke-width:3px
    style Ext fill:#fff8e1,stroke:#e0a800
```

**Đọc sơ đồ:** mọi tương tác của người dùng cuối đều đi qua lớp bảo vệ WAF/Cân bằng tải (E7) rồi mới tới `core-service`. Người dùng **không** truy cập trực tiếp RAG service hay Ingestion service — đây là điểm then chốt của kiến trúc trung gian.

## 3.1.3 Sơ đồ kiến trúc phân tầng

```mermaid
flowchart TB
    subgraph T1["① TẦNG TRÌNH BÀY — Presentation Tier"]
        direction LR
        P1["Cổng người dùng<br/>(Next.js / React)<br/>Hỏi đáp · Soạn thảo · Kho tài liệu"]
        P2["Cổng quản trị<br/>(Next.js / React)<br/>Phân quyền · Cấu hình · Báo cáo"]
        P3["Trang xem công khai<br/>qua liên kết chia sẻ"]
    end

    subgraph T2["② TẦNG BẢO VỆ và ĐIỀU PHỐI — Security và Edge Tier 🔒"]
        direction LR
        S1["Tường lửa"]
        S2["WAF"]
        S3["Cân bằng tải /<br/>Reverse Proxy"]
    end

    subgraph T3["③ TẦNG ỨNG DỤNG — Application Tier"]
        direction LR
        A1["NGNAI Core Service<br/>Spring Boot 4 · Java 25<br/>Lớp trung gian nghiệp vụ"]
        A3["Dịch vụ RAG<br/>dịch vụ AI độc lập ⚠️"]
        A4["Dịch vụ Ingestion<br/>dịch vụ AI độc lập ⚠️"]
        A5["Dịch vụ OTP / LDAP"]
    end

    subgraph T4["④ TẦNG DỮ LIỆU — Data Tier"]
        direction LR
        D1[("PostgreSQL<br/>Dữ liệu nghiệp vụ")]
        D2[("Redis<br/>Đệm · Semaphore · Phiên")]
        D3[("MinIO<br/>Tệp nguồn")]
        D4[("Vector Store<br/>Chỉ mục ngữ nghĩa")]
    end

    subgraph T5["⑤ TẦNG DỊCH VỤ DÙNG CHUNG — Shared Infrastructure"]
        direction LR
        G1["Máy chủ AI GPU<br/>(suy luận mô hình ngôn ngữ)"]
        G2["Prometheus + Grafana + Loki<br/>+ Alertmanager"]
    end

    P1 --> T2
    P2 --> T2
    P3 --> T2
    T2 --> A1
    A1 --> D1
    A1 --> D2
    A1 --> D3
    A1 <-->|"HTTPS · SSE"| A3
    A1 <-->|"HTTPS · webhook"| A4
    A1 <-->|"HTTPS"| A5
    A3 --> D4
    A3 --> G1
    A4 --> D4
    A1 -.->|"chỉ số"| G2
    A3 -.->|"chỉ số"| G2
    A4 -.->|"chỉ số"| G2

    style T1 fill:#e3f2fd,stroke:#1565c0
    style T2 fill:#fce4ec,stroke:#ad1457
    style T3 fill:#e8f5e9,stroke:#2e7d32
    style T4 fill:#fff3e0,stroke:#ef6c00
    style T5 fill:#f3e5f5,stroke:#6a1b9a
```

## 3.1.4 Bảng thành phần hệ thống

### Nhóm A — Khối thuộc phạm vi hệ thống

| Mã | Thành phần | Vai trò | Công nghệ nền ✅ |
|:--:|---|---|---|
| A.1 | **NGNAI Core Service** | Lõi nghiệp vụ: định danh, phân quyền, quản lý hội thoại/soạn thảo/kho tài liệu, điều phối AI, kiểm toán | Spring Boot 4.0.6, Java 25, JPA + Flyway |
| A.2 | **Phân hệ Tiếp nhận API** | 35 lớp controller, 228 ánh xạ endpoint, chia 5 nhóm đường dẫn: `/auth`, `/user/**`, `/admin/**`, `/public/**`, `/category` | Spring MVC, Bean Validation |
| A.3 | **Phân hệ An ninh** | 4 chuỗi lọc bảo mật độc lập, JWT tự kiểm tra, ma trận quyền theo tài nguyên × hành động | Spring Security OAuth2 Resource Server, Nimbus JOSE |
| A.4 | **Phân hệ Điều phối AI** | Xây dựng ngữ cảnh hội thoại, gọi RAG service, xử lý luồng SSE, làm sạch kết quả mô hình | WebClient (Reactor), Jackson |
| A.5 | **Phân hệ Kho tài liệu** | Tải lên, lưu trữ, nạp vào vector, theo dõi trạng thái xử lý, retry/xoá | MinIO SDK, Spring Integration |
| A.6 | **Phân hệ Tác vụ định kỳ** | 3 bộ lập lịch: tự động nạp từ thư mục, bảo trì hàng đợi xoá, đồng bộ trạng thái nguồn | Spring `@Scheduled`, thread pool 5 |
| A.7 | **Phân hệ Cấu hình động** | Tham số hệ thống lưu trong cơ sở dữ liệu, đọc qua service có đệm, chỉnh nóng không cần triển khai lại | Bảng `system_settings`, Redis cache |
| A.8 | **Phân hệ Kiểm toán** | Ghi nhật ký hành động bất đồng bộ qua AOP cho mọi thao tác nghiệp vụ quan trọng | Spring AOP, bảng `audit_logs` |

### Nhóm B — Hạ tầng dùng chung (không thuộc riêng hệ thống)

| Mã | Thành phần | Vai trò | Ghi chú |
|:--:|---|---|---|
| B.1 | **Máy chủ AI GPU** | Cung cấp năng lực suy luận mô hình ngôn ngữ | **Tài sản dùng chung**; hồ sơ này chỉ mô tả phần năng lực mà hệ thống khai thác qua RAG service |
| B.2 | **Dịch vụ RAG** | Truy xuất tăng cường: tìm đoạn liên quan trong vector store, ghép ngữ cảnh, sinh câu trả lời | Dịch vụ độc lập; hợp đồng giao tiếp trình bày tại mục 3.2.6 |
| B.3 | **Dịch vụ Ingestion** | Trích xuất văn bản, chia nhỏ, nhúng vector, báo trạng thái qua webhook | Dịch vụ độc lập |
| B.4 | **Vector Store** | Lưu chỉ mục ngữ nghĩa của tài liệu | Thuộc phạm vi RAG service |
| B.5 | **Bộ nhớ đệm** | Đệm cấu hình, gợi ý câu hỏi, đếm truy cập trực tuyến | Redis |
| B.6 | **Lưu trữ đối tượng** | Chứa tệp nguồn của Topic / Notebook / Draft, 3 kho riêng biệt | MinIO, tương thích S3 |

### Nhóm C — Hệ thống ngoài tích hợp

| Mã | Hệ thống | Chiều dữ liệu | Nghiệp vụ |
|:--:|---|---|---|
| C.1 | **OTP / LDAP (Realtech)** | Hai chiều | Xác thực tài khoản qua LDAP; tra nhóm/đơn vị để gán quyền tự động; cấp mã OTP khi cần |
| C.2 | **Dịch vụ RAG** | Hai chiều | Hỏi đáp có ngữ cảnh, tạo/sửa bản soạn thảo, sinh tiêu đề, tóm tắt hội thoại, gợi ý câu hỏi, xuất tệp Word |
| C.3 | **Dịch vụ Ingestion** | Hai chiều | Nạp tệp vào vector store; trả trạng thái qua webhook có chữ ký |
| C.4 | **MinIO** | Hai chiều | Lưu và phục vụ tệp nguồn, liên kết tải xuống có thời hạn |
| C.5 | **Bộ giám sát** | Một chiều (gửi đi) | Chỉ số Prometheus, log tập trung qua Loki, cảnh báo qua Alertmanager |
| C.6 | **WAF / Cân bằng tải** 🔒 | Bảo vệ | Kiểm soát truy cập, chống tấn công tầng ứng dụng, kết thúc TLS, cân bằng tải |

## 3.1.5 Đặc điểm kiến trúc nổi bật

1. **Kiến trúc trung gian tập trung (API Gateway nghiệp vụ)**: hai cổng giao diện không giao tiếp trực tiếp với dịch vụ AI. Mọi yêu cầu đi qua `core-service` nên kiểm soát an ninh, ghi vết kiểm toán và áp chính sách nghiệp vụ chỉ cần thực hiện **một lần, một nơi**. Đây là căn cứ để bảo đảm an toàn thông tin khi mở rộng số lượng cổng giao diện.

2. **Tách biệt "nghiệp vụ" khỏi "trí tuệ nhân tạo"**: `core-service` sở hữu dữ liệu nghiệp vụ (người dùng, quyền, hội thoại, tài liệu, kiểm toán); RAG service sở hữu năng lực mô hình. Nhờ vậy có thể **thay mô hình ngôn ngữ, đổi vector store, nâng cấp RAG mà không sửa lõi nghiệp vụ** — và ngược lại.

3. **Bảo mật nhiều lớp theo vùng**: bốn chuỗi lọc bảo mật độc lập, mỗi chuỗi áp cho một nhóm đường dẫn (`/public/**` mở có kiểm soát token chia sẻ; `/actuator/**` xác thực riêng; `/auth/**` chỉ mở điểm đăng nhập; `/user/**` và `/admin/**` bắt buộc JWT). Bên trong còn lớp phân quyền chi tiết theo **tài nguyên × hành động** (ma trận 11 tài nguyên × 7 hành động).

4. **Xử lý dài hơi không chặn người dùng**: sinh câu trả lời dùng kênh **SSE** (Server-Sent Events) để đẩy từng đoạn kết quả về trình duyệt; nạp tài liệu chạy **bất đồng bộ**, trạng thái cập nhật về trình duyệt qua sự kiện SSE riêng. Người dùng thấy phản hồi ngay, không phải chờ tác vụ nặng kết thúc.

5. **Cấu hình động thay vì cấu hình cứng**: các tham số AI (mô hình, nhiệt độ, ngân sách ký tự đầu vào, số từ tóm tắt, số gợi ý tối đa, thời gian chờ) lưu trong **cơ sở dữ liệu** và đọc qua service có đệm. Điều chỉnh hành vi hệ thống **không cần build lại, không cần khởi động lại**.

6. **Chống trùng lặp và chống treo vĩnh viễn**: trước khi nạp lại một tệp, hệ thống **xoá vector cũ** trên RAG (best-effort) để tránh nhân đôi chỉ mục; bộ đếm lỗi và ngưỡng thời gian chặn tình trạng "chờ mãi không kết thúc" của tác vụ nạp dữ liệu.

7. **Đóng gói và vận hành chuẩn hoá**: một Dockerfile đa tầng (build → runtime `alpine` JRE 25), chạy bằng người dùng không đặc quyền, có health check đọc/ghi sẵn cho điều phối container; bộ giám sát đầy đủ (chỉ số, log tập trung, cảnh báo) đóng gói bằng Docker Compose.

---

# 3.2 Thuyết minh mô hình tổng thể

## 3.2.1 Căn cứ xây dựng mô hình

Mô hình tổng thể được xây dựng trên bốn căn cứ:

1. **Hiện trạng mã nguồn và cấu hình** của hệ thống (số liệu đo tại thời điểm lập hồ sơ: khoảng 29.000 dòng mã Java, 413 tệp, 228 điểm cung cấp API, 40 lớp nghiệp vụ, 25 bảng dữ liệu, 36 phiên bản migration).
2. **Yêu cầu nghiệp vụ** của hệ thống trợ lý ảo phục vụ công tác Đảng: hỏi đáp trên kho tri thức riêng, soạn thảo văn bản có trợ giúp AI, quản trị phân quyền chặt, lưu vết kiểm toán đầy đủ.
3. **Yêu cầu an toàn thông tin**: dữ liệu nghiệp vụ và dữ liệu huấn luyện/ngữ cảnh không được rời khỏi vùng kiểm soát; mọi truy cập phải qua lớp xác thực tập trung.
4. **Định hướng dùng chung hạ tầng**: hạ tầng GPU và dịch vụ AI được đầu tư một lần, phục vụ nhiều sản phẩm; `core-service` là một bên khai thác.

## 3.2.2 Thuyết minh tầng trình bày

Hai cổng giao diện được tách khỏi backend vì ba lý do:

- **Vòng đời phát triển khác nhau**: giao diện thay đổi thường xuyên theo nhu cầu nghiệp vụ; backend thay đổi chậm và cần ổn định để không phá hợp đồng API.
- **Nhu cầu bảo mật khác nhau**: cổng quản trị cần kiểm soát chặt hơn (đăng nhập nội bộ, có thể yêu cầu chứng thư số); cổng người dùng cần thuận tiện. Tách rời cho phép áp chính sách riêng.
- **Khả năng mở rộng độc lập**: có thể nhân bản số tiến trình cổng người dùng khi lưu lượng tăng mà không ảnh hưởng cổng quản trị.

**Trang xem công khai qua liên kết chia sẻ** là một kênh đặc biệt: người xem **không cần tài khoản**, chỉ cần token hợp lệ trong liên kết. Kênh này đi qua nhánh `/public/**` với bộ lọc xác thực token riêng — trình bày chi tiết tại mục 3.2.4.

**Ranh giới:** mã nguồn hai cổng giao diện do đơn vị khác phát triển, không nằm trong phạm vi hồ sơ này. Hồ sơ chỉ mô tả **hợp đồng giao tiếp** giữa giao diện và backend.

## 3.2.3 Thuyết minh tầng bảo vệ và điều phối

Mọi lưu lượng từ Internet vào hệ thống đi theo trình tự: **Internet → Tường lửa → WAF → Cân bằng tải / Reverse Proxy → Ứng dụng**.

- **Tường lửa** kiểm soát luồng mạng theo địa chỉ và cổng, ngăn truy cập trái phép giữa các vùng mạng.
- **WAF** lọc tấn công tầng ứng dụng (chèn mã, khai thác lỗ hổng web), đồng thời **kết thúc kết nối TLS**, chuyển tiếp yêu cầu đã giải mã vào backend.
- **Cân bằng tải / Reverse Proxy** phân phối tải, bảo đảm tính sẵn sàng khi một máy chủ ứng dụng gặp sự cố, và định tuyến theo tên miền (cổng người dùng, cổng quản trị, kênh chia sẻ công khai).

Ứng dụng có **tiền tố đường dẫn cố định `/api/v1`** cho toàn bộ API. Quy ước này cho phép cấu hình Reverse Proxy định tuyến theo tiền tố, đồng thời tách biệt rõ phần API với phần tài nguyên tĩnh (nếu có) ở tầng biên.

Chi tiết cấu hình thiết bị thuộc phạm vi tài liệu an toàn thông tin, không trình bày trong hồ sơ kiến trúc.

## 3.2.4 Thuyết minh tầng ứng dụng

### a) NGNAI Core Service — lớp trung gian nghiệp vụ

Đây là khối trung tâm. Vai trò **trung gian** thể hiện ở bốn điểm:

1. **Cổng vào duy nhất cho dữ liệu nghiệp vụ**: hai cổng giao diện không giữ trạng thái nghiệp vụ; mọi dữ liệu (người dùng, quyền, hội thoại, tài liệu, phản hồi) đều do `core-service` quản lý và làm nguồn sự thật.
2. **Cổng ra duy nhất cho dịch vụ AI**: `core-service` dựng ngữ cảnh gửi lên RAG service, nhận kết quả, **làm sạch** trước khi lưu hoặc trả về giao diện. Giao diện không biết RAG service ở đâu, dùng mô hình gì.
3. **Nơi áp chính sách nghiệp vụ**: kiểm tra quyền sở hữu tài nguyên, giới hạn dung lượng và loại tệp, giới hạn tần suất sinh gợi ý, chính sách khoá tài khoản khi đăng nhập sai.
4. **Nơi lưu vết**: mọi hành động quan trọng được ghi nhật ký kiểm toán bất đồng bộ, không làm chậm luồng nghiệp vụ.

Bên trong, lớp ứng dụng tổ chức theo mô hình quen thuộc: **lớp tiếp nhận yêu cầu → lớp nghiệp vụ → lớp truy cập dữ liệu**, với các phân hệ chức năng trình bày tại mục 3.3.

### b) Phân hệ An ninh — bốn chuỗi lọc độc lập

Hệ thống không dùng một chuỗi bảo mật chung mà **tách thành bốn chuỗi độc lập theo nhóm đường dẫn**, mỗi chuỗi có chính sách riêng:

| Thứ tự | Nhóm đường dẫn | Chính sách | Căn cứ thiết kế |
|:--:|---|---|---|
| 0 | `/public/**` | Mở hoàn toàn ở tầng khung; **bộ lọc riêng xác thực token chia sẻ** | Cho phép xem công khai có kiểm soát, không cần tài khoản |
| 1 | `/actuator/**` | Health/Info mở; còn lại xác thực cơ bản | Để bộ giám sát và điều phối container đọc sức khoẻ mà không lộ dữ liệu vận hành |
| 2 | `/auth/**` | Đăng nhập/kiểm tra token mở; chọn đơn vị yêu cầu đã xác thực | Chỉ mở đúng điểm cần thiết để lấy token |
| 3 | `/user/**`, `/admin/**`, `/category/**` | Bắt buộc xác thực JWT | Khu vực nghiệp vụ |

Việc tách chuỗi mang lại hai lợi ích: **nguyên tắc đặc quyền tối thiểu** (mỗi nhóm chỉ mở đúng cái cần) và **dễ kiểm toán** (đọc một chuỗi là biết toàn bộ chính sách của nhóm đó).

**Xác thực JWT:** hệ thống tự kiểm tra token qua một bộ giải mã tuỳ biến — mỗi lần xác thực đều **gọi lại dịch vụ xác thực nội bộ** để kiểm tra hiệu lực, thay vì tin hoàn toàn vào chữ ký. Cách làm này đánh đổi một lần gọi nội bộ để có khả năng **thu hồi token tức thời** — phù hợp yêu cầu an toàn thông tin của hệ thống nghiệp vụ Đảng.

**Phân quyền chi tiết:** ngoài lớp thô (được vào khu vực hay không), hệ thống có lớp tinh: ma trận **tài nguyên × hành động**. Mười một tài nguyên (toàn hệ thống, đơn vị, người dùng, vai trò, quyền, ba loại bộ dữ liệu, bảng điều khiển toàn cầu, truy cập quản trị, báo cáo) nhân bảy hành động (xem, tạo, sửa, xoá, phân bổ, gỡ, tất cả). Kiểm tra quyền thực hiện ngay tại tầng phương thức nghiệp vụ, không phụ thuộc giao diện.

### c) Phân hệ Điều phối AI

Đây là phần tạo khác biệt về kỹ thuật. Bốn năng lực chính:

1. **Hỏi đáp có ngữ cảnh (chat)**: hệ thống **không** gửi toàn bộ lịch sử hội thoại lên mô hình mỗi lượt. Thay vào đó, duy trì một **bản tóm tắt luân chuyển (rolling summary)** của phần hội thoại cũ, kèm một cửa sổ N tin nhắn gần nhất (mặc định 10 cho Topic, 14 cho Notebook), cộng danh sách tệp nguồn liên quan. Cách này giữ ngữ cảnh đủ dùng mà **không làm phình chi phí token** khi hội thoại dài.
2. **Sinh văn bản phụ trợ**: sinh tiêu đề hội thoại, tóm tắt hội thoại, sinh mô tả nguồn (source guide), gợi ý câu hỏi khi người dùng đang gõ. Các tác vụ này dùng **đường ống sinh văn bản chung** của RAG service, không có mô hình riêng — nhờ vậy thay mô hình chỉ cần đổi cấu hình.
3. **Làm sạch kết quả mô hình**: mô hình ngôn ngữ, nhất là mô hình có suy luận, thường trả kèm phần suy luận, nhãn `Title:`, câu dẫn hoặc đuôi tự bịa. Hệ thống có bộ làm sạch **áp dụng trước khi lưu cơ sở dữ liệu**, đồng thời cắt độ dài theo ngân sách từ/ký tự đã cấu hình để chống hiện tượng "tóm tắt phình to dần" qua nhiều lượt.
4. **Điều tiết tải**: tác vụ gợi ý câu hỏi (chạy khi người dùng đang gõ, nhạy cảm về độ trễ) được bảo vệ ba lớp: chặn độ dài tiền tố, đệm Redis theo `tiền tố | ngôn ngữ`, và giới hạn số yêu cầu đồng thời. Hết suất thì **từ chối nhanh** thay vì xếp hàng — bảo vệ trải nghiệm gõ phím.

Điểm cần nhấn mạnh: **mọi tác vụ AI đều best-effort**. Tác vụ phụ trợ (tiêu đề, tóm tắt, gợi ý) hỏng thì hệ thống vẫn chạy bình thường; Redis hỏng chỉ mất phần tăng tốc, không mất chức năng.

### d) Phân hệ Kho tài liệu

Quản lý vòng đời tệp nguồn của ba loại đối tượng: **Topic** (hội thoại theo chủ đề), **Notebook** (hội thoại theo tập tài liệu), **Draft** (bản soạn thảo có trợ giúp AI). Luồng chuẩn:

```
Tải lên → lưu MinIO → gửi ingestion → theo dõi trạng thái → vector hoàn tất
```

Ba cơ chế quan trọng:

1. **Rào chắn tải lên cấu hình được**: số tệp mỗi lần, dung lượng mỗi tệp, loại tệp được phép, tổng số nguồn của một Notebook — tất cả đọc từ cấu hình hệ thống, **điều chỉnh nóng**. Quy ước: giá trị `0` nghĩa là không giới hạn.
2. **Chống treo trạng thái**: ngoài việc nhận trạng thái qua webhook, còn một bộ lập lịch đối soát. Nó phân loại lỗi: **lỗi vĩnh viễn** (tác vụ không tồn tại trên dịch vụ nạp — đánh dấu thất bại ngay) và **lỗi tạm thời** (đếm số lần liên tiếp, vượt ngưỡng mới đánh dấu thất bại); tác vụ kẹt quá lâu ở trạng thái trung gian cũng bị đánh dấu thất bại. Nhờ vậy giao diện **không quay vô hạn**.
3. **Chống nhân đôi chỉ mục**: trước khi nạp lại (retry/redo/tự động nạp), hệ thống gọi xoá vector cũ trên RAG ở chế độ best-effort — vì cơ sở dữ liệu có thể ghi "thất bại" trong khi vector store đã có chỉ mục hoàn chỉnh. Không xoá trước thì nạp lại sẽ **tạo bản trùng**, làm sai kết quả truy xuất.

### e) Phân hệ Tác vụ định kỳ

Ba bộ lập lịch chạy nền với **bể luồng riêng (5 luồng)** — thiết kế có chủ đích vì mặc định của nền tảng chỉ có một luồng cho mọi tác vụ định kỳ, dễ gây nghẽn khi nhiều tác vụ trùng thời điểm:

| Bộ lập lịch | Chu kỳ | Nhiệm vụ |
|---|---|---|
| Tự động nạp dữ liệu | 60 giây | Quét thư mục đầu vào → chuyển sang vùng xử lý → nạp → trả về hoặc chuyển sang vùng lỗi |
| Bảo trì hàng đợi xoá | Định kỳ | Xử lý lại các yêu cầu xoá thất bại, giới hạn số lần thử |
| Đồng bộ trạng thái nguồn | Định kỳ | Đối soát trạng thái nạp/vector, chống treo vĩnh viễn |

**Tự động nạp dữ liệu** đáng chú ý vì phục vụ vận hành thực tế: cán bộ chỉ cần **thả tệp vào thư mục**, hệ thống tự nạp, tự thử lại khi lỗi, tự chuyển vùng lỗi khi hết ngân sách thử. Cơ chế chống trùng ở đây là **tái sử dụng bản ghi thất bại cũ** (tìm theo tên + thư mục cha + chủ sở hữu + đơn vị + nguồn + phạm vi) thay vì tạo bản ghi mới mỗi lần thử.

### f) Phân hệ Cấu hình động

Toàn bộ tham số điều chỉnh hành vi nằm trong bảng cấu hình hệ thống, chia nhóm (AI, bảo mật, liên hệ, giao diện...), có phân biệt **công khai** và **nội bộ**:

- Nhóm **công khai** được phục vụ qua `/public/settings` — giao diện đọc để hiển thị (ví dụ thông tin liên hệ, giới hạn tải lên) mà không cần đăng nhập.
- Nhóm **nội bộ** chỉ quản trị viên đọc/ghi qua `/admin/system-settings`.

Riêng nhóm AI cho phép **chỉ định mô hình riêng cho từng tác vụ**: nếu để trống khoá mô hình của tác vụ phụ trợ, hệ thống dùng mô hình chung. Đây là lý do cấu hình AI đặt trong cơ sở dữ liệu thay vì tệp cấu hình tĩnh — khi hạ tầng AI bổ sung một mô hình nhỏ chạy nhanh hơn cho tác vụ gợi ý, **chỉ cần điền một khoá, không phải sửa mã nguồn**.

### g) Phân hệ Kiểm toán

Mọi phương thức nghiệp vụ quan trọng được đánh dấu bằng một annotation khai báo: **hành động, tài nguyên, biểu thức lấy mã tài nguyên, mô tả**. Một khía cạnh lập trình (aspect) bắt lấy các lời gọi này và ghi nhật ký **bất đồng bộ**.

Bản ghi kiểm toán lưu: hành động (19 loại: đăng nhập, tạo, sửa, xoá, phân bổ, gỡ, tải lên, tải xuống, nạp dữ liệu, hội thoại, phản hồi, chia sẻ, thu hồi, lưu/khôi phục phiên bản...), tài nguyên, mã và tên tài nguyên, người dùng, đơn vị, địa chỉ IP, tác nhân người dùng, phương thức HTTP, đường dẫn, trạng thái, chi tiết, thông điệp lỗi.

Đặc điểm thiết kế: ghi **bất đồng bộ** để không làm chậm luồng nghiệp vụ; **không** ghi vào cùng giao dịch nghiệp vụ để một lỗi kiểm toán không làm hỏng giao dịch chính.

## 3.2.5 Thuyết minh tầng dữ liệu

Hệ thống dùng **bốn loại kho dữ liệu** có chủ đích:

| Loại | Dùng cho | Lý do lựa chọn |
|---|---|---|
| **Cơ sở dữ liệu quan hệ** (PostgreSQL) | Toàn bộ dữ liệu nghiệp vụ: người dùng, đơn vị, vai trò, quyền, hội thoại, tin nhắn, tài liệu nguồn, bản soạn thảo, kiểm toán, phản hồi, cấu hình | Dữ liệu nghiệp vụ có quan hệ chặt (người dùng–đơn vị–vai trò–quyền; hội thoại–tin nhắn–tệp); cần ràng buộc toàn vẹn và **di trú lược đồ có kiểm soát phiên bản** |
| **Bộ nhớ đệm** (Redis) | Đệm cấu hình hệ thống, đệm gợi ý câu hỏi, đếm truy cập trực tuyến, giới hạn đồng thời | Giảm tải truy vấn lặp lại; hỗ trợ cấu trúc nguyên tử (semaphore) cho điều tiết tải |
| **Lưu trữ đối tượng** (MinIO) | Tệp nguồn của Topic / Notebook / Draft, ba kho riêng | Tệp nhị phân không phù hợp lưu trong cơ sở dữ liệu; cần liên kết tải xuống có thời hạn; tương thích S3 nên dễ chuyển sang dịch vụ lưu trữ đám mây |
| **Vector store** (thuộc RAG) | Chỉ mục ngữ nghĩa của tài liệu | Truy xuất theo **ngữ nghĩa** thay vì từ khoá — điều kiện để trả lời đúng câu hỏi diễn đạt tự do |

**Nguyên tắc vàng của tầng dữ liệu:** lược đồ do **công cụ di trú (Flyway) quản lý duy nhất**, tầng ánh xạ đối tượng **không được tự tạo/sửa bảng**. Mỗi thay đổi lược đồ là một tệp di trú có số thứ tự, không sửa tệp cũ. Nguyên tắc này bảo đảm ba môi trường (phát triển, kiểm thử, vận hành) có lược đồ **giống hệt nhau** và mọi thay đổi đều truy vết được.

Bổ sung: **khoá ngoại có kiểm soát** — các bảng nối tin nhắn (`topic_messages`, `notebook_messages`, `draft_messages`) **không** đặt xoá dây chuyền, buộc nghiệp vụ phải xoá con tường minh trước khi xoá cha. Đây là lựa chọn có chủ đích để tránh xoá nhầm dữ liệu lịch sử.

## 3.2.6 Thuyết minh các tích hợp ngoài phạm vi

Điểm quan trọng cần nêu trong thuyết minh: **hệ thống không phải khối đóng**. Nó là trục nghiệp vụ kết nối với các dịch vụ chuyên trách.

| Tích hợp | Mục đích nghiệp vụ | Giao thức / Cơ chế | Tần suất |
|---|---|---|---|
| **Dịch vụ RAG — hỏi đáp** | Sinh câu trả lời có ngữ cảnh từ kho tri thức | HTTPS, **luồng SSE** (đẩy từng đoạn) | Theo thao tác người dùng |
| **Dịch vụ RAG — soạn thảo** | Tạo mới/chỉnh sửa bản soạn thảo theo yêu cầu | HTTPS, luồng SSE | Theo thao tác |
| **Dịch vụ RAG — tác vụ phụ trợ** | Sinh tiêu đề, tóm tắt hội thoại, gợi ý câu hỏi, mô tả nguồn | HTTPS, yêu cầu–phản hồi có **thời gian chờ riêng** | Nền và theo thao tác |
| **Dịch vụ RAG — xuất bản** | Kết xuất bản soạn thảo ra tệp Word | HTTPS, **truyền tệp nhị phân** | Theo yêu cầu |
| **Dịch vụ Ingestion — nạp tài liệu** | Trích xuất, chia nhỏ, nhúng vector | HTTPS + **webhook có chữ ký** báo trạng thái | Theo lần nạp |
| **Dịch vụ Ingestion — xoá** | Gỡ chỉ mục khi xoá tài liệu hoặc nạp lại | HTTPS, best-effort | Theo thao tác |
| **MinIO** | Lưu và phục vụ tệp nguồn | S3 API, liên kết có thời hạn | Liên tục |
| **OTP / LDAP** | Xác thực tài khoản dùng chung, tra nhóm để gán quyền | HTTPS + khoá API | Mỗi lần đăng nhập, đồng bộ định kỳ |
| **Bộ giám sát** | Chỉ số, log, cảnh báo | Prometheus scrape, Loki push | Liên tục |

**Ba nguyên tắc tích hợp** cần nêu trong thuyết minh:

1. **Xác thực hai chiều rõ ràng**: chiều đi dùng khoá API trong header; chiều về (webhook) dùng **chữ ký chia sẻ** đối chiếu trước khi xử lý. Không có tích hợp nào tin nhau vô điều kiện.
2. **Thời gian chờ phân biệt theo tác vụ**: tác vụ hỏi đáp dài hơi dùng thời gian chờ lớn; tác vụ gợi ý câu hỏi (người dùng đang gõ) dùng thời gian chờ ngắn riêng. Dùng một giá trị chung sẽ hoặc cắt ngang câu trả lời dài, hoặc làm giao diện gõ phím bị treo.
3. **Lỗi được phân loại, không xử lý đồng loạt**: lỗi kết nối, lỗi nghiệp vụ (4xx), lỗi hệ thống (5xx), lỗi vĩnh viễn (không tồn tại) — mỗi loại có cách xử lý và thông điệp riêng.

## 3.2.7 Ghi chú về phạm vi hạ tầng dùng chung

Hạ tầng GPU và dịch vụ RAG được đầu tư như **năng lực dùng chung**, không thuộc riêng sản phẩm Trợ lý ảo. Trên cùng hạ tầng đó có thể triển khai nhiều sản phẩm khác (dịch vụ chuyển văn bản thành giọng đọc, hiệu đính văn bản, trợ lý cho các nghiệp vụ khác).

Hồ sơ này chỉ mô tả **phần năng lực mà `core-service` khai thác**: hỏi đáp có ngữ cảnh, soạn thảo có trợ giúp, sinh văn bản phụ trợ, nạp và quản lý kho tri thức. Phần lõi mô hình (kiến trúc mạng nơ-ron, quá trình huấn luyện, tinh chỉnh) là phạm vi của hồ sơ thiết kế dịch vụ AI, không trình bày ở đây.

Cách tổ chức này cần được nêu rõ trong thuyết minh để:
- Thấy được hiệu quả đầu tư (một lần mua sắm hạ tầng, nhiều sản phẩm khai thác).
- Phân định trách nhiệm vận hành và phạm vi bàn giao rõ ràng giữa các gói sản phẩm.
