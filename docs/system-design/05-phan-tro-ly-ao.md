# Phần Trợ lý ảo

## A.1 Công nghệ áp dụng

### A.1.1 Kiến trúc tổng thể của năng lực trợ lý ảo

Trợ lý ảo không phải một mô hình đơn lẻ mà là **sự ghép nối ba lớp năng lực**:

```mermaid
flowchart LR
    subgraph L1["LỚP NGHIỆP VỤ — core-service"]
        direction TB
        N1["Định danh và phân quyền"]
        N2["Quản lý kho tri thức"]
        N3["Quản lý hội thoại và soạn thảo"]
        N4["Chính sách và kiểm toán"]
    end

    subgraph L2["LỚP ĐIỀU PHỐI AI — core-service"]
        direction TB
        O1["Dựng ngữ cảnh hội thoại"]
        O2["Tóm tắt luân chuyển"]
        O3["Làm sạch và cắt gọt kết quả"]
        O4["Điều tiết tải và đệm"]
    end

    subgraph L3["LỚP MÔ HÌNH — dịch vụ AI dùng chung"]
        direction TB
        M1["Truy xuất tăng cường (RAG)"]
        M2["Mô hình ngôn ngữ lớn (LLM)"]
        M3["Máy chủ suy luận GPU"]
        M4["Chỉ mục vector"]
    end

    L1 --> L2 --> L3
    L3 -.->|"kết quả"| L2
    L2 -.->|"kết quả đã làm sạch"| L1

    style L1 fill:#e8f5e9,stroke:#2e7d32
    style L2 fill:#fff3e0,stroke:#ef6c00
    style L3 fill:#e3f2fd,stroke:#1565c0
```

**Đọc sơ đồ:** `core-service` sở hữu **hai lớp dưới cùng của nghiệp vụ** (L1 và L2) và **uỷ thác lớp mô hình** (L3) cho hạ tầng AI dùng chung. Cách phân tầng này cho phép thay mô hình mà không mất nghiệp vụ, và bảo vệ dữ liệu nghiệp vụ khỏi việc bị đưa ra ngoài kiểm soát.

### A.1.2 Bảng công nghệ áp dụng ✅

| Lớp | Thành phần | Công nghệ / Phiên bản | Vai trò trong năng lực trợ lý ảo |
|---|---|---|---|
| **Nền tảng** | Ngôn ngữ | Java 25 (Temurin) | Ngôn ngữ thực thi; tận dụng Thread ảo cho tải I/O cao |
| | Khung ứng dụng | Spring Boot 4.0.6 | Khung tích hợp, cấu hình, bảo mật |
| | Kiến trúc | Maven đa mô-đun | Tách lõi nghiệp vụ / tiện ích dùng chung |
| **Giao tiếp** | HTTP bất đồng bộ | Spring WebFlux `WebClient` (Reactor) | Gọi dịch vụ AI, xử lý luồng phản hồi |
| | Truyền sự kiện | Server-Sent Events (SSE) | Đẩy từng đoạn kết quả về trình duyệt |
| | Xử lý JSON | Jackson | Trao đổi dữ liệu với dịch vụ AI |
| **Bảo mật** | Xác thực | OAuth2 Resource Server + Nimbus JOSE JWT 10.0.2 | Kiểm tra token, thu hồi tức thời |
| | Phân quyền | Spring Method Security + SpEL | Ma trận tài nguyên × hành động × phạm vi |
| | Xác thực ngoài | LDAP + OTP | Dùng chung tài khoản của tỉnh |
| **Dữ liệu** | Cơ sở dữ liệu | PostgreSQL 42.7.12 (driver) | Dữ liệu nghiệp vụ, kiểm toán, cấu hình |
| | Ánh xạ đối tượng | Spring Data JPA + Hibernate | Truy cập dữ liệu |
| | Di trú lược đồ | Flyway (core + PostgreSQL) | Quản lý phiên bản lược đồ, 36 bản |
| | Bộ nhớ đệm | Spring Data Redis + Lettuce | Đệm cấu hình, đệm gợi ý, semaphore |
| | Lưu trữ tệp | MinIO SDK 8.6.0 (S3-compatible) + OkHttp 4.12 | 3 kho tệp nguồn |
| **Chuyển đổi dữ liệu** | Ánh xạ DTO | MapStruct | Chuyển đổi giữa lớp API và lớp thực thể |
| | Giảm mã lặp | Lombok | Sinh mã truy cập, hàm dựng |
| **Tác vụ nền** | Lập lịch | Spring `@Scheduled` + bể luồng 5 | Tự động nạp, bảo trì, đối soát |
| | Tích hợp tệp | Spring Integration File 7.0.5 | Quét và luân chuyển tệp trong pipeline nạp |
| **Giám sát** | Chỉ số | Micrometer + Prometheus Registry | Số yêu cầu, độ trễ, tài nguyên |
| | Log tập trung | Loki4j Appender 1.5.1 | Gom log về Loki |
| **Tài liệu API** | Đặc tả | Springdoc OpenAPI 2.8.5 | Swagger UI tự sinh |
| | Định danh | UUID Creator 6.0.0 | Sinh mã định danh |
| **Đóng gói** | Container | Docker đa tầng, `eclipse-temurin:25-jre-alpine` | Triển khai chuẩn hoá, chạy non-root |

