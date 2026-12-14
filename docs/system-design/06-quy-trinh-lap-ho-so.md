# Quy trình lập hồ sơ thiết kế bằng AI Agent

> Tài liệu này ghi lại **cách làm** để tái lập bộ hồ sơ ở thư mục này cho bất kỳ hệ thống nào khác, và để người khác trong nhóm làm theo cùng một khuôn.

## 1. Nguyên tắc cốt lõi

Ba nguyên tắc quyết định chất lượng hồ sơ:

| Nguyên tắc | Diễn giải | Nếu vi phạm thì sao |
|---|---|---|
| **Số liệu phải đo, không được đoán** | Mọi con số (dòng mã, số bảng, số endpoint, số migration) phải lấy từ lệnh đếm thực tế trên mã nguồn | Hội đồng thẩm định đối chiếu mã nguồn sẽ phát hiện sai → mất uy tín toàn bộ hồ sơ |
| **Mỗi khẳng định có nhãn nguồn** | Dùng ✅ (xác minh trong mã), ⚠️ (suy luận, cần xác nhận), 🔒 (phạm vi bảo mật) | Không phân biệt được đâu là sự thật đã kiểm, đâu là phỏng đoán |
| **Sơ đồ sinh từ văn bản, không vẽ tay trước** | Viết nội dung → sinh Mermaid → chỉnh trong drawio → xuất hình | Sửa nội dung phải vẽ lại hình; hình và chữ lệch nhau |

## 2. Quy trình 6 bước

```mermaid
flowchart LR
    B1["Bước 1<br/>Khảo sát mã nguồn<br/>đo số liệu thật"] --> B2["Bước 2<br/>Chốt khung mục lục<br/>theo hồ sơ mẫu"]
    B2 --> B3["Bước 3<br/>Viết thuyết minh<br/>kèm mã Mermaid"]
    B3 --> B4["Bước 4<br/>Kiểm tra cú pháp<br/>và render thử"]
    B4 --> B5["Bước 5<br/>Dựng hình in ấn<br/>bằng drawio"]
    B5 --> B6["Bước 6<br/>Đẩy vào tài liệu<br/>chung"]

    style B1 fill:#1f4e79,color:#fff
    style B6 fill:#2e7d32,color:#fff
```

### Bước 1 — Khảo sát mã nguồn, đo số liệu thật

Đây là bước **không được bỏ qua** và **không được giao cho AI tự đoán**. Yêu cầu AI Agent chạy lệnh đếm thật rồi báo lại số liệu.

**Bộ số liệu tối thiểu cần đo:**

| Chỉ số | Cách đo (ví dụ PowerShell trên Windows) |
|---|---|
| Số dòng mã theo từng mô-đun | `(Get-ChildItem -Recurse -Filter *.java -Path core\src\main\java \| Get-Content \| Measure-Object -Line).Lines` |
| Số tệp mã nguồn | `(Get-ChildItem -Recurse -Filter *.java -Path <thư mục>).Count` |
| Số endpoint theo nhóm đường dẫn | Đếm `@*Mapping` theo từng controller, nhóm theo tiền tố `@RequestMapping` |
| Số bảng dữ liệu | Đếm `CREATE TABLE` trong toàn bộ tệp migration |
| Số phiên bản migration | Đếm tệp trong `db/migration` |
| Danh sách phụ thuộc chính | Đọc `pom.xml` / `package.json` / `build.gradle` |
| Cấu hình tích hợp | Đọc tệp cấu hình, ghi lại `url`, `port`, `timeout`, tên kho lưu trữ |
| Danh sách entity và cột | Đọc annotation `@Column(name = "...")`, `@Table(name = "...")` |
| Danh sách enum nghiệp vụ | Đọc các lớp trong gói `enums` |

> **Bài học thực tế:** lần đầu đếm endpoint bằng cách chỉ đếm `@GetMapping/@PostMapping` cho ra 215; đếm đúng (bao gồm cả khai báo phương thức trong `@RequestMapping`) cho ra 228. Chênh 13 endpoint. **Luôn đối chiếu hai cách đếm** trước khi đưa số vào hồ sơ.

### Bước 2 — Chốt khung mục lục theo hồ sơ mẫu

Hồ sơ dự án thường yêu cầu đúng bốn mục cố định. Khung chuẩn:

