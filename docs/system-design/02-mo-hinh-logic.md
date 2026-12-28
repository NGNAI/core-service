# 3.3 Mô hình lô-gíc

## 3.3.1 Định nghĩa

Mô hình lô-gíc mô tả hệ thống ở **góc nhìn chức năng và dữ liệu**: hệ thống được chia thành những phân hệ nghiệp vụ nào, mỗi phân hệ giải quyết việc gì, dữ liệu lô-gíc gồm những thực thể nào và quan hệ ra sao, các xử lý diễn ra theo trình tự nào.

Mô hình lô-gíc **không** quan tâm: máy chủ nào, địa chỉ IP nào, dùng hệ quản trị cơ sở dữ liệu nào, bao nhiêu tiến trình. Những nội dung đó thuộc mô hình vật lý (mục 3.4).

## 3.3.2 Sơ đồ phân rã chức năng

```mermaid
flowchart TB
    ROOT["NGNAI CORE SERVICE<br/>Lớp trung gian nghiệp vụ"]

    ROOT --> P1["P1. Định danh<br/>và Phân quyền"]
    ROOT --> P2["P2. Hội thoại<br/>có trợ giúp AI"]
    ROOT --> P3["P3. Kho tri thức<br/>và Nạp dữ liệu"]
    ROOT --> P4["P4. Soạn thảo<br/>có trợ giúp AI"]
    ROOT --> P5["P5. Ghi chú<br/>và Phản hồi"]
    ROOT --> P6["P6. Chia sẻ<br/>công khai"]
    ROOT --> P7["P7. Thống kê<br/>và Báo cáo"]
    ROOT --> P8["P8. Cấu hình<br/>và Giám sát"]
    ROOT --> P9["P9. Kiểm toán"]
    ROOT --> P10["P10. Hạ tầng<br/>kỹ thuật"]

    P1 --> P1a["Tài khoản cục bộ · LDAP · OTP"]
    P1 --> P1b["Cơ cấu đơn vị nhiều cấp"]
    P1 --> P1c["Vai trò và Ma trận quyền"]
    P1 --> P1d["Khoá tài khoản khi sai nhiều lần"]
    P1 --> P1e["Phiên JWT có thu hồi tức thời"]

    P2 --> P2a["Topic — hội thoại theo chủ đề"]
    P2 --> P2b["Notebook — hội thoại theo tập tài liệu"]
    P2 --> P2c["Luồng trả lời SSE theo đoạn"]
    P2 --> P2d["Tóm tắt luân chuyển chống tràn ngữ cảnh"]
    P2 --> P2e["Phản hồi thích/không thích"]
    P2 --> P2f["Sinh tiêu đề tự động"]
    P2 --> P2g["Gợi ý câu hỏi khi đang gõ"]

    P3 --> P3a["Tải lên nhiều tệp"]
    P3 --> P3b["Rào chắn dung lượng · loại · số lượng"]
    P3 --> P3c["Lưu MinIO theo 3 kho"]
    P3 --> P3d["Nạp vector và theo dõi trạng thái"]
    P3 --> P3e["Tự động nạp từ thư mục"]
    P3 --> P3f["Retry · Redo · Xoá có dọn vector"]
    P3 --> P3g["Cây thư mục và phân quyền dữ liệu"]

    P4 --> P4a["Tạo bản soạn thảo từ yêu cầu"]
    P4 --> P4b["Chỉnh sửa theo yêu cầu"]
    P4 --> P4c["Phiên bản và Khôi phục"]
    P4 --> P4d["Xuất bản ra tệp Word"]
    P4 --> P4e["Nguồn tham chiếu cho soạn thảo"]

    P5 --> P5a["Ghi chú từ hội thoại"]
    P5 --> P5b["Hộp thư phản hồi hai chiều"]
    P5 --> P5c["Phản hồi riêng tư / công khai"]

    P6 --> P6a["Liên kết chia sẻ có token"]
    P6 --> P6b["Mật khẩu và thời hạn"]
    P6 --> P6c["Thu hồi và đếm lượt xem"]

    P7 --> P7a["Bảng điều khiển cá nhân"]
    P7 --> P7b["Bảng điều khiển toàn cầu"]
    P7 --> P7c["Báo cáo hoạt động · người dùng"]
    P7 --> P7d["Báo cáo dữ liệu · tổng hợp"]
    P7 --> P7e["Kết xuất CSV"]

    P8 --> P8a["Cấu hình động theo nhóm"]
    P8 --> P8b["Cấu hình công khai cho giao diện"]
    P8 --> P8c["Sức khoẻ hệ thống"]
    P8 --> P8d["Chỉ số Prometheus · Log Loki"]
    P8 --> P8e["Prompt mẫu dùng chung"]

    P9 --> P9a["Ghi nhật ký bất đồng bộ"]
    P9 --> P9b["19 loại hành động"]
    P9 --> P9c["Truy vấn và lọc nhật ký"]

    P10 --> P10a["4 chuỗi lọc bảo mật"]
    P10 --> P10b["Đệm nhiều tầng"]
    P10 --> P10c["Tác vụ định kỳ bể luồng riêng"]
    P10 --> P10d["Kênh sự kiện thời gian thực"]
    P10 --> P10e["Làm sạch kết quả mô hình"]

    style ROOT fill:#1f4e79,color:#fff
```

## 3.3.3 Thuyết minh các phân hệ chức năng

### P1. Định danh và Phân quyền

Phân hệ nền tảng, mọi phân hệ khác phụ thuộc vào nó.