### A.1.3 Các kỹ thuật cốt lõi tạo nên năng lực trợ lý ảo

#### (1) Truy xuất tăng cường thế hệ (RAG)

Thay vì để mô hình "tự nhớ" kiến thức, hệ thống **truy xuất các đoạn tài liệu liên quan** từ kho tri thức riêng rồi đưa vào ngữ cảnh để mô hình trả lời trên cơ sở đó. Quy trình:

```
Câu hỏi → nhúng thành vector → tìm đoạn gần nhất trong chỉ mục
        → ghép đoạn tìm được vào ngữ cảnh → mô hình sinh câu trả lời có căn cứ
```

Ba lợi ích cần nêu trong thuyết minh:
- **Tri thức cập nhật được mà không huấn luyện lại**: bổ sung tài liệu là bổ sung chỉ mục; không cần tinh chỉnh mô hình.
- **Trả lời có căn cứ**: câu trả lời bám vào tài liệu của đơn vị, giảm hiện tượng mô hình "bịa".
- **Kiểm soát phạm vi dữ liệu**: chỉ tài liệu người dùng được phép xem mới được đưa vào ngữ cảnh.

#### (2) Tóm tắt luân chuyển (Rolling Summary)

Hội thoại dài vượt giới hạn ngữ cảnh của mô hình. Hệ thống lưu **bản tóm tắt phần hội thoại cũ** kèm **con trỏ checkpoint** chỉ tới tin nhắn cuối đã thực sự được đưa vào prompt.

Điểm kỹ thuật đáng nêu: khi ngân sách ký tự chỉ đủ đưa một phần hội thoại vào prompt, checkpoint **chỉ tiến tới tin nhắn cuối được đưa vào thật** — phần bị cắt sẽ được tóm tắt ở lần chạy sau. Nếu không làm vậy, thông tin giữa hai lần tóm tắt sẽ **bị mất vĩnh viễn**.

Kết quả: chi phí token **tuyến tính** theo độ dài hội thoại thay vì **bậc hai** như khi gửi toàn bộ lịch sử mỗi lượt.

#### (3) Làm sạch kết quả mô hình ngôn ngữ

Mô hình ngôn ngữ, nhất là mô hình có suy luận từng bước, thường trả kèm:
- Phần suy luận trong thẻ đặc biệt (`<thinking>`, `reasoning`).
- Nhãn dẫn như `Title:`, `Summary:`, `Câu trả lời:`.
- Câu dẫn kiểu "Dưới đây là…", "Tất nhiên rồi…".
- Dấu nháy bao quanh ngoặc kép.
- Đuôi bịa thêm sau nội dung chính.