```
3.1 Mô hình tổng thể
    3.1.1 Định nghĩa
    3.1.2 Sơ đồ ngữ cảnh
    3.1.3 Sơ đồ kiến trúc phân tầng
    3.1.4 Bảng thành phần hệ thống (nhóm A: thuộc hệ thống / B: dùng chung / C: ngoài)
    3.1.5 Đặc điểm kiến trúc nổi bật
3.2 Thuyết minh mô hình tổng thể
    3.2.1 Căn cứ xây dựng mô hình
    3.2.2 → 3.2.6 Thuyết minh từng tầng
    3.2.7 Ghi chú về phạm vi hạ tầng dùng chung
3.3 Mô hình lô-gíc
    3.3.1 Định nghĩa
    3.3.2 Sơ đồ phân rã chức năng
    3.3.3 Thuyết minh các phân hệ
    3.3.4 Mô hình dữ liệu lô-gíc (ERD theo nhóm thực thể)
    3.3.5 Luồng xử lý tiêu biểu (sequence diagram)
    3.3.6 Kiểm kê điểm cung cấp API
3.4 Mô hình vật lý
    3.4.1 Định nghĩa và phạm vi
    3.4.2 Sơ đồ vùng mạng và luồng lưu lượng
    3.4.3 Bảng phân bổ máy chủ và cổng
    3.4.4 Sơ đồ triển khai container
    3.4.5 → 3.4.10 Chi tiết vận hành, bảo mật, dự phòng
```

**Mẹo quan trọng:** nhóm thành phần luôn chia **ba nhóm A/B/C** — đây là cách trình bày giúp hội đồng thấy rõ đâu là phần **nhà thầu làm**, đâu là **hạ tầng dùng chung**, đâu là **hệ thống phải tích hợp**. Nhiều hồ sơ bị hỏi vặn đúng ở chỗ này.

### Bước 3 — Viết thuyết minh kèm mã Mermaid

**Cách yêu cầu AI Agent viết:**

Prompt nên nêu rõ bốn điều:
1. **Vai trò**: chuyên gia kiến trúc hệ thống đang lập hồ sơ thuyết minh kỹ thuật để thẩm định.
2. **Nguồn dữ liệu**: chỉ dùng số liệu đã đo được ở bước 1; tuyệt đối không bịa số.
3. **Đối tượng đọc**: hội đồng thẩm định — có thể không phải kỹ sư phần mềm; cần giải thích **vì sao** chứ không chỉ **cái gì**.
4. **Định dạng đầu ra**: Markdown, mỗi sơ đồ trong khối mã Mermaid, có bảng số liệu kèm cột "Căn cứ".

**Cấu trúc một mục thuyết minh tốt:**

```
## X.Y Tên mục

### Định nghĩa            ← mục này mô tả cái gì, KHÔNG mô tả cái gì
### Sơ đồ                 ← mã Mermaid
**Đọc sơ đồ:** một đoạn ngắn hướng dẫn người đọc nhìn vào đâu
### Bảng thành phần       ← mã, tên, vai trò, công nghệ nền, căn cứ
### Nhận xét / đặc điểm   ← vì sao thiết kế như vậy, đánh đổi là gì
```

**Câu hỏi tự kiểm sau khi viết mỗi mục:**
- Mục này có nêu rõ **ranh giới** (cái gì không thuộc phạm vi) chưa?
- Mỗi khối trong sơ đồ có mặt trong bảng thành phần chưa?
- Mỗi con số có nguồn chưa?
- Đã giải thích **vì sao** chọn thiết kế này chưa, hay chỉ liệt kê **cái gì** có?

### Bước 4 — Kiểm tra cú pháp và render thử

**Bốn lỗi Mermaid hay gặp nhất** (đã gặp thật khi làm bộ hồ sơ này):

| Lỗi | Ví dụ sai | Cách sửa |
|---|---|---|
| Nhãn liên kết nét đứt dùng dấu chấm | `A -.metrics.-> B` | `A -.->\|"chỉ số"\| B` |
| Dùng `rgba()` trong khối `rect` | `rect rgba(230,230,230,0.35)` | `rect rgb(245,245,245)` |
| Dấu nháy cong (copy từ Word) | `\|"nhãn"\|` với nháy cong | Dùng nháy thẳng `"` |
| Tên nút chứa ký tự đặc biệt không bọc nháy | `A[Text (abc)]` | `A["Text (abc)"]` |

Lệnh kiểm tra nhanh toàn bộ tệp:

```powershell
# Tìm liên kết nét đứt còn dùng dấu chấm (dấu hiệu sai cú pháp)
Select-String -Path *.md -Pattern '-\.\w[^.|]*\.->'

# Tìm rgba() trong sơ đồ
Select-String -Path *.md -Pattern 'rect rgba'

# Tìm dấu nháy cong
Select-String -Path *.md -Pattern '[“”]'

# Đếm số sơ đồ
Select-String -Path *.md -Pattern 'mermaid' | Group-Object Filename
```

Sau đó render thử trên https://mermaid.live — dán từng khối, xem có lỗi không.

### Bước 5 — Dựng hình in ấn bằng drawio

Hai đường đi:

**Đường A — Sơ đồ cần chỉnh sửa được (khuyến nghị):**
1. Mở https://app.diagrams.net
2. *Arrange → Insert → Advanced → Mermaid*
3. Dán mã Mermaid → Insert
4. Chỉnh tay: kéo khối, đổi màu, căn khoảng cách
5. Xuất: *File → Export as → PNG* (độ phân giải 300 DPI) hoặc *PDF* (vector, in không vỡ)

**Đường B — Sơ đồ phức tạp cần đẹp hơn Mermaid:**
1. Dùng prompt trong `04-prompt-ve-so-do.md` — mỗi prompt mô tả đủ bố cục, khối, đường nối, quy ước màu
2. Dán vào công cụ AI vẽ hình, hoặc gửi hoạ sĩ
3. Hoạ sĩ/công cụ trả hình → kiểm tra đối chiếu với mã Mermaid gốc (đặc biệt: **đủ khối chưa, đúng chiều mũi tên chưa**)

**Bảng chọn đường đi:**

| Loại sơ đồ | Nên dùng | Lý do |
|---|---|---|
| Sơ đồ phân tầng, ngữ cảnh | Đường B (prompt vẽ) | Cần bố cục đẹp, ít phải sửa lại |
| Sơ đồ phân rã chức năng | Đường A (drawio từ Mermaid) | Nhiều nút, sửa nội dung thường xuyên |
| Sơ đồ tuần tự (sequence) | Đường A | Mermaid sinh chuẩn, canh thời gian tự động |
| Sơ đồ ERD | Đường A | Nhiều đường nối, drawio tự canh |
| Sơ đồ triển khai vật lý | Đường B | Cần biểu tượng thiết bị, khung vùng mạng |
| Sơ đồ trạng thái | Đường A | Đơn giản, Mermaid đủ đẹp |

### Bước 6 — Đẩy vào tài liệu chung

Ba cách, chọn theo công cụ đơn vị đang dùng:

| Công cụ | Cách làm | Lưu ý |
|---|---|---|
| **Word / Google Docs thủ công** | Copy phần chữ → dán; chèn hình đã xuất | Dán dạng "Keep text only" để không mang định dạng lạ |
| **MCP Google Drive / Docs** | Yêu cầu AI Agent: đọc tệp `.md` → tạo tài liệu mới hoặc cập nhật mục tương ứng trên tài liệu có sẵn | Nên chia mỗi mục là một lần gọi để dễ kiểm soát; xác nhận lại vị trí chèn |
| **Git + Markdown** | Commit thẳng tệp `.md`; công cụ như GitHub/GitLab tự render Mermaid | Cách này tốt nhất cho **duy trì lâu dài** vì hình luôn khớp chữ |

**Khuyến nghị:** giữ **nguồn sự thật là Markdown trong Git**, còn bản Word/Google Docs chỉ là **bản xuất để trình ký**. Khi hồ sơ bị hỏi và phải sửa, sửa Markdown rồi xuất lại — không sửa trực tiếp trên Word, vì sẽ mất đồng bộ với sơ đồ.

## 3. Bộ prompt mẫu

### Prompt 3.1 — Khảo sát và đo số liệu