**Ba nguồn xác thực** được hỗ trợ đồng thời:
- **Cục bộ**: tài khoản lưu trong hệ thống, mật khẩu băm. Phù hợp đơn vị chưa nối LDAP tập trung.
- **LDAP**: xác thực qua dịch vụ LDAP dùng chung; khi đăng nhập có thể **tự động đồng bộ** nhóm/đơn vị để gán quyền, và quyền gán từ LDAP thì **không cho sửa thủ công** (tránh lệch với hệ thống nguồn).
- **OTP**: mã dùng một lần do dịch vụ OTP cấp, dùng cho đăng nhập bảo vệ tăng cường.

**Cơ cấu đơn vị**: ba cấp **Đơn vị → Người dùng → Vai trò**. Đơn vị có quan hệ **cha–con** (đường dẫn phân cấp), cho phép tổ chức theo mô hình hành chính thực tế. Một người dùng có thể thuộc nhiều đơn vị với vai trò khác nhau; sau khi đăng nhập người dùng **chọn đơn vị làm việc** — mọi thao tác sau đó được gắn với đơn vị đã chọn.

**Phân quyền hai lớp**:
- *Lớp thô*: người dùng có được vào khu vực quản trị hay không (dựa trên loại đối tượng xác thực và danh sách cho phép).
- *Lớp tinh*: ma trận **tài nguyên × hành động**, gán vào **vai trò**, vai trò gán cho **người dùng trong đơn vị**, kèm **phạm vi** (cho chính mình / cho đơn vị / toàn hệ thống). Kiểm tra quyền thực hiện tại tầng phương thức nghiệp vụ.

**Bảo vệ đăng nhập**: đếm số lần đăng nhập sai; vượt ngưỡng thì **khoá tài khoản có thời hạn** (ngưỡng và thời hạn cấu hình được). Cơ chế này chống dò mật khẩu mà không cần can thiệp thủ công.

**Kiểm tra token**: mỗi lần xác thực, hệ thống gọi dịch vụ xác thực nội bộ để kiểm tra hiệu lực token, cho phép **thu hồi tức thời** khi người dùng đổi mật khẩu, bị khoá, hoặc bị thu hồi quyền.

### P2. Hội thoại có trợ giúp AI

Hai loại đối tượng hội thoại có mô hình dữ liệu gần giống nhau nhưng **khác triết lý sử dụng**:

| Tiêu chí | **Topic** | **Notebook** |
|---|---|---|
| Bản chất | Hội thoại theo **chủ đề** | Hội thoại theo **tập tài liệu** |
| Nguồn tri thức | Chủ yếu từ kho tri thức chung theo phạm vi | Chủ yếu từ **tệp nguồn đính kèm của chính Notebook** |
| Chỉ dẫn riêng | Không có | Có **chỉ dẫn hệ thống** (instruction) điều hướng phong cách trả lời |
| Mô tả nguồn | Không | Có **mô tả/mô tả tổng hợp từng nguồn** (source guide) |
| Cửa sổ ngữ cảnh | 10 tin nhắn gần nhất | 14 tin nhắn gần nhất |

Cả hai dùng chung một **đường ống sinh câu trả lời**:

```
Người dùng gửi câu hỏi
  → lưu tin nhắn người dùng
  → dựng ngữ cảnh: tóm tắt luân chuyển + N tin nhắn gần nhất
                    + danh sách tệp nguồn + chỉ dẫn (Notebook)
  → gọi dịch vụ RAG theo luồng SSE
  → đẩy từng đoạn về trình duyệt
  → lưu tin nhắn trả lời hoàn chỉnh
  → cập nhật checkpoint tóm tắt (chạy nền)
```

**Tóm tắt luân chuyển — cơ chế then chốt.** Hội thoại dài không thể gửi toàn bộ lên mô hình mỗi lượt (chi phí token tăng theo cấp số nhân, và vượt giới hạn ngữ cảnh). Hệ thống duy trì một **bản tóm tắt** phần hội thoại cũ, kèm **con trỏ checkpoint** chỉ tới tin nhắn cuối **thực sự** được đưa vào lần tóm tắt trước. Điểm tinh tế: nếu ngân sách ký tự chỉ đủ đưa một phần tin nhắn vào prompt, checkpoint **chỉ tiến tới tin nhắn cuối được đưa vào thật**, phần bị cắt sẽ được tóm tắt ở lần chạy sau — tránh mất thông tin.

**Sinh tiêu đề tự động**: sau lượt trao đổi đầu tiên, hệ thống sinh tiêu đề ngắn gọn từ nội dung câu hỏi (giới hạn ~15 từ / ~105 ký tự, cắt tại ranh giới từ) và cập nhật qua **sự kiện thời gian thực** để giao diện đổi tên hội thoại ngay mà không phải tải lại.

**Phản hồi chất lượng**: mỗi tin nhắn trả lời có thể được người dùng đánh giá **thích / không thích**. Lịch sử thay đổi đánh giá được lưu riêng (giá trị trước, giá trị sau) — phục vụ phân tích chất mô hình về sau.

**Gợi ý câu hỏi khi đang gõ**: trình bày chi tiết ở mục 3.3.3.g.

### P3. Kho tri thức và Nạp dữ liệu

Đây là phân hệ phức tạp nhất về mặt vận hành, vì phải phối hợp ba hệ thống (ứng dụng, lưu trữ đối tượng, dịch vụ nạp) qua một quy trình **bất đồng bộ, có thể thất bại ở bất kỳ bước nào**.

**Mô hình dữ liệu tài liệu**: tổ chức thành cây thư mục (thư mục cha–con), mỗi mục có: tên, loại nội dung, dung lượng, đường dẫn trong kho đối tượng, **phạm vi truy cập** (cá nhân / đơn vị / toàn hệ thống), **nguồn gốc** (người dùng tải lên / hệ thống tự nạp), chủ sở hữu, đơn vị, mã tác vụ nạp, trạng thái nạp, trạng thái xoá, các bộ đếm lỗi.