Hệ thống có bộ làm sạch **áp dụng trước khi lưu cơ sở dữ liệu** (không chỉ trước khi trả giao diện) — nếu không, dữ liệu bẩn sẽ tích tụ trong cơ sở dữ liệu và tiếp tục được đưa vào prompt các lần sau, gây nhiễu dây chuyền.

#### (4) Cắt gọt theo ngân sách (Clamping)

Mỗi tác vụ sinh văn bản có ngân sách đầu vào và đầu ra riêng:

| Tác vụ | Ngân sách đầu vào | Ngân sách đầu ra |
|---|---|---|
| Sinh tiêu đề | 2.000 ký tự | ~15 từ (~105 ký tự), cắt tại ranh giới từ |
| Tóm tắt hội thoại | 12.000 ký tự | ~300 từ, cắt tại ranh giới từ |
| Mô tả nguồn | Cấu hình riêng | Cấu hình riêng |
| Gợi ý câu hỏi | Giới hạn độ dài tiền tố | Số gợi ý × độ dài mỗi gợi ý |

Cắt tại **ranh giới từ** thay vì cắt cứng theo ký tự để tránh cắt giữa từ, gây văn bản vô nghĩa.

#### (5) Nhiệt độ tất định cho tác vụ phụ trợ

Tác vụ chat dùng nhiệt độ cấu hình chung (mặc định 0,7 — đa dạng). Nhưng tác vụ phụ trợ (tiêu đề, tóm tắt, gợi ý, mô tả nguồn) **bắt buộc nhiệt độ 0,2** — vì các tác vụ này cần **kết quả ổn định, không sáng tạo**. Cùng một hội thoại phải cho cùng một tiêu đề; nếu không, tiêu đề sẽ "nhảy" mỗi lần làm mới.

#### (6) Điều tiết tải ba lớp cho tác vụ nhạy cảm độ trễ

Tác vụ gợi ý câu hỏi chạy khi người dùng đang gõ — không thể chờ lâu. Ba lớp bảo vệ:

```mermaid
flowchart LR
    IN["Yêu cầu gợi ý"] --> G1{"Lớp 1<br/>Độ dài tiền tố<br/>đủ ngưỡng?"}
    G1 -->|Không| EMPTY["Trả rỗng<br/>không gọi mô hình"]
    G1 -->|Có| G2{"Lớp 2<br/>Có trong đệm<br/>Redis?"}
    G2 -->|Có| HIT["Trả ngay<br/>không gọi mô hình"]
    G2 -->|Không| G3{"Lớp 3<br/>Còn suất<br/>đồng thời?"}
    G3 -->|Hết| EMPTY
    G3 -->|Còn| CALL["Gọi mô hình<br/>thời gian chờ ngắn riêng"]
    CALL --> FILTER["Lọc khớp tiền tố · loại trùng"]
    FILTER --> CACHE["Ghi đệm 20 phút"]
    CACHE --> OUT["Trả gợi ý"]

    style EMPTY fill:#fff3e0,stroke:#ef6c00
    style HIT fill:#e8f5e9,stroke:#2e7d32
```

**Nguyên tắc vàng:** tác vụ này **không bao giờ** trả lỗi 5xx. Toàn bộ xử lý nằm trong khối bắt lỗi bao trùm (kể cả Redis và đọc cấu hình, không chỉ lời gọi mô hình). Redis sập chỉ mất phần tăng tốc, gợi ý vẫn sinh bình thường.

#### (7) Luồng phản hồi theo đoạn (Streaming)

Không chờ mô hình sinh xong toàn bộ câu trả lời rồi mới trả về — mà **chuyển tiếp từng đoạn** ngay khi mô hình sinh ra. Hiệu quả về trải nghiệm: người dùng thấy chữ xuất hiện sau ~1 giây thay vì chờ 20–30 giây.

Về kỹ thuật, hệ thống dùng `Flux<String>` (Reactor) để nhận luồng và chuyển tiếp; thời gian chờ phiên đặt 30 phút, giao diện chủ động mở lại kết nối khi hết.

