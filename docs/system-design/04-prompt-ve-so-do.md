# Prompt vẽ sơ đồ (dùng cho công cụ AI vẽ hình hoặc hoạ sĩ)

> Hướng dẫn: mỗi mục dưới đây là một prompt độc lập, copy nguyên khối trong dấu ba dấu huyền (```` ``` ````) và dán vào công cụ vẽ (hoặc gửi hoạ sĩ). Prompt được viết theo cấu trúc: bố cục → các khối → đường nối → quy ước màu → yêu cầu kỹ thuật.

---

## Prompt 1 — Sơ đồ kiến trúc tổng thể (mục 3.1, dùng để in khổ A3 ngang)

```
Vẽ sơ đồ kiến trúc tổng thể hệ thống Trợ lý ảo AI theo bố cục 5 tầng xếp chồng từ trên xuống, khổ A3 ngang, phong cách sơ đồ kỹ thuật chuyên nghiệp, nền trắng, viền khối nét mảnh, chữ tiếng Việt có dấu, font sans-serif rõ ràng.

TẦNG 1 — TẦNG TRÌNH BÀY (dải màu xanh dương nhạt, đặt trên cùng):
Ba khối hình chữ nhật bo góc, xếp ngang:
- Khối "Cổng người dùng" — ghi chú nhỏ bên dưới: "Next.js/React · Hỏi đáp · Soạn thảo · Kho tài liệu"
- Khối "Cổng quản trị" — ghi chú: "Next.js/React · Phân quyền · Cấu hình · Báo cáo"
- Khối "Trang xem công khai" — ghi chú: "Qua liên kết chia sẻ · không cần tài khoản"

TẦNG 2 — TẦNG BẢO VỆ VÀ ĐIỀU PHỐI (dải màu hồng nhạt):
Ba khối nối tiếp nhau bằng mũi tên, xếp ngang:
- "Tường lửa (Firewall)"
- "WAF — Bảo vệ ứng dụng web" — ghi chú: "Kết thúc TLS"
- "Cân bằng tải / Reverse Proxy" — ghi chú: "Định tuyến theo tiền tố /api/v1"

TẦNG 3 — TẦNG ỨNG DỤNG (dải màu xanh lá nhạt):
Hai nhóm:
- Nhóm lớn bên trái, khung nét đứt bao quanh, nhãn "Phạm vi hệ thống": chứa MỘT khối lớn tô xanh đậm chữ trắng "NGNAI Core Service (Spring Boot 4 · Java 25)" với ba khối con bên trong ghi "Lớp tiếp nhận API", "Lớp nghiệp vụ", "Lớp truy cập dữ liệu", nối tiếp nhau bằng mũi tên dọc.
- Bên phải, ba khối riêng biệt: "Dịch vụ RAG", "Dịch vụ Ingestion", "Dịch vụ OTP/LDAP"

TẦNG 4 — TẦNG DỮ LIỆU (dải màu cam nhạt):
Bốn khối hình trụ (cylinder), xếp ngang:
- "PostgreSQL (dữ liệu nghiệp vụ · 25 bảng)"
- "Redis (đệm · giới hạn đồng thời)"
- "MinIO (3 kho tệp nguồn)"
- "Vector Store (chỉ mục ngữ nghĩa)"

TẦNG 5 — DỊCH VỤ DÙNG CHUNG (dải màu tím nhạt, đặt dưới cùng, khung nét đứt để thể hiện không thuộc riêng hệ thống):
Hai khối, xếp ngang:
- "Máy chủ AI GPU (dùng chung)" — biểu tượng GPU
- "Prometheus · Grafana · Loki · Alertmanager" — biểu tượng biểu đồ

ĐƯỜNG NỐI:
- Từ tầng 1 xuống tầng 2: mũi tên liền nét, nhãn "HTTPS"
- Từ tầng 2 xuống tầng 3: mũi tên liền nét
- Từ tầng 3 xuống tầng 4: mũi tên liền nét, nhãn nhỏ ghi giao thức
- Từ Core Service sang Dịch vụ RAG: mũi tên hai chiều nét đậm, nhãn "HTTPS · luồng sự kiện"
- Từ Core Service sang Dịch vụ Ingestion: mũi tên hai chiều nét đậm, nhãn "HTTPS · webhook"
- Từ Dịch vụ RAG sang Máy chủ AI GPU: mũi tên một chiều nét đậm
- Từ Dịch vụ RAG và Ingestion sang Vector Store: mũi tên liền nét
- Từ ba dịch vụ ứng dụng sang bộ giám sát: mũi tên nét đứt mảnh, nhãn "chỉ số vận hành"
- Đường nét đứt mảnh từ tầng 2 bao quanh toàn bộ phía trên, nhãn "Vùng biên bảo vệ"

QUY ƯỚC MÀU: mỗi tầng một màu nhạt riêng như mô tả, chữ đen đậm, khối quan trọng (NGNAI Core Service) tô đậm màu xanh đậm với chữ trắng để làm điểm nhấn.

YÊU CẦU KỸ THUẬT: kích thước chữ tối thiểu 10pt khi in A3, không dùng hiệu ứng đổ bóng hay gradient, các mũi tên phải rõ hướng và không cắt nhau, có chú giải màu ở góc dưới bên phải.
```

---

## Prompt 2 — Sơ đồ ngữ cảnh (mục 3.1.2)

```
Vẽ sơ đồ ngữ cảnh (context diagram) cho hệ thống Trợ lý ảo AI, khổ A3 ngang, phong cách sơ đồ kỹ thuật, nền trắng, chữ tiếng Việt có dấu.

BỐ CỤC: hệ thống ở trung tâm, tác nhân người dùng bên trái, hệ thống ngoài bên phải, xếp thành hai cột đối xứng.

TRUNG TÂM: một khối chữ nhật lớn, bo góc, tô màu xanh đậm, chữ trắng in đậm hai dòng:
"HỆ THỐNG TRỢ LÝ ẢO AI"
"NGNAI Core Service — Lớp trung gian nghiệp vụ"

CỘT TRÁI — TÁC NHÂN NGƯỜI DÙNG (ba biểu tượng người, mỗi biểu tượng kèm nhãn hai dòng):
- "Cán bộ / Người dùng nghiệp vụ" — "soạn thảo, hỏi đáp, tra cứu"
- "Quản trị viên hệ thống" — "phân quyền, cấu hình, giám sát"
- "Người xem công khai" — "qua liên kết chia sẻ"

CỘT PHẢI — HỆ THỐNG NGOÀI (bảy khối hình chữ nhật bo góc, viền vàng đậm, nền vàng rất nhạt, xếp thành ba nhóm có khung nét đứt):
Nhóm "Năng lực AI":
- "Dịch vụ RAG (truy xuất tăng cường + mô hình ngôn ngữ)"
- "Dịch vụ Ingestion (trích xuất · chia nhỏ · nhúng vector)"
Nhóm "Hạ tầng dữ liệu":
- "MinIO (lưu trữ tệp đối tượng)"
- "Máy chủ AI GPU (suy luận mô hình)"
Nhóm "Định danh và vận hành":
- "Dịch vụ OTP / LDAP (xác thực dùng chung)"
- "Bộ giám sát (Prometheus · Grafana · Loki)"
- "WAF / Cân bằng tải"

MŨI TÊN: mỗi đường nối có nhãn mô tả nghiệp vụ, ví dụ:
- Từ Cán bộ đến hệ thống: "đăng nhập, hỏi đáp, tải tài liệu"
- Từ hệ thống đến Cán bộ: "kết quả trả lời, trạng thái xử lý"
- Từ Quản trị viên đến hệ thống: "cấu hình, phân quyền"
- Từ Người xem công khai đến hệ thống: "xem nội dung qua token"
- Từ hệ thống đến Dịch vụ RAG: "hỏi đáp, sinh tiêu đề, tóm tắt, gợi ý, xuất Word" — mũi tên hai chiều
- Từ hệ thống đến Dịch vụ Ingestion: "nạp tài liệu, tra trạng thái, xoá vector" — hai chiều
- Từ hệ thống đến MinIO: "tải lên / tải xuống tệp nguồn" — hai chiều
- Từ hệ thống đến OTP/LDAP: "xác thực tài khoản, tra nhóm" — hai chiều
- Từ Dịch vụ RAG đến Máy chủ AI GPU: "suy luận mô hình" — một chiều
- Từ hệ thống đến Bộ giám sát: "chỉ số vận hành" — nét đứt mảnh
- Từ WAF đến hệ thống: "bảo vệ luồng truy cập" — nét đứt

ĐẶC BIỆT: vẽ một đường bao nét đứt mảnh bao quanh toàn bộ phía hệ thống ngoài với nhãn góc "Hệ thống và dịch vụ bên ngoài"; vẽ một đường nét đứt khác bao quanh khối hệ thống với nhãn "Ranh giới hệ thống". Vẽ thêm một mũi tên nét đứt từ khối hệ thống ra ngoài với nhãn "Người dùng KHÔNG truy cập trực tiếp dịch vụ AI" để làm nổi bật đặc điểm kiến trúc.

YÊU CẦU: khoảng trống giữa các khối đủ rộng, nhãn mũi tên đặt song song với đường nối và không chồng lấn, có chú giải ở góc dưới trái.
```

---

## Prompt 3 — Sơ đồ phân rã chức năng (mục 3.3.2)

```
Vẽ sơ đồ phân rã chức năng (functional decomposition) dạng cây ba cấp cho NGNAI Core Service, khổ A2 dọc hoặc A3 dọc, phong cách sơ đồ khối kỹ thuật, nền trắng.

CẤP GỐC (một khối duy nhất ở trên cùng, tô xanh đậm chữ trắng, hai dòng): "NGNAI CORE SERVICE" / "Lớp trung gian nghiệp vụ"

CẤP 1 — mười khối con xếp thành hai hàng, mỗi khối là một phân hệ:
Hàng trên:
- P1 "Định danh và Phân quyền"
- P2 "Hội thoại có trợ giúp AI"
- P3 "Kho tri thức và Nạp dữ liệu"
- P4 "Soạn thảo có trợ giúp AI"
- P5 "Ghi chú và Phản hồi"
Hàng dưới:
- P6 "Chia sẻ công khai"
- P7 "Thống kê và Báo cáo"
- P8 "Cấu hình và Giám sát"
- P9 "Kiểm toán"
- P10 "Hạ tầng kỹ thuật"

CẤP 2 — dưới mỗi phân hệ là các khối nhỏ hơn (không quá bảy khối mỗi nhánh), dùng chữ nhỏ hơn cấp 1:
P1: "Tài khoản cục bộ, LDAP, OTP" · "Cơ cấu đơn vị nhiều cấp" · "Vai trò và Ma trận quyền" · "Khoá tài khoản khi sai nhiều lần" · "Phiên JWT có thu hồi tức thời"
P2: "Topic — hội thoại theo chủ đề" · "Notebook — hội thoại theo tập tài liệu" · "Luồng trả lời SSE theo đoạn" · "Tóm tắt luân chuyển" · "Phản hồi thích/không thích" · "Sinh tiêu đề tự động" · "Gợi ý câu hỏi khi đang gõ"
P3: "Tải lên nhiều tệp" · "Rào chắn dung lượng, loại, số lượng" · "Lưu MinIO theo 3 kho" · "Nạp vector và theo dõi trạng thái" · "Tự động nạp từ thư mục" · "Retry, Redo, Xoá có dọn vector" · "Cây thư mục và phân quyền dữ liệu"
P4: "Tạo bản soạn thảo từ yêu cầu" · "Chỉnh sửa theo yêu cầu" · "Phiên bản và Khôi phục" · "Xuất bản ra tệp Word" · "Nguồn tham chiếu cho soạn thảo"
P5: "Ghi chú từ hội thoại" · "Hộp thư phản hồi hai chiều" · "Phản hồi riêng tư / công khai"
P6: "Liên kết chia sẻ có token" · "Mật khẩu và thời hạn" · "Thu hồi và đếm lượt xem"
P7: "Bảng điều khiển cá nhân" · "Bảng điều khiển toàn cầu" · "Báo cáo hoạt động, người dùng" · "Báo cáo dữ liệu, tổng hợp" · "Kết xuất CSV"
P8: "Cấu hình động theo nhóm" · "Cấu hình công khai cho giao diện" · "Sức khoẻ hệ thống" · "Chỉ số Prometheus, Log Loki" · "Prompt mẫu dùng chung"
P9: "Ghi nhật ký bất đồng bộ" · "19 loại hành động" · "Truy vấn và lọc nhật ký"
P10: "4 chuỗi lọc bảo mật" · "Đệm nhiều tầng" · "Tác vụ định kỳ bể luồng riêng" · "Kênh sự kiện thời gian thực" · "Làm sạch kết quả mô hình"

ĐƯỜNG NỐI: đường gấp khúc vuông góc (orthogonal), từ khối cha xuống khối con, không dùng đường chéo.

MÀU: cấp gốc xanh đậm chữ trắng, cấp 1 xanh dương nhạt, cấp 2 trắng viền xám. Tô nền nhạt khác nhau cho từng nhóm phân hệ để dễ phân biệt. ĐÁNH DẤU đặc biệt (ví dụ khung viền đậm màu cam) cho ba phân hệ lõi: P2, P3, P4 — đây là ba phân hệ tạo nên năng lực trợ lý ảo.

YÊU CẦU: phân cấp rõ ràng bằng kích thước chữ và độ đậm, các khối cùng cấp thẳng hàng, không có đường nối cắt nhau.
```

---

## Prompt 4 — Sơ đồ luồng hỏi đáp có ngữ cảnh (mục 3.3.5, luồng 1)

```
Vẽ sơ đồ tuần tự (sequence diagram) mô tả luồng "Hỏi đáp có ngữ cảnh", khổ A3 ngang, phong cách sơ đồ UML, nền trắng, chữ tiếng Việt có dấu.

SÁU ĐỐI TƯỢNG, xếp thành cột từ trái sang phải, mỗi cột có ô hình chữ nhật ở trên cùng và đường đời (lifeline) nét đứt chạy xuống:
1. "Người dùng" — biểu tượng người
2. "Cổng giao diện"
3. "Core Service" — tô xanh đậm chữ trắng (đối tượng trung tâm)
4. "PostgreSQL"
5. "Dịch vụ RAG"
6. "Máy chủ AI GPU"

CÁC BƯỚC THEO THỨ TỰ TỪ TRÊN XUỐNG (mũi tên liền nét cho gọi đồng bộ, mũi tên nét đứt cho phản hồi):
1. Người dùng → Cổng giao diện: "Nhập câu hỏi"
2. Cổng giao diện → Core Service: "POST /user/topics/{id}/messages (JWT)"
3. Core Service → chính nó: "Kiểm tra quyền sở hữu + quyền chức năng"
4. Core Service → PostgreSQL: "Lưu tin nhắn người dùng"
5. Core Service → PostgreSQL: "Đọc tóm tắt luân chuyển + 10 tin nhắn gần nhất"
6. Core Service → PostgreSQL: "Đọc danh sách tệp nguồn"
7. Core Service → Dịch vụ RAG: "Gửi yêu cầu hỏi đáp (kênh sự kiện)"
8. Dịch vụ RAG → Máy chủ AI GPU: "Suy luận mô hình"
9. Máy chủ AI GPU ⇠ Dịch vụ RAG: "Kết quả" (nét đứt)
10. Dịch vụ RAG ⇠ Core Service: "Luồng sự kiện theo đoạn" (nét đứt)
11. Core Service ⇠ Cổng giao diện: "Chuyển tiếp từng đoạn" (nét đứt)
12. Cổng giao diện ⇠ Người dùng: "Hiển thị dần câu trả lời" (nét đứt)

VẼ MỘT ĐƯỜNG PHÂN CÁCH NGANG có nhãn "Kết thúc luồng — xử lý hậu kỳ"

13. Core Service → chính nó: "Làm sạch kết quả mô hình (bỏ phần suy luận, nhãn, câu dẫn)"
14. Core Service → PostgreSQL: "Lưu tin nhắn trả lời hoàn chỉnh"
15. Core Service → Cổng giao diện: "Sự kiện hoàn tất"
16. VẼ KHUNG CHỮ NHẬT LỚN (fragment) bao bước 17–19, nhãn góc trái "Chạy nền — không chặn người dùng"
17. Core Service → Dịch vụ RAG: "Sinh tóm tắt hội thoại cập nhật"
18. Dịch vụ RAG ⇠ Core Service: "Tóm tắt mới" (nét đứt)
19. Core Service → PostgreSQL: "Cập nhật tóm tắt + con trỏ checkpoint"

GHI CHÚ BÊN PHẢI cột Core Service, đặt cạnh bước 5, nội dung: "Chỉ tiến con trỏ tới tin nhắn cuối THỰC SỰ được đưa vào prompt — phần bị cắt sẽ tóm tắt lần sau".

GHI CHÚ BÊN PHẢI cột Dịch vụ RAG, nội dung: "RAG sở hữu mô hình và chỉ mục vector — Core Service không truy cập trực tiếp".

YÊU CẦU: đánh số thứ tự cho từng mũi tên, nhãn mũi tên đặt phía trên đường, khung fragment nền xám rất nhạt, các bước 1–12 phải nằm ngoài khung fragment để thể hiện luồng đồng bộ.
```

---

## Prompt 5 — Sơ đồ triển khai vật lý (mục 3.4.2)

```
Vẽ sơ đồ triển khai (deployment diagram) hệ thống Trợ lý ảo AI, khổ A2 ngang, phong cách sơ đồ hạ tầng kỹ thuật chuyên nghiệp, nền trắng, chữ tiếng Việt có dấu.

BỐ CỤC: chia thành các khung vùng mạng (zone) xếp từ trái sang phải theo luồng lưu lượng, mỗi khung có viền màu đậm và nhãn tên vùng ở góc trên trái.

KHUNG 1 — "INTERNET" (góc trái trên cùng): biểu tượng đám mây lớn, màu xám.

KHUNG 2 — "VÙNG BIÊN — Edge" (viền đỏ đậm, nền hồng rất nhạt): ba khối thiết bị xếp nối tiếp từ trên xuống, mỗi khối có biểu tượng thiết bị mạng:
- "Tường lửa (Firewall)"
- "WAF — Bảo vệ ứng dụng web" — ghi chú: "Kết thúc TLS"
- "Cân bằng tải / Reverse Proxy" — ghi chú: "Định tuyến theo tiền tố /api/v1"

KHUNG 3 — "VÙNG ỨNG DỤNG — 192.168.30.0/24" (viền xanh lá đậm, nền xanh lá rất nhạt):
Bốn khối hình chữ nhật, xếp thành hai hàng:
- "Máy chủ Core Service" — ghi chú hai dòng: "Cổng 8080 · tiền tố /api/v1" / "Container · JRE 25 · chạy non-root"
- "Prometheus" — ghi chú: "Cổng 9090"
- "Grafana" — ghi chú: "Cổng 3000"
- "Loki" — ghi chú: "Cổng 3100"
- "Alertmanager" — ghi chú: "Cổng 9093"

KHUNG 4 — "VÙNG DỮ LIỆU" (viền cam đậm, nền cam rất nhạt):
Ba khối hình trụ:
- "PostgreSQL" — ghi chú: "192.168.30.72:5432 · core_service_3"
- "Redis" — ghi chú: "192.168.30.71:6379"
- "MinIO" — ghi chú ba dòng: "192.168.30.71:9000" / "knowledgetopics · notebookllm" / "knowledgedrafts"

KHUNG 5 — "VÙNG AI VÀ XỬ LÝ — 192.168.30.0/24" (viền xanh dương đậm, nền xanh dương rất nhạt):
Bốn khối:
- "Dịch vụ RAG" — ghi chú: "192.168.30.75:8002 · thời gian chờ 360 giây · kênh sự kiện"
- "Dịch vụ Ingestion" — ghi chú: "192.168.30.73:8000 · thời gian chờ 180 giây · webhook"
- "Vector Store" — hình trụ, ghi chú: "chỉ mục ngữ nghĩa"
- "Máy chủ AI GPU" — biểu tượng GPU, ghi chú: "hạ tầng dùng chung"

KHUNG 6 — "VÙNG BẢO MẬT — 192.168.200.0/24" (viền tím đậm, nền tím rất nhạt):
- "Cổng OTP / LDAP" — ghi chú: "192.168.200.42:16500"

ĐƯỜNG NỐI (mũi tên liền nét, nhãn đặt trên đường):
- Internet → Tường lửa
- Tường lửa → WAF → Cân bằng tải (nối tiếp)
- Cân bằng tải → Core Service, nhãn "tiền tố /api/v1"
- Core Service → PostgreSQL, nhãn "JDBC"
- Core Service → Redis, nhãn "đệm"
- Core Service → MinIO, nhãn "S3 API"
- Core Service ↔ Dịch vụ RAG, mũi tên hai chiều, nhãn "HTTPS · kênh sự kiện"
- Core Service ↔ Dịch vụ Ingestion, mũi tên hai chiều, nhãn "HTTPS · webhook"
- Core Service ↔ Cổng OTP/LDAP, mũi tên hai chiều, nhãn "HTTPS · khoá API"
- Dịch vụ RAG → Vector Store, nhãn "truy vấn"
- Dịch vụ Ingestion → Vector Store, nhãn "ghi chỉ mục"
- Dịch vụ RAG → Máy chủ AI GPU, nhãn "suy luận"
- Prometheus → Core Service, mũi tên nét đứt mảnh, nhãn "scrape /actuator/prometheus"
- Loki ⇠ Core Service, mũi tên nét đứt mảnh, nhãn "push log"
- Prometheus → Alertmanager, mũi tên nét đứt mảnh
- Grafana → Prometheus và Grafana → Loki, mũi tên nét đứt mảnh

ĐẶC BIỆT: vẽ một khung nét đứt lớn bao quanh Khung 3 và Khung 4, nhãn "Vùng kiểm soát nội bộ". Vẽ biểu tượng ổ khoá ở Khung 2 và Khung 6 để thể hiện đây là vùng bảo mật cao.

YÊU CẦU: mỗi khối ghi rõ địa chỉ và cổng, các đường nối không cắt nhau, có chú giải ký hiệu (khối chữ nhật = máy chủ, khối trụ = kho dữ liệu, mũi tên nét đứt = luồng giám sát) ở góc dưới phải, kích thước chữ tối thiểu 9pt khi in A2.
```

---

## Prompt 6 — Sơ đồ chuỗi xác thực theo vùng (mục 3.4.5)

```
Vẽ sơ đồ luồng quyết định (flowchart) mô tả "Chuỗi xác thực tầng API theo vùng", khổ A3 ngang, phong cách sơ đồ kỹ thuật, nền trắng, chữ tiếng Việt có dấu.

BỐ CỤC: từ trái sang phải, chia thành hai phần: phần quyết định (trái, 40% chiều rộng) và phần xử lý sau xác thực (phải, 60% chiều rộng).

PHẦN TRÁI — CÂY QUYẾT ĐỊNH:
- Khối bắt đầu (hình thoi, góc trái trên cùng): "Yêu cầu vào"
- Từ khối bắt đầu, bốn nhánh toả ra, mỗi nhánh tới một khối chữ nhật bo góc:
  + Nhánh 1, nhãn "/public/**": khối "Chuỗi lọc 0 — Mở ở tầng khung + lọc xác thực token chia sẻ" (nền xám nhạt)
  + Nhánh 2, nhãn "/actuator/**": khối "Chuỗi lọc 1 — Health/Info mở, còn lại xác thực cơ bản" (nền xám nhạt)
  + Nhánh 3, nhãn "/auth/**": khối "Chuỗi lọc 2 — Đăng nhập mở, chọn đơn vị yêu cầu JWT" (nền xanh dương nhạt)
  + Nhánh 4, nhãn "/user/** /admin/** /category/**": khối "Chuỗi lọc 3 — Bắt buộc JWT" (nền xanh lá đậm, chữ trắng) — nhánh chính, vẽ nét đậm hơn

PHẦN PHẢI — XỬ LÝ SAU XÁC THỰC:
Từ khối "Chuỗi lọc 3", mũi tên đi tiếp sang ba khối nối tiếp nhau theo chiều ngang:
- Khối "Giải mã JWT tuỳ biến" — ghi chú hai dòng: "Gọi dịch vụ xác thực nội bộ" / "để kiểm tra hiệu lực" (nền cam nhạt)
- Khối "Kiểm tra quyền chi tiết" — ghi chú hai dòng: "Ma trận tài nguyên × hành động" / "× phạm vi (cá nhân / đơn vị / toàn hệ thống)" (nền hồng nhạt)
- Khối "Phương thức nghiệp vụ" (nền xanh lá nhạt)

Từ ba khối nhánh 1, 2, 3, vẽ mũi tên nét đứt mảnh hội tụ về khối "Phương thức nghiệp vụ" (nhánh 2 hội tụ về khối riêng "Endpoint quản trị").

GHI CHÚ: đặt một khung ghi chú bên dưới, nội dung: "Hai điểm khác biệt cần nêu: (1) Mỗi nhóm đường dẫn có chuỗi lọc riêng — nguyên tắc đặc quyền tối thiểu. (2) Kiểm tra token gọi lại dịch vụ xác thực nội bộ mỗi lần — cho phép thu hồi token tức thời."

MÀU VÀ KÝ HIỆU: khối quyết định hình thoi màu vàng nhạt; khối xử lý hình chữ nhật bo góc; nhánh chính (Chuỗi lọc 3) dùng nét đậm và khối tô đậm hơn các nhánh khác; mũi tên nét đứt cho luồng phụ.

YÊU CẦU: nhãn trên mỗi mũi tên rõ ràng, không chồng lấn; bố cục cân đối; có chú giải màu ở góc dưới trái.
```

---

## Prompt 7 — Sơ đồ vòng đời trạng thái nạp dữ liệu (mục 3.3.3, P3)

```
Vẽ sơ đồ chuyển trạng thái (state machine diagram) mô tả "Vòng đời trạng thái nạp tài liệu", khổ A3 ngang, phong cách sơ đồ UML, nền trắng, chữ tiếng Việt có dấu.

BỐ CỤC: hai hàng. Hàng trên là vòng đời nạp (7 trạng thái xếp ngang), hàng dưới là vòng đời xoá (3 trạng thái xếp ngang), ngăn cách bằng đường nét đứt có nhãn "Vòng đời xoá — bất đồng bộ có hàng đợi".

HÀNG TRÊN — VÒNG ĐỜI NẠP (từ trái sang phải):
Bảy khối hình chữ nhật bo góc, nối tiếp nhau bằng mũi tên:
1. "CREATED" / "Mới tạo" (nền xám nhạt)
2. "EXTRACTING" / "Đang trích xuất" (nền vàng nhạt)
3. "CHUNKING" / "Đang chia nhỏ" (nền vàng nhạt)
4. "EMBEDDING" / "Đang nhúng vector" (nền vàng nhạt)
5. "STORING" / "Đang lưu trữ" (nền vàng nhạt)
6. "COMPLETED" / "Hoàn thành" (nền xanh lá đậm, chữ trắng, có dấu tích)
7. "FAILED" / "Thất bại" (nền đỏ đậm, chữ trắng, có dấu X)

Từ mỗi trạng thái 2, 3, 4, 5 vẽ một mũi tên nét đứt đỏ đi xuống khối "FAILED" (đặt bên dưới, căn giữa) với nhãn "lỗi".

Từ "FAILED", vẽ một mũi tên nét đứt màu xanh quay ngược về "CREATED", nhãn "thử lại (tối đa 3 lần)".

Đặt một khung ghi chú bên phải khối FAILED, nội dung: "Ba đường dẫn tới FAILED: (a) lỗi vĩnh viễn — tác vụ không tồn tại trên dịch vụ nạp; (b) lỗi tạm thời liên tiếp vượt ngưỡng 5; (c) tác vụ kẹt quá 180 phút ở trạng thái trung gian."

HÀNG DƯỚI — VÒNG ĐỜI XOÁ:
Ba khối xếp ngang:
1. "ACTIVE" / "Đang hoạt động" (nền xanh lá nhạt)
2. "PENDING_DELETE" / "Chờ xoá" (nền vàng nhạt)
3. Hai khối kết thúc: "ĐÃ XOÁ" (nền xám, mũi tên liền từ PENDING_DELETE) và "DELETE_FAILED" / "Xoá thất bại" (nền đỏ nhạt)

Từ "DELETE_FAILED" vẽ mũi tên nét đứt quay về "PENDING_DELETE", nhãn "bộ lập lịch thử lại (tối đa 5 lần)".

GHI CHÚ CHUNG đặt ở góc dưới: "Nguyên tắc: mọi chuyển trạng thái đều phát sự kiện về giao diện để người dùng thấy tiến trình — không phải tự làm mới trang."

MÀU: trạng thái trung gian màu vàng nhạt; trạng thái kết thúc tốt màu xanh lá đậm chữ trắng; trạng thái lỗi màu đỏ đậm chữ trắng; mũi tên chuyển tiếp bình thường nét liền đen; mũi tên lỗi nét đứt đỏ; mũi tên thử lại nét đứt xanh.

YÊU CẦU: mỗi khối ghi hai dòng (mã trạng thái kỹ thuật ở trên, nghĩa tiếng Việt ở dưới); các khối cùng cấp thẳng hàng; không có đường nối cắt nhau; có chú giải ở góc dưới phải.
```

---

## Prompt 8 — Sơ đồ mô hình dữ liệu lô-gíc (mục 3.3.4)

```
Vẽ sơ đồ thực thể - quan hệ (ERD) mô tả "Mô hình dữ liệu lô-gíc" của hệ thống Trợ lý ảo AI, khổ A2 ngang, phong cách sơ đồ dữ liệu chuyên nghiệp, nền trắng, chữ tiếng Việt có dấu.

BỐ CỤC: chia thành năm cụm có khung nét đứt bao quanh, mỗi cụm có nhãn tên ở góc trên trái. Các cụm sắp xếp thành hai hàng.

CỤM 1 — "ĐỊNH DANH VÀ PHÂN QUYỀN" (góc trái trên):
Bảy thực thể: "ĐƠN VỊ", "NGƯỜI DÙNG", "NGƯỜI DÙNG ĐƠN VỊ" (bảng nối), "VAI TRÒ", "QUYỀN", "VAI TRÒ QUYỀN" (bảng nối), "NHẬT KÝ KIỂM TOÁN".
Quan hệ: ĐƠN VỊ tự tham chiếu "cha - con"; ĐƠN VỊ 1-n NGƯỜI DÙNG ĐƠN VỊ; NGƯỜI DÙNG 1-n NGƯỜI DÙNG ĐƠN VỊ; NGƯỜI DÙNG ĐƠN VỊ n-1 VAI TRÒ; VAI TRÒ 1-n VAI TRÒ QUYỀN; QUYỀN 1-n VAI TRÒ QUYỀN; NGƯỜI DÙNG 1-n NHẬT KÝ.

CỤM 2 — "HỘI THOẠI" (giữa trên):
Bảy thực thể: "TOPIC", "NOTEBOOK", "TIN NHẮN", "TIN NHẮN TOPIC" (bảng nối), "TIN NHẮN NOTEBOOK" (bảng nối), "LỊCH SỬ PHẢN HỒI", "NGUỒN TOPIC", "NGUỒN NOTEBOOK".
Quan hệ: NGƯỜI DÙNG 1-n TOPIC; NGƯỜI DÙNG 1-n NOTEBOOK; TOPIC 1-n TIN NHẮN TOPIC; NOTEBOOK 1-n TIN NHẮN NOTEBOOK; TIN NHẮN 1-n TIN NHẮN TOPIC (nét đứt, thể hiện quan hệ qua bảng nối); TIN NHẮN 1-n TIN NHẮN NOTEBOOK (nét đứt); TIN NHẮN 1-n LỊCH SỬ PHẢN HỒI; TOPIC 1-n NGUỒN TOPIC; NOTEBOOK 1-n NGUỒN NOTEBOOK.

CỤM 3 — "SOẠN THẢO" (phải trên):
Bốn thực thể: "BẢN SOẠN THẢO", "PHIÊN BẢN", "NGUỒN SOẠN THẢO", "TIN NHẮN SOẠN THẢO".
Quan hệ: NGƯỜI DÙNG 1-n BẢN SOẠN THẢO; BẢN SOẠN THẢO 1-n PHIÊN BẢN; BẢN SOẠN THẢO 1-n NGUỒN SOẠN THẢO; BẢN SOẠN THẢO 1-n TIN NHẮN SOẠN THẢO.

CỤM 4 — "KHO TRI THỨC" (trái dưới):
Một thực thể lớn: "MỤC TRI THỨC" với tự tham chiếu "thư mục cha - con".
Thuộc tính ghi trong khối: mã, tên, thư mục, loại nội dung, dung lượng, đường dẫn kho đối tượng, mã mục cha, chủ sở hữu, đơn vị, phạm vi truy cập, nguồn gốc, mã tác vụ, trạng thái nạp, trạng thái xoá, số lần thử, số lần lỗi đồng bộ, thông điệp lỗi.

CỤM 5 — "CHIA SẺ, GHI CHÚ, PHẢN HỒI, CẤU HÌNH" (giữa và phải dưới):
Sáu thực thể: "LIÊN KẾT CHIA SẺ", "GHI CHÚ", "PHẢN HỒI", "CẤU HÌNH HỆ THỐNG", "PROMPT MẪU", "NHÓM CẤU HÌNH".
Quan hệ: NGƯỜI DÙNG 1-n LIÊN KẾT CHIA SẺ; LIÊN KẾT CHIA SẺ n-1 TOPIC (hoặc NOTEBOOK — vẽ đường nét đứt tới cả hai, nhãn "loại tài nguyên"); NGƯỜI DÙNG 1-n GHI CHÚ; GHI CHÚ n-1 TOPIC (hoặc NOTEBOOK, nét đứt); NGƯỜI DÙNG 1-n PHẢN HỒI (hai đường: "gửi" và "phản hồi"); NHÓM CẤU HÌNH 1-n CẤU HÌNH.

ĐƯỜNG NỐI GIỮA CÁC CỤM: vẽ mũi tên nét đứt đậm giữa các nhãn cụm thể hiện phụ thuộc: CỤM 1 → CỤM 2, CỤM 1 → CỤM 4, CỤM 1 → CỤM 3, CỤM 2 → CỤM 5, CỤM 4 → CỤM 2, CỤM 5 → tất cả (nhãn "áp chính sách").

MỖI THỰC THỂ: vẽ khối chữ nhật có hai ngăn — ngăn trên là tên thực thể (VIẾT HOA, đậm), ngăn dưới liệt kê 6–10 thuộc tính chính. Không vẽ toàn bộ thuộc tính để sơ đồ đọc được khi in.

KÝ HIỆU QUAN HỆ: dùng ký hiệu chân vịt (crow's foot) chuẩn ERD. Ghi bội số (1, n) ở hai đầu đường nối.

MÀU: mỗi cụm một màu nền nhạt riêng — cụm định danh xanh dương nhạt, cụm hội thoại xanh lá nhạt, cụm soạn thảo vàng nhạt, cụm kho tri thức cam nhạt, cụm còn lại tím nhạt. Tên thực thể in đậm, thuộc tính chữ thường cỡ nhỏ hơn.

YÊU CẦU: các khối không chồng lấn, đường nối không cắt nhau, có chú giải ký hiệu ở góc dưới phải, kích thước chữ tối thiểu 8pt khi in A2.
```