**Vòng đời trạng thái nạp** (7 trạng thái):

```
CREATED → EXTRACTING → CHUNKING → EMBEDDING → STORING → COMPLETED
                                                 ↘ FAILED
```

**Vòng đời trạng thái xoá** (3 trạng thái): `ACTIVE → PENDING_DELETE → (DELETED | DELETE_FAILED)`. Xoá là **bất đồng bộ có hàng đợi**: yêu cầu xoá được chấp nhận ngay, tác vụ xoá vector và tệp chạy nền, thất bại thì bộ lập lịch thử lại (giới hạn số lần).

**Rào chắn tải lên** — bốn loại giới hạn, tất cả **cấu hình được và áp dụng nóng**:

| Giới hạn | Áp dụng cho | Ghi chú |
|---|---|---|
| Số tệp mỗi lần tải | Topic / Notebook / Draft / Data-ingestion | `0` = không giới hạn |
| Dung lượng mỗi tệp | Tất cả | `0` = không giới hạn |
| Loại tệp được phép | Tất cả | Danh sách phần mở rộng |
| Tổng số nguồn của Notebook | Notebook | Ngăn Notebook phình quá lớn |

Ngoài ra còn **giới hạn cứng ở tầng HTTP** (multipart) chặn tệp quá lớn trước khi vào tầng nghiệp vụ — hai lớp bảo vệ có chủ đích.

**Cơ chế chống treo trạng thái** — ba lớp phòng ngự:

1. **Webhook** từ dịch vụ nạp báo trạng thái (có chữ ký xác thực) — đường chính, nhanh.
2. **Đối soát định kỳ** — đường dự phòng khi webhook thất lạc. Phân loại lỗi:
   - Lỗi **vĩnh viễn** (tác vụ không tồn tại trên dịch vụ nạp) → đánh dấu thất bại **ngay**, không chờ.
   - Lỗi **tạm thời** → đếm số lần liên tiếp; vượt ngưỡng (mặc định 5) mới đánh dấu thất bại.
   - **Tác vụ kẹt** ở trạng thái trung gian quá lâu (mặc định 180 phút) → đánh dấu thất bại.
3. **Retry thủ công** — ba điểm vào: retry (chỉ khi đã thất bại), redo (mọi trạng thái, làm lại từ đầu), và retry theo từng nguồn của Notebook.

**Chống nhân đôi chỉ mục** — trước khi nạp lại ở bất kỳ đường nào (retry, redo, tự động nạp), hệ thống **xoá vector cũ trên RAG ở chế độ best-effort** (lỗi xoá chỉ ghi cảnh báo, không chặn nạp lại). Lý do: cơ sở dữ liệu có thể ghi "thất bại" trong khi vector store đã có chỉ mục hoàn chỉnh (ví dụ webhook bị thất lạc). Nạp lại không xoá trước sẽ tạo chỉ mục trùng, làm sai kết quả truy xuất.

**Tự động nạp từ thư mục** — cơ chế phục vụ vận hành:

```
Thư mục đầu vào → (quét 60 giây) → chuyển sang vùng .processing
  → lọc theo loại tệp cho phép
  → nạp lên dịch vụ
  → thành công: trả về đầu vào (hoặc xoá tệp) / thất bại: thử lại
  → hết ngân sách thử (mặc định 3): chuyển sang vùng .failed
```

Hai chi tiết thiết kế đáng nêu: (a) tệp có loại **không được hỗ trợ bị bỏ qua hoàn toàn ngay từ bộ lọc** — không chuyển, không tạo bản ghi, không gọi dịch vụ nạp — để tránh vòng lặp lỗi vô hạn với tệp hệ thống ẩn; (b) khi thử lại, **bản ghi thất bại cũ được tái sử dụng** thay vì tạo bản ghi mới, tránh phình dữ liệu.

### P4. Soạn thảo có trợ giúp AI

Phân hệ phục vụ soạn thảo văn bản có AI hỗ trợ — điểm khác biệt so với hội thoại thường là **kết quả là văn bản có cấu trúc, có phiên bản, có thể xuất bản**.

**Mô hình dữ liệu**: một bản soạn thảo gồm loại văn bản, phạm vi áp dụng, **chuẩn định dạng**, tiêu đề, mô tả chi tiết, số phiên bản mới nhất, đoạn xem trước, mã phiên trên dịch vụ RAG, chủ sở hữu, đơn vị.

**Chuẩn định dạng và loại văn bản** không cố định trong mã nguồn mà **do dịch vụ RAG cung cấp** qua API danh mục. Nhờ vậy khi bổ sung chuẩn định dạng mới (theo quy định mới của cơ quan ban hành), **chỉ cần cập nhật dịch vụ RAG**, lõi nghiệp vụ không phải sửa.

**Vòng đời bản soạn thảo**:

```
Tạo (yêu cầu + nguồn tham chiếu) → sinh nội dung ban đầu (SSE)
  → chỉnh sửa nhiều vòng → lưu phiên bản (đánh số tăng dần)
  → khôi phục phiên bản cũ → xuất bản ra Word
```

**Quản lý phiên bản** là điểm mạnh: mỗi lần lưu tạo một bản ghi có **số phiên bản tăng dần duy nhất trong phạm vi một bản soạn thảo** (ràng buộc duy nhất ở tầng cơ sở dữ liệu), kèm mô tả thay đổi, **yêu cầu chỉnh sửa** (do người dùng nhập), và **nội dung đã sinh**. Người dùng có thể xem lịch sử, khôi phục bất kỳ phiên bản cũ, hoặc xoá phiên bản không cần.