#### (8) Phân biệt thời gian chờ theo loại tác vụ

Một điểm dễ làm sai: dùng chung một thời gian chờ cho mọi lời gọi AI. Hệ thống phân biệt:

| Loại tác vụ | Thời gian chờ | Lý do |
|---|---:|---|
| Hỏi đáp / soạn thảo | 360 giây | Câu trả lời dài cần thời gian sinh |
| Gợi ý câu hỏi | 15 giây (cấu hình được) | Người dùng đang gõ, không thể chờ |
| Mô tả nguồn | 360 giây (mặc định) | Tác vụ nền |
| Xuất bản Word | 360 giây (mặc định) | Kết xuất tệp có thể lâu |

#### (9) Kiến trúc Prompt tập trung và có thể chỉnh nóng

Toàn bộ câu lệnh hệ thống (system prompt) tập trung tại **một lớp hằng số**, không rải rác trong mã nghiệp vụ. Các tham số điều chỉnh (mô hình, nhiệt độ, ngân sách ký tự, số từ tóm tắt, số gợi ý, thời gian chờ) lưu trong **cấu hình hệ thống**.

Lợi ích: điều chỉnh chất lượng trả lời **không cần triển khai lại**; có thể A/B thử nghiệm bằng cách đổi cấu hình.

#### (10) Chống nhân đôi chỉ mục vector

Trước khi nạp lại một tệp (retry, redo, hoặc tự động nạp), hệ thống gọi **xoá vector cũ** ở chế độ best-effort. Lý do: cơ sở dữ liệu có thể ghi "thất bại" trong khi vector store đã có chỉ mục hoàn chỉnh (webhook thất lạc). Nạp lại không xoá trước sẽ tạo **hai bộ chỉ mục cho cùng một tài liệu**, làm câu trả lời bị trùng lặp và sai lệch trọng số.

### A.1.4 Các chỉ số chất lượng cần theo dõi

| Nhóm | Chỉ số | Cách đo |
|---|---|---|
| **Chất lượng trả lời** | Tỉ lệ đánh giá thích / không thích | Bảng lịch sử phản hồi |
| | Số lượt sửa đánh giá (dấu hiệu người dùng do dự) | Lịch sử phản hồi |
| **Hiệu quả truy xuất** | Tỉ lệ nguồn nạp thành công | Bảng trạng thái nạp |
| | Số tài liệu phải retry / chuyển vùng lỗi | Bộ đếm retry |
| **Hiệu năng** | Độ trễ phân vị 90/95 của luồng hỏi đáp | Prometheus |
| | Tỉ lệ trúng đệm gợi ý câu hỏi | Chỉ số Redis |
| | Số yêu cầu bị từ chối do hết suất đồng thời | Chỉ số nội bộ |
| **Chi phí** | Số token đầu vào / đầu ra theo tác vụ | Log lời gọi mô hình |
| | Tỉ lệ tác vụ phụ trợ phải gọi mô hình (không trúng đệm) | Chỉ số Redis |

---

## A.2 Bộ dữ liệu tạo lập và huấn luyện trợ lý ảo

### A.2.1 Nguyên tắc quan trọng cần nêu rõ trong thuyết minh

> **Trợ lý ảo của hệ thống KHÔNG được huấn luyện lại (fine-tune) trên dữ liệu nghiệp vụ.** Năng lực trả lời đến từ **mô hình ngôn ngữ nền** (được huấn luyện trước trên kho ngữ liệu lớn, có sẵn trên hạ tầng GPU dùng chung) kết hợp **cơ chế truy xuất tăng cường** trên kho tri thức riêng.

Cách tổ chức này có bốn lý do cần trình bày:

1. **Cập nhật tức thời**: bổ sung tài liệu mới là năng lực trả lời mới có ngay — không chờ một chu kỳ huấn luyện.
2. **Kiểm soát được nguồn gốc câu trả lời**: mọi câu trả lời đều dẫn về đoạn tài liệu cụ thể, kiểm chứng được.
3. **Không rò rỉ dữ liệu**: dữ liệu nghiệp vụ không bị "nướng" vào trọng số mô hình (không thể thu hồi); chỉ tồn tại trong chỉ mục vector có kiểm soát truy cập và xoá được.
4. **Tuân thủ quy định dữ liệu**: khi một tài liệu bị thu hồi hoặc hết hiệu lực, chỉ cần xoá khỏi chỉ mục — không cần huấn luyện lại.

**Do đó, thuật ngữ chính xác là "bộ dữ liệu tri thức" (knowledge corpus) phục vụ truy xuất, không phải "bộ dữ liệu huấn luyện".** Hồ sơ dưới đây phân biệt rõ hai loại.

### A.2.2 Bộ dữ liệu tri thức (phục vụ truy xuất tăng cường)

Đây là **tài sản dữ liệu chính** tạo nên năng lực trợ lý ảo. Được quản lý bởi phân hệ Kho tri thức (P3).

#### Phân loại theo nguồn

| Nhóm | Mô tả | Cơ chế đưa vào | Định dạng hỗ trợ ✅ |
|---|---|---|---|
| **Văn bản chỉ đạo, nghị quyết** | Nghị quyết, chỉ thị, kết luận, quy định của cấp uỷ các cấp | Tải lên thủ công hoặc tự động nạp từ thư mục | PDF, DOCX, TXT, HTML, MD |
| **Tài liệu chuyên môn** | Giáo trình, sách tham khảo, tài liệu tập huấn, hướng dẫn nghiệp vụ | Tải lên thủ công | PDF, DOCX |
| **Văn bản pháp luật** | Luật, nghị định, thông tư, quyết định | Tải lên thủ công / tự động | PDF, DOCX |
| **Dữ liệu nghiệp vụ có cấu trúc** | Bảng biểu, danh mục, số liệu tổng hợp chuyển thành văn bản | Tải lên | CSV, DOCX, TXT |
| **Tài liệu nội bộ đơn vị** | Quy chế, quy trình, biểu mẫu của từng đơn vị | Tải lên, gắn phạm vi **đơn vị** | PDF, DOCX, TXT |
| **Tài liệu cá nhân** | Tài liệu riêng của từng cán bộ | Tải lên, gắn phạm vi **cá nhân** | Tất cả định dạng hỗ trợ |
| **Tài liệu dùng chung toàn hệ thống** | Kho tri thức chung cho mọi người dùng | Hệ thống tự nạp hoặc quản trị viên nạp | Tất cả định dạng hỗ trợ |

#### Phân loại theo phạm vi truy cập ✅

| Phạm vi | Ý nghĩa | Đối tượng được truy xuất |
|---|---|---|
| `PERSONAL` | Dữ liệu cá nhân | Chỉ chủ sở hữu |
| `LOCAL` | Dữ liệu đơn vị | Mọi người dùng thuộc đơn vị đó |
| `GLOBAL` | Dữ liệu toàn hệ thống | Mọi người dùng đã đăng nhập |

**Đây là cơ chế bảo vệ dữ liệu quan trọng nhất trong lớp AI**: phạm vi truy cập được gắn ở mức từng tài liệu, và **chỉ tài liệu trong phạm vi người dùng được phép** mới được đưa vào danh sách tệp gửi cho dịch vụ RAG. Một cán bộ không thể "hỏi" để lấy nội dung tài liệu của đơn vị khác.

#### Quy mô và cấu trúc dữ liệu