```
Bạn là kỹ sư khảo sát mã nguồn. Nhiệm vụ: đo số liệu THẬT của repo này để lập hồ sơ thiết kế.
KHÔNG được ước lượng hay suy đoán — mọi con số phải từ lệnh đếm thực thi.

Cần đo và báo lại dạng bảng, mỗi dòng ghi rõ: chỉ số | giá trị | lệnh đã dùng:

1. Số dòng mã và số tệp theo từng mô-đun
2. Danh sách mô-đun và trách nhiệm từng mô-đun (đọc pom.xml / build.gradle / package.json)
3. Danh sách phụ thuộc chính kèm phiên bản
4. Số lớp controller, số endpoint — đếm HAI cách: (a) chỉ @GetMapping/@PostMapping..., (b) bao gồm cả khai báo method trong @RequestMapping. Báo cáo cả hai con số và giải thích chênh lệch.
5. Số endpoint nhóm theo tiền tố đường dẫn (@RequestMapping cấp lớp)
6. Số lớp service, số lớp repository, số entity
7. Danh sách entity kèm tên bảng và các cột chính
8. Số bảng dữ liệu (đếm CREATE TABLE trong toàn bộ migration)
9. Số phiên bản migration
10. Danh sách enum nghiệp vụ và giá trị của từng enum
11. Toàn bộ cấu hình tích hợp ngoài: url, port, timeout, tên kho lưu trữ
12. Danh sách chuỗi bảo mật (filter chain) và chính sách từng chuỗi
13. Danh sách tác vụ định kỳ và chu kỳ
14. Cách đóng gói triển khai (Dockerfile, compose)

Chỉ báo cáo, KHÔNG sửa mã nguồn.
```

### Prompt 3.2 — Viết mục mô hình tổng thể

```
Bạn là chuyên gia kiến trúc hệ thống đang viết hồ sơ thuyết minh kỹ thuật để hội đồng thẩm định.

Dữ liệu đầu vào: bảng số liệu đã đo ở bước khảo sát (đính kèm).
Yêu cầu: viết mục "3.1 Mô hình tổng thể" và "3.2 Thuyết minh mô hình tổng thể".

Ràng buộc:
- Mọi con số phải khớp bảng số liệu. Không bịa thêm số.
- Sơ đồ vẽ bằng Mermaid, để trong khối mã Mermaid.
- Bảng thành phần chia BA nhóm: A (thuộc phạm vi hệ thống), B (hạ tầng dùng chung), C (hệ thống ngoài tích hợp). Cột cuối là "Căn cứ" ghi tên tệp nguồn.
- Đánh dấu ✅ cho nội dung xác minh từ mã nguồn, ⚠️ cho suy luận cần xác nhận, 🔒 cho nội dung bảo mật không mô tả chi tiết.
- Người đọc có thể không phải kỹ sư phần mềm: mỗi khối phải giải thích VÌ SAO tồn tại, không chỉ nêu tên.

Cấu trúc bắt buộc:
3.1.1 Định nghĩa (mô tả cái gì, KHÔNG mô tả cái gì)
3.1.2 Sơ đồ ngữ cảnh + một đoạn "Đọc sơ đồ"
3.1.3 Sơ đồ kiến trúc phân tầng
3.1.4 Bảng thành phần ba nhóm
3.1.5 Đặc điểm kiến trúc nổi bật (6–7 điểm, mỗi điểm nêu lợi ích nghiệp vụ)
3.2.1 Căn cứ xây dựng mô hình (4 căn cứ)
3.2.2 → 3.2.6 Thuyết minh từng tầng
3.2.7 Ghi chú về phạm vi hạ tầng dùng chung
```

### Prompt 3.3 — Sinh prompt vẽ sơ đồ

```
Từ các khối mã Mermaid trong các tệp .md dưới đây, hãy sinh ra "prompt vẽ sơ đồ" để dùng cho công cụ AI vẽ hình hoặc gửi hoạ sĩ.

Mỗi prompt phải viết theo cấu trúc:
- Khổ giấy, hướng, phong cách, màu nền, yêu cầu font/tiếng Việt
- BỐ CỤC: chia vùng/khung ra sao
- CÁC KHỐI: liệt kê đầy đủ, mỗi khối có nhãn và ghi chú phụ
- ĐƯỜNG NỐI: từ đâu tới đâu, nhãn gì, kiểu nét (liền/đứt, đầu hở/đặc)
- QUY ƯỚC MÀU: mỗi vùng/nhóm một màu, khối nhấn mạnh nổi bật
- YÊU CẦU KỸ THUẬT: cỡ chữ tối thiểu khi in, không gradient, không cắt nhau, có chú giải

Với sơ đồ tuần tự: đánh số từng bước, chỉ rõ bước nào nằm ngoài khung fragment (phản hồi tức thời) và bước nào nằm trong (xử lý nền).

Với sơ đồ ERD: chỉ vẽ 6–10 thuộc tính chính mỗi thực thể để đọc được khi in, dùng ký hiệu chân vịt, ghi bội số hai đầu.
```

## 4. Danh sách kiểm trước khi ban hành