**Xuất bản ra Word**: giao diện chỉ cần gửi mã bản soạn thảo; hệ thống **tự suy ra** mã phiên và chuẩn định dạng từ dữ liệu đã lưu, rồi **truyền tệp nhị phân** từ dịch vụ RAG về giao diện. Cách làm này giữ giao diện đơn giản và bảo đảm tính nhất quán (giao diện không cần biết mã phiên nội bộ).

### P5. Ghi chú và Phản hồi

**Ghi chú**: người dùng lưu lại nội dung quan trọng từ hội thoại dưới dạng ghi chú độc lập. Mỗi ghi chú **liên kết ngược** tới nguồn gốc (Topic hoặc Notebook cụ thể), nhờ vậy tra cứu được "ghi chú này lấy từ cuộc hội thoại nào". Ghi chú có tiêu đề tự sinh từ nội dung (dùng chung đường ống sinh văn bản phụ trợ).

**Phản hồi (hộp thư hai chiều)**: kênh trao đổi giữa người dùng và quản trị viên:
- Người dùng gửi phản hồi (tiêu đề, nội dung, đánh dấu **riêng tư** hoặc công khai).
- Quản trị viên xem danh sách theo trạng thái, phản hồi lại.
- Bản ghi lưu người gửi, đơn vị gửi, người phản hồi, đơn vị phản hồi, thời điểm phản hồi — đủ để truy vết trách nhiệm.

Tính năng này đáp ứng yêu cầu vận hành thực tế: người dùng cần kênh phản ánh chất lượng câu trả lời và đề xuất bổ sung tài liệu; quản trị viên cần kênh tiếp nhận có tổ chức thay vì email rời rạc.

### P6. Chia sẻ công khai

Cho phép chia sẻ một Topic hoặc Notebook dưới dạng **liên kết xem công khai** — người nhận **không cần tài khoản**.

**Cơ chế bảo vệ**:
- **Token ngẫu nhiên** trong đường dẫn (độ dài cấu hình được, mặc định 32 ký tự) — không thể đoán.
- **Mật khẩu tuỳ chọn** (lưu dạng băm) — lớp bảo vệ thứ hai khi chia sẻ nội dung nhạy cảm.
- **Thời hạn** (mặc định và tối đa cấu hình được) — liên kết tự hết hiệu lực.
- **Thu hồi chủ động** — chủ sở hữu có thể vô hiệu hoá bất kỳ lúc nào.
- **Đếm lượt xem và thời điểm xem cuối** — biết được mức độ lan truyền.

**Ranh giới truy cập quan trọng**: kênh chia sẻ chỉ cho **đọc** và chỉ trên **đúng tài nguyên được chia sẻ**. Đây là lý do hệ thống có các phương thức `*Shared` riêng biệt (bỏ kiểm tra quyền sở hữu nhưng vẫn kiểm tra token + thời hạn + mật khẩu) thay vì mở rộng quyền cho phương thức thường. Cách tách này giữ nguyên tính đúng đắn của luồng nội bộ.

### P7. Thống kê và Báo cáo

**Bảng điều khiển** hai cấp:
- **Cá nhân**: số hội thoại, số tài liệu, mức sử dụng của chính người dùng.
- **Toàn cầu** (quản trị): số người dùng hoạt động, số đơn vị, tổng hội thoại, tổng tài liệu, phân bố theo thời gian.

**Bốn nhóm báo cáo**:

| Nhóm | Nội dung |
|---|---|
| **Hoạt động** | Số lượt thao tác theo thời gian, phân bố theo hành động, theo người dùng |
| **Người dùng** | Số người dùng theo đơn vị, trạng thái hoạt động, tần suất đăng nhập |
| **Dữ liệu** | Số tài liệu theo trạng thái nạp, theo phạm vi, dung lượng, số tệp lỗi |
| **Tổng hợp** | Kết hợp nhiều chiều, phục vụ báo cáo định kỳ |

**Kết xuất CSV** cho phép đưa số liệu sang công cụ phân tích bên ngoài. Nguồn số liệu là **nhật ký kiểm toán** và dữ liệu nghiệp vụ trực tiếp, không phải hệ thống đo lường riêng — bảo đảm số liệu báo cáo khớp với số liệu truy vết.

### P8. Cấu hình và Giám sát

**Cấu hình động** — toàn bộ tham số điều chỉnh hành vi trong bảng cấu hình, chia nhóm, phân biệt công khai/nội bộ, có thứ tự hiển thị và trạng thái kích hoạt. Chi tiết tại mục 3.2.4.f.

**Sức khoẻ hệ thống** — kiểm tra tình trạng các thành phần phụ thuộc (cơ sở dữ liệu, bộ nhớ đệm, lưu trữ đối tượng, dịch vụ ngoài), phục vụ cả giao diện quản trị và bộ điều phối container.

**Chỉ số và log** — phơi chỉ số cho Prometheus (số yêu cầu, độ trễ phân vị, sử dụng bộ nhớ, số tác vụ định kỳ, tỉ lệ trúng đệm), đẩy log về Loki với **công tắc bật/tắt rõ ràng** (mặc định tắt để máy phát triển không sinh lỗi kết nối).

**Prompt mẫu** — thư viện câu lệnh mẫu (prompt) cho hội thoại và soạn thảo, chia hai phạm vi: **hệ thống** (quản trị viên quản lý, mọi người dùng) và **cá nhân** (người dùng tự tạo). Tính năng này giúp người dùng không chuyên viết câu lệnh hiệu quả mà không phải học kỹ thuật đặt câu hỏi.

### P9. Kiểm toán

Chi tiết tại mục 3.2.4.g. Ở góc nhìn chức năng, phân hệ cung cấp: ghi tự động (qua annotation), tra cứu có lọc theo người dùng / đơn vị / hành động / tài nguyên / khoảng thời gian / trạng thái.

### P10. Hạ tầng kỹ thuật