| Chiều | Mô tả |
|---|---|
| **Cấu trúc lưu trữ** | Cây thư mục nhiều cấp (thư mục cha – con), mỗi mục có tên, loại nội dung, dung lượng, đường dẫn trong kho đối tượng |
| **Đơn vị lưu trữ vật lý** | Tệp gốc trong MinIO (3 kho: Topic, Notebook, Draft); nội dung trích xuất lưu trong cơ sở dữ liệu; chỉ mục vector trong vector store |
| **Metadata mỗi tài liệu** | Mã, tên hiển thị, loại nguồn, dung lượng, loại nội dung, phạm vi truy cập, nguồn gốc, chủ sở hữu, đơn vị, mã tác vụ nạp, trạng thái nạp, các bộ đếm lỗi |
| **Mô tả tự sinh** | Mỗi nguồn của Notebook có **mô tả tổng hợp do mô hình sinh** (source guide) — giúp mô hình biết tài liệu nói về gì mà không phải đọc toàn văn |
| **Trạng thái xử lý** | 7 trạng thái nạp + 3 trạng thái xoá + 3 trạng thái mô tả nguồn |

#### Quy trình chuẩn bị dữ liệu (data preparation pipeline)

```mermaid
flowchart TB
    S1["Thu thập<br/>tệp gốc từ các nguồn"] --> S2["Kiểm duyệt<br/>loại tệp · dung lượng · số lượng"]
    S2 --> S3["Số hoá và lưu trữ<br/>tệp gốc vào kho đối tượng"]
    S3 --> S4["Trích xuất văn bản<br/>bỏ định dạng trình bày"]
    S4 --> S5["Chuẩn hoá<br/>tiếng Việt · mã hoá ký tự"]
    S5 --> S6["Chia nhỏ<br/>theo ngữ nghĩa · theo cấu trúc"]
    S6 --> S7["Nhúng vector<br/>chuyển đoạn thành vector số"]
    S7 --> S8["Ghi chỉ mục<br/>kèm metadata phạm vi"]
    S8 --> S9["Đánh dấu hoàn tất<br/>báo sự kiện về giao diện"]

    S4 -.->|"lỗi"| E1["Đánh dấu thất bại<br/>ghi thông điệp lỗi"]
    S7 -.->|"lỗi"| E1
    E1 -.->|"thử lại"| S3

    style S8 fill:#e8f5e9,stroke:#2e7d32
    style E1 fill:#ffebee,stroke:#c62828
```

**Điểm kiểm soát chất lượng ở từng bước:**

| Bước | Kiểm soát |
|---|---|
| Kiểm duyệt | Bốn rào chắn: số tệp, dung lượng mỗi tệp, loại tệp, tổng số nguồn mỗi Notebook — tất cả cấu hình được |
| Trích xuất | Tệp trích xuất rỗng bị coi là lỗi (không nạp chỉ mục rỗng) |
| Chia nhỏ | Chia theo cấu trúc tài liệu (chương, mục, đoạn) để đoạn giữ được ngữ nghĩa trọn vẹn |
| Nhúng vector | Lỗi nhúng vector đếm vào ngân sách thử; vượt ngưỡng mới đánh dấu thất bại |
| Ghi chỉ mục | Chống nhân đôi bằng cách xoá vector cũ trước khi nạp lại |

### A.2.3 Bộ dữ liệu hội thoại (phục vụ cải tiến chất lượng)

Đây là **tài sản dữ liệu thứ hai**, hình thành trong quá trình vận hành.

| Nhóm dữ liệu | Nội dung | Mục đích sử dụng |
|---|---|---|
| **Lịch sử hội thoại** | Câu hỏi và câu trả lời, kèm thời điểm, người hỏi, chủ đề | Phân tích nhu cầu thực tế; phát hiện chủ đề thiếu tài liệu |
| **Đánh giá chất lượng** | Đánh giá thích / không thích trên từng câu trả lời | Đo chất lượng theo thời gian; xác định tài liệu gây trả lời kém |
| **Lịch sử thay đổi đánh giá** | Giá trị đánh giá trước và sau mỗi lần thay đổi | Phân biệt "đánh giá ổn định" và "đánh giá do dự" |
| **Bản tóm tắt luân chuyển** | Bản tóm tắt cô đọng của từng hội thoại | Đánh giá khả năng giữ ngữ cảnh; tái sử dụng làm dữ liệu huấn luyện nếu sau này cần |
| **Câu hỏi gợi ý được chấp nhận** | Câu hỏi gợi ý mà người dùng bấm chọn | Tối ưu mẫu câu hỏi; xác định chủ đề quan tâm |
| **Nội dung soạn thảo** | Yêu cầu soạn thảo, yêu cầu chỉnh sửa, nội dung đã sinh qua các phiên bản | Đánh giá chất lượng soạn thảo; phân tích quy trình chỉnh sửa |

