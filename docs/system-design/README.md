# Hồ sơ thiết kế hệ thống — Hệ thống Trợ lý ảo AI (NGNAI Core Service)

> Bộ tài liệu thuyết minh phục vụ mục **"3. Hệ thống trợ lý ảo phục vụ công tác Đảng"** trong hồ sơ dự án:
> *3.1 Mô hình tổng thể — 3.2 Thuyết minh mô hình tổng thể — 3.3 Mô hình lô-gíc — 3.4 Mô hình vật lý của hệ thống*.

## Cấu trúc tài liệu

| Mục hồ sơ | Tệp | Nội dung |
|---|---|---|
| 3.1 Mô hình tổng thể | `01-mo-hinh-tong-the.md` | Sơ đồ ngữ cảnh + sơ đồ khối phân tầng + bảng thành phần |
| 3.2 Thuyết minh mô hình tổng thể | `01-mo-hinh-tong-the.md` | Giải thích vai trò từng khối, căn cứ thiết kế |
| 3.3 Mô hình lô-gíc | `02-mo-hinh-logic.md` | Phân rã phân hệ chức năng, mô hình dữ liệu lô-gíc, luồng xử lý |
| 3.4 Mô hình vật lý | `03-mo-hinh-vat-ly.md` | Vùng mạng, địa chỉ, cổng, container, luồng lưu lượng |
| Phần trợ lý ảo (phụ lục) | `05-phan-tro-ly-ao.md` | Công nghệ áp dụng + bộ dữ liệu tạo lập/huấn luyện trợ lý ảo |
| Prompt vẽ sơ đồ | `04-prompt-ve-so-do.md` | Prompt chi tiết để dựng hình in ấn (A3/A2) |
| Quy trình lập hồ sơ | `06-quy-trinh-lap-ho-so.md` | Cách làm 6 bước, prompt mẫu, danh sách kiểm trước khi ban hành |

## Cách sử dụng

- **Phần chữ**: copy trực tiếp từ các tệp `.md` sang Word.
- **Phần sơ đồ**: các khối mã Mermaid render được trên https://mermaid.live, GitHub, GitLab, VS Code (Markdown Preview Mermaid Support), Notion.
- **Dựng hình chỉnh sửa được**: dán mã Mermaid vào https://app.diagrams.net → *Arrange → Insert → Advanced → Mermaid*, rồi tinh chỉnh bằng tay.
- **Muốn hình in ấn đẹp**: dùng `04-prompt-ve-so-do.md`, dán prompt vào công cụ AI vẽ hình hoặc gửi hoạ sĩ.
- **Muốn tái lập cho hệ thống khác**: đọc `06-quy-trinh-lap-ho-so.md` — quy trình 6 bước, bộ prompt mẫu và danh sách kiểm 15 mục.

## Quy ước đánh dấu

| Ký hiệu | Ý nghĩa |
|---|---|
| ✅ | Đã xác minh trực tiếp trong mã nguồn / tệp cấu hình của `core-service` |
| ⚠️ | Suy luận từ cấu hình, **cần cán bộ vận hành xác nhận lại** trước khi ban hành |
| 🔒 | Thuộc phạm vi bảo mật / hạ tầng, không mô tả chi tiết trong hồ sơ này |

## Số liệu nền dùng trong hồ sơ (đo tại thời điểm lập)

| Chỉ số | Giá trị | Nguồn |
|---|---|---|
| Ngôn ngữ / nền tảng | Java 25 · Spring Boot 4.0.6 | `pom.xml` ✅ |
| Kiến trúc mã nguồn | Maven đa mô-đun: `core`, `common` | `pom.xml` ✅ |
| Quy mô mã Java (mô-đun `core`) | ~29.000 dòng, 413 tệp | đo trực tiếp ✅ |
| Số điểm cung cấp API | 228 ánh xạ endpoint, 35 lớp controller | đo trực tiếp ✅ |
| Số lớp nghiệp vụ | 40 lớp service | đo trực tiếp ✅ |
| Số bảng cơ sở dữ liệu | 25 bảng | 36 migration Flyway ✅ |
| Số phiên bản migration | 36 (V1 → V36) | `db/migration` ✅ |
| Cơ sở dữ liệu | PostgreSQL | `application.yml` ✅ |
| Bộ nhớ đệm | Redis | `application.yml` ✅ |
| Lưu trữ tệp | MinIO (S3-compatible), 3 kho | `application.yml` ✅ |
| Dịch vụ AI ngoài | RAG service + Ingestion service | `application.yml` ✅ |
| Giám sát | Prometheus + Grafana + Loki + Alertmanager | `monitoring/` ✅ |
| Đóng gói | Docker image `eclipse-temurin:25-jre-alpine`, chạy non-root | `core/Dockerfile` ✅ |

## Phạm vi

- **Trong phạm vi**: toàn bộ `core-service` — lớp trung gian nghiệp vụ giữa hai cổng giao diện (người dùng và quản trị) với các dịch vụ AI; các tích hợp với RAG service, Ingestion service, MinIO, OTP/LDAP.
- **Ngoài phạm vi**: mã nguồn hai cổng giao diện (Frontend người dùng, Frontend quản trị) do đơn vị khác phát triển — hồ sơ chỉ mô tả **hợp đồng giao tiếp**; phần lõi mô hình ngôn ngữ (LLM) và vector store nằm trong RAG service — hồ sơ mô tả ở mức **sử dụng qua API**.