Không phải phân hệ nghiệp vụ nhưng cần nêu vì liên quan trực tiếp đến mô hình vật lý:

- **Bốn chuỗi lọc bảo mật** theo nhóm đường dẫn — mục 3.2.4.b.
- **Đệm nhiều tầng**: cấu hình hệ thống, gợi ý câu hỏi, số liệu đếm. Cơ chế xoá đệm khi dữ liệu thay đổi.
- **Tác vụ định kỳ** với bể luồng riêng — mục 3.2.4.e.
- **Kênh sự kiện thời gian thực**: 15 loại sự kiện đẩy tới trình duyệt (trạng thái nạp dữ liệu, trạng thái nguồn Notebook, tiêu đề cập nhật). Nhờ vậy giao diện không phải hỏi lại liên tục (polling).
- **Làm sạch kết quả mô hình** — mục 3.2.4.c.

## 3.3.4 Mô hình dữ liệu lô-gíc

### Nhóm thực thể Định danh và Phân quyền

```mermaid
erDiagram
    DON_VI ||--o{ DON_VI : "cha - con"
    DON_VI ||--o{ NGUOI_DUNG_DON_VI : "có"
    NGUOI_DUNG ||--o{ NGUOI_DUNG_DON_VI : "tham gia"
    NGUOI_DUNG_DON_VI }o--|| VAI_TRO : "được gán"
    VAI_TRO ||--o{ VAI_TRO_QUYEN : "gồm"
    QUYEN ||--o{ VAI_TRO_QUYEN : "được gán"
    NGUOI_DUNG ||--o{ NHAT_KY : "sinh ra"

    DON_VI {
        uuid maDonVi
        string tenDonVi
        string moTa
        string duongDanPhanCap
        uuid maDonViCha
    }
    NGUOI_DUNG {
        uuid maNguoiDung
        string tenDangNhap
        string matKhauBam
        string ho
        string ten
        string email
        string dienThoai
        string nguonXacThuc
        boolean dangHoatDong
        int soLanDangNhapSai
        timestamp khoaDenKhi
        timestamp dangNhapCuoi
    }
    NGUOI_DUNG_DON_VI {
        uuid maNguoiDung
        uuid maDonVi
        uuid maVaiTro
    }
    VAI_TRO {
        uuid maVaiTro
        string tenVaiTro
        string moTa
        boolean macDinhKhiTao
    }
    QUYEN {
        uuid maQuyen
        string maCode
        string tenQuyen
        string taiNguyen
        string hanhDong
        string taiNguyenDich
    }
    VAI_TRO_QUYEN {
        uuid maVaiTro
        uuid maQuyen
        string phamVi
    }
    NHAT_KY {
        uuid maNhatKy
        string hanhDong
        string taiNguyen
        uuid maTaiNguyen
        string tenTaiNguyen
        uuid maNguoiDung
        string tenNguoiDung
        uuid maDonVi
        string diaChiIp
        string phuongThucHttp
        string duongDan
        string trangThai
        timestamp thoiDiem
    }
```

### Nhóm thực thể Hội thoại

```mermaid
erDiagram
    NGUOI_DUNG ||--o{ TOPIC : "sở hữu"
    NGUOI_DUNG ||--o{ NOTEBOOK : "sở hữu"
    TOPIC ||--o{ TIN_NHAN_TOPIC : "chứa"
    NOTEBOOK ||--o{ TIN_NHAN_NOTEBOOK : "chứa"
    TIN_NHAN ||--o{ TIN_NHAN_TOPIC : "được tham chiếu"
    TIN_NHAN ||--o{ TIN_NHAN_NOTEBOOK : "được tham chiếu"
    TIN_NHAN ||--o{ LICH_SU_PHAN_HOI : "có"
    TOPIC ||--o{ NGUON_TOPIC : "đính kèm"
    NOTEBOOK ||--o{ NGUON_NOTEBOOK : "đính kèm"
    NGUON_NOTEBOOK ||--o| GHI_CHU : "sinh ra"

    TOPIC {
        uuid maTopic
        string tieuDe
        string loai
        string tomTatHoiThoai
        uuid conTroTomTat
        uuid maChuSoHuu
        uuid maDonVi
    }
    NOTEBOOK {
        uuid maNotebook
        string tieuDe
        string moTa
        string chiDanHeThong
        string tomTatHoiThoai
        uuid conTroTomTat
        uuid maChuSoHuu
        uuid maDonVi
    }
    TIN_NHAN {
        uuid maTinNhan
        string noiDung
        string loai
        string nguon
        string danhGia
        string goiYTraLoi
        text cacBuocSuyLuan
    }
    LICH_SU_PHAN_HOI {
        uuid maBanGhi
        uuid maTinNhan
        string danhGiaTruoc
        string danhGiaSau
        timestamp thoiDiem
    }
    NGUON_TOPIC {
        uuid maNguon
        uuid maTopic
        string loaiNguon
        string tenHienThi
        text noiDungTho
        string duongDanTep
        string tomTat
        string trangThaiVector
        string duLieuBoSung
    }
    NGUON_NOTEBOOK {
        uuid maNguon
        uuid maNotebook
        uuid maGhiChuLienKet
        string loaiNguon
        string tenHienThi
        text noiDungTho
        string duongDanTep
        string tomTat
        string trangThaiTomTat
        int soLanThuTomTat
        timestamp batDauTomTat
        string trangThaiVector
        string maTacVu
        uuid maChuSoHuu
        uuid maDonVi
        string trangThaiXoa
        int soLanThuGuiLai
        int soLanThuXoa
        int soLanLoiDongBo
    }
```

### Nhóm thực thể Soạn thảo