**Lưu ý quan trọng về quyền riêng tư**: dữ liệu hội thoại là dữ liệu nghiệp vụ có thể chứa thông tin nội bộ. Việc sử dụng cho mục đích cải tiến phải tuân thủ quy định của đơn vị; hồ sơ này chỉ nêu **khả năng kỹ thuật**, không khẳng định đã sử dụng cho huấn luyện.

### A.2.4 Bộ dữ liệu cấu hình và chỉ dẫn (phục vụ điều khiển hành vi)

Đây là **tài sản dữ liệu thứ ba** — nhỏ về dung lượng nhưng quyết định lớn tới chất lượng.

| Nhóm | Nội dung | Vị trí |
|---|---|---|
| **Prompt mẫu** | Bộ câu lệnh mẫu cho hội thoại và soạn thảo, chia phạm vi hệ thống / cá nhân | Bảng `prompt_templates` |
| **Prompt hệ thống** | Câu lệnh điều khiển mô hình cho từng tác vụ (sinh tiêu đề, tóm tắt, gợi ý câu hỏi, mô tả nguồn) | Lớp hằng số `AiPromptTemplates` |
| **Chỉ dẫn riêng của Notebook** | Chỉ dẫn điều hướng phong cách trả lời của từng Notebook | Trường `instruction` của Notebook |
| **Chỉ dẫn sinh mô tả nguồn** | Câu lệnh và ngân sách cho việc sinh mô tả tài liệu | Cấu hình `ai.sourceGuide.generationInstruction` |
| **Cấu hình AI** | Mô hình, nhiệt độ, số token tối đa, ngân sách ký tự, số từ tóm tắt, số gợi ý, thời gian chờ | Nhóm cấu hình `AI` trong bảng `system_settings` |

### A.2.5 Những gì KHÔNG cần chuẩn bị

Để tránh hiểu nhầm khi thẩm định, cần nêu rõ **không cần chuẩn bị**:

| Hạng mục | Lý do |
|---|---|
| Bộ dữ liệu gán nhãn (labeled dataset) | Không huấn luyện có giám sát |
| Bộ dữ liệu đánh giá tách rời (test set) | Chất lượng đo bằng đánh giá người dùng trực tiếp trên hệ thống |
| Hạ tầng huấn luyện (GPU training cluster) | Chỉ cần hạ tầng **suy luận** (inference) |
| Quy trình tinh chỉnh định kỳ (fine-tune cycle) | Năng lực cập nhật qua bổ sung tài liệu |
| Chuyên gia gán nhãn dữ liệu | Không có công đoạn gán nhãn |

### A.2.6 Lộ trình xây dựng kho tri thức (khuyến nghị)

| Giai đoạn | Nội dung | Sản phẩm bàn giao |
|---|---|---|
| **1. Khởi tạo** | Số hoá kho văn bản chỉ đạo, nghị quyết hiện hành; xây cấu trúc thư mục theo lĩnh vực | Kho tri thức nền, cấu trúc thư mục chuẩn |
| **2. Mở rộng** | Bổ sung tài liệu chuyên môn, văn bản pháp luật, dữ liệu nghiệp vụ có cấu trúc | Kho tri thức đủ phủ các lĩnh vực hỏi đáp |
| **3. Nội bộ hoá** | Từng đơn vị bổ sung tài liệu riêng, gắn phạm vi **đơn vị** | Kho tri thức phân tầng theo đơn vị |
| **4. Vận hành** | Thiết lập quy trình cập nhật (ai nạp, khi nào, kiểm duyệt ra sao); bật tự động nạp từ thư mục | Quy trình vận hành kho tri thức |
| **5. Cải tiến** | Phân tích dữ liệu hội thoại để xác định chủ đề thiếu tài liệu; bổ sung theo nhu cầu thực tế | Báo cáo cải tiến định kỳ |