| # | Hạng mục | Đã làm |
|:--:|---|:--:|
| 1 | Mọi con số trong tài liệu khớp với lệnh đếm thực tế | ☐ |
| 2 | Không còn số liệu ước lượng không có nguồn | ☐ |
| 3 | Mỗi sơ đồ Mermaid render được (đã thử trên mermaid.live) | ☐ |
| 4 | Mỗi khối trong sơ đồ có mặt trong bảng thành phần | ☐ |
| 5 | Bảng thành phần chia đủ ba nhóm A/B/C | ☐ |
| 6 | Có cột "Căn cứ" ghi nguồn cho từng thành phần | ☐ |
| 7 | Đã ghi rõ **ranh giới phạm vi** (ngoài phạm vi gồm những gì) | ☐ |
| 8 | Phần hạ tầng dùng chung được tách bạch khỏi phần nhà thầu làm | ☐ |
| 9 | Thông số địa chỉ/cổng khớp tệp cấu hình triển khai | ☐ |
| 10 | Nội dung bảo mật 🔒 không mô tả chi tiết kỹ thuật | ☐ |
| 11 | Đã có prompt vẽ sơ đồ cho toàn bộ hình cần in | ☐ |
| 12 | Có bản xuất PDF/PNG độ phân giải in (300 DPI hoặc vector) | ☐ |
| 13 | Tên tệp và mục lục đánh số khớp quy định hồ sơ dự án | ☐ |
| 14 | Đã phân biệt rõ "bộ dữ liệu tri thức" và "bộ dữ liệu huấn luyện" | ☐ |
| 15 | Người không chuyên đọc hiểu được mục 3.1 và 3.2 mà không cần hỏi | ☐ |

## 5. Những lỗi thường gặp và cách tránh

| Lỗi | Hậu quả | Cách tránh |
|---|---|---|
| Để AI tự "đoán" số dòng mã, số bảng | Số sai, hội đồng đối chiếu phát hiện | Bắt buộc chạy lệnh đếm, dán kết quả vào ngữ cảnh |
| Viết thuyết minh chỉ liệt kê "cái gì có" | Hồ sơ đọc như bản kiểm kê, không thể hiện năng lực thiết kế | Mỗi mục phải trả lời "vì sao thiết kế như vậy" và "đánh đổi là gì" |
| Trộn phần hạ tầng dùng chung vào phần sản phẩm | Hội đồng hỏi "cái này anh làm hay mua?" | Luôn chia ba nhóm A/B/C, ghi chú rõ tài sản dùng chung |
| Vẽ hình trước rồi viết chữ sau | Sửa nội dung phải vẽ lại; hình và chữ lệch | Sinh Mermaid từ nội dung, hình là **kết quả** của văn bản |
| Dùng từ "huấn luyện" cho RAG | Hiểu nhầm là phải có bộ dữ liệu gán nhãn, hạ tầng huấn luyện | Dùng "bộ dữ liệu tri thức"; nêu rõ **không** fine-tune |
| Chỉ mô tả trạng thái bình thường, bỏ qua lỗi | Hội đồng hỏi "khi dịch vụ AI chết thì sao?" | Mỗi phân hệ phải có mục dự phòng / xử lý lỗi |
| Không nêu thời gian chờ, ngưỡng retry | Không chứng minh được tính vận hành được | Có bảng tham số vận hành ở mục vật lý |
| Sơ đồ quá nhiều nút | In A3 không đọc được | Chia nhỏ; chi tiết đẩy xuống tài liệu phụ lục |

## 6. Cấu trúc thư mục chuẩn

```
docs/system-design/
├── README.md                  ← mục lục, quy ước ký hiệu, bảng số liệu nền
├── 01-mo-hinh-tong-the.md     ← 3.1 + 3.2 (mô hình tổng thể và thuyết minh)
├── 02-mo-hinh-logic.md        ← 3.3 (phân rã chức năng, ERD, luồng xử lý)
├── 03-mo-hinh-vat-ly.md       ← 3.4 (vùng mạng, cổng, triển khai, vận hành)
├── 04-prompt-ve-so-do.md      ← prompt dựng hình in ấn
├── 05-<phần-nghiệp-vụ>.md     ← phụ lục chuyên đề (công nghệ, dữ liệu)
└── 06-quy-trinh-lap-ho-so.md  ← tệp này (cách làm, để tái lập)
```

**Quy ước số thứ tự tệp** theo đúng thứ tự mục trong hồ sơ dự án, để khi nộp chỉ cần ghép theo thứ tự tên tệp.