```mermaid
erDiagram
    NGUOI_DUNG ||--o{ BAN_SOAN_THAO : "sở hữu"
    BAN_SOAN_THAO ||--o{ PHIEN_BAN : "có"
    BAN_SOAN_THAO ||--o{ NGUON_SOAN_THAO : "đính kèm"
    BAN_SOAN_THAO ||--o{ TIN_NHAN_SOAN_THAO : "chứa"

    BAN_SOAN_THAO {
        uuid maBanSoanThao
        string loaiVanBan
        string phamVi
        string chuanDinhDang
        string tieuDe
        string moTaChiTiet
        int soPhienBanMoiNhat
        text doanXemTruoc
        string maPhienTrenRAG
        uuid maChuSoHuu
        uuid maDonVi
    }
    PHIEN_BAN {
        uuid maPhienBan
        uuid maBanSoanThao
        int soPhienBan
        string moTaChiTiet
        text yeuCauChinhSua
        text noiDungDaSinh
        timestamp thoiDiemTao
    }
    NGUON_SOAN_THAO {
        uuid maNguon
        uuid maBanSoanThao
        string loaiNguon
        string tenHienThi
        text noiDungTho
        string duongDanTep
        string tomTat
        string trangThaiVector
    }
```

### Nhóm thực thể Kho tri thức

```mermaid
erDiagram
    NGUOI_DUNG ||--o{ MUC_TRI_THUC : "tải lên"
    MUC_TRI_THUC ||--o{ MUC_TRI_THUC : "thư mục cha - con"
    DON_VI ||--o{ MUC_TRI_THUC : "sở hữu"

    MUC_TRI_THUC {
        uuid maMuc
        string ten
        string thuMuc
        string loaiNoiDung
        bigint dungLuong
        string duongDanKhoDoiTuong
        uuid maMucCha
        uuid maChuSoHuu
        uuid maDonVi
        string phamViTruyCap
        string nguonGoc
        string maTacVu
        string trangThaiNap
        string trangThaiXoa
        int soLanThu
        int soLanLoiDongBo
        text thongDiepLoi
    }
```

### Nhóm thực thể Chia sẻ, Ghi chú và Phản hồi

```mermaid
erDiagram
    NGUOI_DUNG ||--o{ LIEN_KET_CHIA_SE : "tạo"
    LIEN_KET_CHIA_SE }o--o| TOPIC : "trỏ tới"
    LIEN_KET_CHIA_SE }o--o| NOTEBOOK : "trỏ tới"
    NGUOI_DUNG ||--o{ GHI_CHU : "viết"
    GHI_CHU }o--o| TOPIC : "nguồn từ"
    GHI_CHU }o--o| NOTEBOOK : "nguồn từ"
    NGUOI_DUNG ||--o{ PHAN_HOI : "gửi"
    NGUOI_DUNG ||--o{ PHAN_HOI : "phản hồi"
    DON_VI ||--o{ PHAN_HOI : "thuộc"

    LIEN_KET_CHIA_SE {
        uuid maLienKet
        string token
        string loaiTaiNguyen
        uuid maTaiNguyen
        uuid maChuSoHuu
        uuid maDonVi
        string tieuDe
        string matKhauBam
        timestamp hetHanLuc
        timestamp thuHoiLuc
        int soLuotXem
        timestamp xemLanCuoi
    }
    GHI_CHU {
        uuid maGhiChu
        string tieuDe
        text noiDung
        string loaiNguon
        string nguonBoi
        uuid maTopic
        uuid maNotebook
        uuid maChuSoHuu
        uuid maDonVi
    }
    PHAN_HOI {
        uuid maPhanHoi
        string tieuDe
        text noiDung
        boolean riengTu
        string trangThai
        text noiDungPhanHoi
        timestamp thoiDiemPhanHoi
        uuid maNguoiGui
        uuid maDonViGui
        uuid maNguoiPhanHoi
        uuid maDonViPhanHoi
    }
```

### Nhóm thực thể Cấu hình và Prompt mẫu

```mermaid
erDiagram
    NHOM_CAU_HINH ||--o{ CAU_HINH : "chứa"

    CAU_HINH {
        uuid maCauHinh
        string khoa
        text giaTri
        string moTa
        string kieu
        string nhom
        int thuTuHienThi
        boolean congKhai
        boolean dangKichHoat
    }
    PROMPT_MAU {
        uuid maPrompt
        string tieuDe
        text noiDung
        string loaiPrompt
        string phamVi
        int thuTuHienThi
        boolean dangKichHoat
        uuid maChuSoHuu
        uuid maDonVi
    }
```

### Tổng quan quan hệ liên nhóm

```mermaid
flowchart LR
    IDN["Nhóm Định danh<br/>Người dùng · Đơn vị<br/>Vai trò · Quyền"] --> HOI["Nhóm Hội thoại<br/>Topic · Notebook<br/>Tin nhắn · Nguồn"]
    IDN --> KHO["Nhóm Kho tri thức<br/>Cây thư mục<br/>Trạng thái nạp"]
    IDN --> SOA["Nhóm Soạn thảo<br/>Bản soạn · Phiên bản<br/>Nguồn"]
    IDN --> CHS["Nhóm Chia sẻ<br/>Liên kết · Ghi chú<br/>Phản hồi"]
    IDN --> KTR["Nhóm Kiểm toán<br/>Nhật ký hành động"]
    HOI --> CHS
    KHO --> HOI
    SOA --> CHS
    CFG["Nhóm Cấu hình<br/>Cấu hình động<br/>Prompt mẫu"] -.->|"áp chính sách"| HOI
    CFG -.->|"áp chính sách"| KHO
    CFG -.->|"áp chính sách"| SOA

    style IDN fill:#1f4e79,color:#fff
```

## 3.3.5 Luồng xử lý tiêu biểu