### A.2.7 Rủi ro dữ liệu và biện pháp kiểm soát

| Rủi ro | Biểu hiện | Biện pháp đã có |
|---|---|---|
| **Tài liệu lỗi thời** | Trả lời theo văn bản đã hết hiệu lực | Xoá khỏi chỉ mục khi hết hiệu lực; ghi metadata ngày ban hành |
| **Tài liệu trùng lặp** | Cùng nội dung nạp nhiều lần do retry | Chống nhân đôi chỉ mục: xoá vector cũ trước khi nạp lại; tái sử dụng bản ghi thất bại cũ |
| **Rò rỉ dữ liệu giữa đơn vị** | Người dùng đơn vị A hỏi được nội dung đơn vị B | Phạm vi truy cập gắn ở mức tài liệu; chỉ tài liệu trong phạm vi được đưa vào ngữ cảnh |
| **Tài liệu kém chất lượng** | Tệp scan mờ, trích xuất ra văn bản rối | Bước trích xuất phát hiện rỗng/lỗi; đánh dấu thất bại thay vì nạp rác |
| **Nhiễu do kết quả mô hình bẩn** | Tiêu đề, tóm tắt lẫn phần suy luận | Bộ làm sạch áp dụng **trước khi lưu**, không chỉ trước khi trả giao diện |
| **Mất dữ liệu hội thoại** | Xoá nhầm làm mất lịch sử | Bảng nối tin nhắn **không** đặt xoá dây chuyền, buộc xoá con tường minh |

---

# Phụ lục B — Bảng đối chiếu thuật ngữ

| Thuật ngữ kỹ thuật | Cách gọi trong hồ sơ | Giải thích |
|---|---|---|
| RAG (Retrieval-Augmented Generation) | Truy xuất tăng cường | Tìm tài liệu liên quan rồi để mô hình trả lời trên cơ sở đó |
| LLM (Large Language Model) | Mô hình ngôn ngữ lớn | Mô hình nền được huấn luyện trước trên kho ngữ liệu lớn |
| Embedding | Nhúng vector | Chuyển đoạn văn bản thành dãy số để so sánh ngữ nghĩa |
| Vector store | Chỉ mục ngữ nghĩa | Kho lưu vector để tìm kiếm theo nghĩa thay vì theo từ khoá |
| Chunking | Chia nhỏ | Cắt tài liệu dài thành đoạn vừa cho ngữ cảnh mô hình |
| Rolling summary | Tóm tắt luân chuyển | Bản tóm tắt phần hội thoại cũ, cập nhật dần |
| SSE (Server-Sent Events) | Kênh sự kiện một chiều | Cơ chế đẩy dữ liệu từ máy chủ về trình duyệt |
| Streaming | Phản hồi theo đoạn | Trả dần kết quả thay vì chờ toàn bộ |
| Semaphore | Giới hạn suất đồng thời | Cơ chế chặn số yêu cầu chạy song song vượt ngưỡng |
| Cache hit ratio | Tỉ lệ trúng đệm | Phần trăm yêu cầu được phục vụ từ bộ nhớ đệm |
| Best-effort | Nỗ lực tối đa, không chặn | Thử thực hiện; lỗi thì ghi log, không làm hỏng luồng chính |
| Temperature | Nhiệt độ sinh | Tham số điều chỉnh độ "sáng tạo" của mô hình (0 = tất định) |
| Prompt | Câu lệnh | Văn bản hướng dẫn mô hình thực hiện tác vụ |
| Fine-tune | Tinh chỉnh | Huấn luyện tiếp mô hình trên dữ liệu chuyên ngành (hệ thống **không** dùng) |