### Luồng 1 — Hỏi đáp có ngữ cảnh

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant FE as Cổng giao diện
    participant CORE as Core Service
    participant DB as PostgreSQL
    participant RAG as Dịch vụ RAG
    participant GPU as Máy chủ AI GPU

    U->>FE: Nhập câu hỏi
    FE->>CORE: POST /user/topics/{id}/messages (JWT)
    CORE->>CORE: Kiểm tra quyền sở hữu + quyền chức năng
    CORE->>DB: Lưu tin nhắn người dùng
    CORE->>DB: Đọc tóm tắt luân chuyển + N tin nhắn gần nhất
    CORE->>DB: Đọc danh sách tệp nguồn
    CORE->>RAG: POST /v2/chat/completions (SSE)
    RAG->>GPU: Suy luận mô hình
    GPU-->>RAG: Kết quả từng đoạn
    RAG-->>CORE: Luồng sự kiện SSE
    CORE-->>FE: Chuyển tiếp từng đoạn
    FE-->>U: Hiển thị dần câu trả lời

    Note over CORE,RAG: Kết thúc luồng
    CORE->>CORE: Làm sạch kết quả mô hình
    CORE->>DB: Lưu tin nhắn trả lời hoàn chỉnh
    CORE-->>FE: Sự kiện hoàn tất
    CORE->>RAG: (nền) Sinh tóm tắt hội thoại cập nhật
    RAG-->>CORE: Tóm tắt mới
    CORE->>DB: Cập nhật tóm tắt + con trỏ checkpoint
```

### Luồng 2 — Nạp tài liệu lên kho tri thức

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant CORE as Core Service
    participant MIN as MinIO
    participant DB as PostgreSQL
    participant ING as Dịch vụ Ingestion
    participant VS as Vector Store

    U->>CORE: Tải lên nhiều tệp
    CORE->>CORE: Kiểm rào chắn: số lượng · dung lượng · loại tệp
    CORE->>MIN: Lưu tệp vào kho tương ứng
    CORE->>DB: Tạo bản ghi nguồn (CREATED)
    CORE->>ING: Gửi yêu cầu nạp kèm callback URL
    ING-->>CORE: Trả mã tác vụ
    CORE->>DB: Lưu mã tác vụ
    CORE-->>U: Phản hồi "đã nhận, đang xử lý"

    rect rgb(245,245,245)
    Note over ING,VS: Xử lý nền — không chặn người dùng
    ING->>ING: Trích xuất → Chia nhỏ → Nhúng vector
    ING->>VS: Ghi chỉ mục
    ING->>CORE: Webhook báo trạng thái (có chữ ký)
    CORE->>CORE: Đối chiếu chữ ký
    CORE->>DB: Cập nhật trạng thái (EMBEDDING → COMPLETED)
    CORE-->>U: Sự kiện SSE báo hoàn tất
    end

    Note over CORE,DB: Nếu webhook thất lạc
    CORE->>ING: (định kỳ) Tra trạng thái tác vụ
    alt Lỗi vĩnh viễn — tác vụ không tồn tại
        CORE->>DB: Đánh dấu FAILED ngay
    else Lỗi tạm thời
        CORE->>DB: Tăng bộ đếm; vượt ngưỡng → FAILED
    else Tác vụ kẹt quá lâu
        CORE->>DB: Đánh dấu FAILED theo ngưỡng thời gian
    end
```

### Luồng 3 — Soạn thảo có trợ giúp AI

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant CORE as Core Service
    participant DB as PostgreSQL
    participant MIN as MinIO
    participant RAG as Dịch vụ RAG

    U->>CORE: GET /user/drafts/types
    CORE->>RAG: GET /draft/document-types
    RAG-->>CORE: Danh mục loại văn bản
    CORE-->>U: Trả danh mục

    U->>CORE: POST /user/drafts (loại · phạm vi · mô tả · tệp nguồn)
    CORE->>MIN: Lưu tệp nguồn
    CORE->>DB: Tạo bản soạn thảo
    CORE->>RAG: POST /draft/create (SSE)
    RAG-->>CORE: Luồng sinh nội dung
    CORE-->>U: Chuyển tiếp từng đoạn
    CORE->>DB: Lưu phiên bản 1

    rect rgb(245,245,245)
    Note over U,RAG: Vòng chỉnh sửa
    U->>CORE: POST /drafts/{id}/versions (yêu cầu chỉnh sửa)
    CORE->>DB: Đọc nội dung phiên bản hiện tại
    CORE->>RAG: POST /draft/revise (SSE)
    RAG-->>CORE: Luồng nội dung đã chỉnh
    CORE-->>U: Chuyển tiếp từng đoạn
    CORE->>DB: Lưu phiên bản kế tiếp (đánh số tăng dần)
    end

    U->>CORE: GET /drafts/{id}/export/docx
    CORE->>DB: Suy ra mã phiên + chuẩn định dạng
    CORE->>RAG: GET /draft/{sessionId}/export/docx
    RAG-->>CORE: Tệp Word nhị phân
    CORE-->>U: Truyền tệp về trình duyệt
```

### Luồng 4 — Chia sẻ công khai và xem không cần tài khoản

```mermaid
sequenceDiagram
    autonumber
    participant O as Chủ sở hữu
    participant G as Người nhận liên kết
    participant CORE as Core Service
    participant DB as PostgreSQL

    O->>CORE: POST /user/share (tài nguyên · mật khẩu · thời hạn)
    CORE->>CORE: Sinh token ngẫu nhiên
    CORE->>DB: Lưu liên kết (băm mật khẩu)
    CORE-->>O: Trả URL đầy đủ

    G->>CORE: GET /public/share/{token} (không cần JWT)
    CORE->>DB: Tra liên kết theo token
    alt Không tồn tại hoặc đã thu hồi
        CORE-->>G: Từ chối
    else Đã hết hạn
        CORE-->>G: Từ chối
    else Có mật khẩu
        CORE-->>G: Yêu cầu nhập mật khẩu
        G->>CORE: Gửi mật khẩu
        CORE->>CORE: Đối chiếu mật khẩu băm
    end
    CORE->>DB: Tăng lượt xem, ghi thời điểm xem cuối
    CORE-->>G: Trả nội dung chỉ đọc
```

### Luồng 5 — Đăng nhập và cấp phiên

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant CORE as Core Service
    participant LDAP as Dịch vụ LDAP / OTP
    participant DB as PostgreSQL

    U->>CORE: POST /auth/login (tên đăng nhập · mật khẩu)
    CORE->>DB: Tra tài khoản
    alt Tài khoản đang bị khoá
        CORE-->>U: Từ chối (kèm thời điểm mở khoá)
    end
    alt Nguồn xác thực LDAP
        CORE->>LDAP: Kiểm tra thông tin đăng nhập
        LDAP-->>CORE: Kết quả + nhóm/đơn vị
        CORE->>DB: Đồng bộ đơn vị và vai trò nếu cần
    else Nguồn xác thực cục bộ
        CORE->>DB: Đối chiếu mật khẩu băm
    end

    alt Sai thông tin
        CORE->>DB: Tăng bộ đếm sai; vượt ngưỡng → đặt khoá
        CORE-->>U: Từ chối
    else Thành công
        CORE->>DB: Đặt lại bộ đếm, ghi thời điểm đăng nhập cuối
        CORE-->>U: Trả token truy cập
        U->>CORE: GET /auth/select-org (đơn vị làm việc)
        CORE-->>U: Trả token gắn đơn vị đã chọn
    end
```

### Luồng 6 — Gợi ý câu hỏi khi người dùng đang gõ

```mermaid
sequenceDiagram
    autonumber
    participant U as Người dùng
    participant CORE as Core Service
    participant RD as Redis
    participant CFG as Cấu hình hệ thống
    participant RAG as Dịch vụ RAG

    U->>CORE: POST /user/ai/suggestions (tiền tố đang gõ)
    CORE->>CORE: Chặn độ dài tiền tố
    alt Tiền tố quá ngắn
        CORE-->>U: Trả rỗng (không gọi mô hình)
    end
    CORE->>RD: Tra đệm theo "tiền tố | ngôn ngữ"
    alt Có đệm
        RD-->>CORE: Danh sách gợi ý
        CORE-->>U: Trả ngay
    else Không có đệm
        CORE->>CFG: Đọc tham số AI (mô hình · thời gian chờ · số lượng)
        CORE->>CORE: Lấy suất trong giới hạn đồng thời
        alt Hết suất
            CORE-->>U: Trả rỗng (từ chối nhanh)
        else Còn suất
            CORE->>RAG: POST completion (thời gian chờ ngắn riêng)
            RAG-->>CORE: Kết quả
            CORE->>CORE: Lọc gợi ý không khớp tiền tố · loại trùng
            CORE->>RD: Ghi đệm (thời hạn 20 phút)
            CORE-->>U: Trả danh sách gợi ý
            CORE->>CORE: Trả suất
        end
    end

    Note over CORE: Mọi lỗi (Redis · mô hình · cấu hình) đều nuốt an toàn → trả rỗng, không trả lỗi 5xx
```

## 3.3.6 Kiểm kê điểm cung cấp API

| Nhóm đường dẫn | Số lớp controller | Số endpoint | Đối tượng sử dụng |
|---|---:|---:|---|
| `/auth` | 1 | 3 | Chưa xác thực / vừa xác thực |
| `/user/**` | 14 | 117 | Người dùng đã đăng nhập |
| `/admin/**` | 17 | 87 | Quản trị viên |
| `/public/**` | 2 | 7 | Công khai có kiểm soát |
| `/category` | 1 | 14 | Dùng chung |
| **Tổng** | **35** | **228** | |

Chi tiết phân bố:

| Nhóm | Controller tiêu biểu | Nội dung |
|---|---|---|
| Nghiệp vụ chính | `TopicUserController` (13), `NoteBookUserController` (25), `DraftUserController` (21) | Hội thoại và soạn thảo |
| Kho tri thức | `DataIngestionUserController` (17) | Tải lên, cây thư mục, nạp, retry, redo |
| Quản trị hệ thống | `OrganizationAdminController` (8), `OrganizationUserRoleAdminController` (10), `SystemSettingAdminController` (9) | Cơ cấu tổ chức, phân quyền, cấu hình |
| Báo cáo | 4 controller (13 endpoint) | Hoạt động, người dùng, dữ liệu, tổng hợp |
| Công khai | `SharePublicController` (4), `SystemSettingPublicController` (3) | Xem qua liên kết chia sẻ, đọc cấu hình công khai |

## 3.3.7 Ma trận phân quyền chi tiết

| Tài nguyên | Xem | Tạo | Sửa | Xoá | Phân bổ | Gỡ |
|---|:--:|:--:|:--:|:--:|:--:|:--:|
| Toàn hệ thống | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Đơn vị | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Người dùng | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Vai trò | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Quyền | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Bộ dữ liệu cá nhân | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Bộ dữ liệu đơn vị | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Bộ dữ liệu công cộng | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Bảng điều khiển toàn cầu | ✓ | — | — | — | — | — |
| Truy cập trang quản trị | ✓ | — | — | — | — | — |
| Báo cáo | ✓ | — | — | — | — | — |

Mỗi quyền gán cho vai trò kèm **phạm vi** (cho chính mình / cho đơn vị / toàn hệ thống). Người dùng thuộc nhiều đơn vị có bộ quyền khác nhau theo đơn vị đã chọn khi đăng nhập.
