# AGENTS.md — core-service

Hướng dẫn cho AI agents làm việc trong repo `core-service`.

## Tech stack
- **Spring Boot 4.0.6** + **Java 25** (Temurin 25)
- **Maven** multi-module: `core` (main), `common` (shared)
- **PostgreSQL** + Flyway migrations (`core/src/main/resources/db/migration/`)
- **Redis** cache, **MinIO** object storage
- **Spring Security** OAuth2 Resource Server + JWT (Nimbus JOSE)
- **MapStruct** + **Lombok** (annotation processing qua maven-compiler-plugin)
- **Springdoc OpenAPI** cho API docs

## Build & run
```bash
# Build full (annotation processing cần chạy đầy đủ)
./mvnw clean install -DskipTests

# Compile chỉ core module
./mvnw clean compile -pl core -am

# Run
./mvnw spring-boot:run -pl core
```

> **Lưu ý pom.xml:** `core/pom.xml` dùng `maven-compiler-plugin` với `<source>${java.version}</source>` (25) và annotationProcessorPaths cho Lombok + MapStruct. Không revert về `<source>1.8</source>`.

## Coding conventions
- **Package:** `ai.{controller,service,repository,entity,dto,mapper,security,aspect,configuration,util,enums}`
- **DTO:** `ai.dto.own.request` (incoming), `ai.dto.own.response` (outgoing), `ai.dto.own.request.filter` (filter DTO extends `PageableFilterDto`)
- **Entity:** `ai.entity.postgres` (JPA), `ai.entity.postgres.embeddable` (`AuditEmbed`)
- **Lombok:** `@RequiredArgsConstructor` + `@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)` cho service/controller
- **Mapper:** MapStruct `@Mapper(componentModel = "spring")` extends `GeneralMapper` (helper audit fields)
- **Security:** `@PreAuthorize("@perm.canAccess(...)")` SpEL cho RBAC; `@PreAuthorize("@adminAccessGuard.isAllowed()")` cho whitelist
- **Audit:** `@Audited(action, resource, resourceIdExpression, description)` annotation → `AuditAspect` ghi log async
- **Response:** `ApiResponseModel<T>` wrapper (status, message, count, data)
- **Pagination:** `PageableFilterDto` (pageNumber, pageSize, sortBy, sortDir), `CustomPairModel<Long, List<>>` cho list response
- **Schema DB:** Flyway là nguồn quản lý DUY NHẤT — `ddl-auto: none`. `V1__init_schema.sql` chứa CREATE TABLE đầy đủ; mọi thay đổi schema mới phải thêm migration `V{n}__desc.sql`. KHÔNG revert `ddl-auto` về `update`

## Security architecture
- **Filter chains (SecurityConfig):**
  - `@Order(0)` `/public/**` — permitAll (share link public, settings public). `ShareLinkAuthFilter` xác thực token.
  - `@Order(1)` `/actuator/**` — health/info permitAll, còn lại basic auth
  - `@Order(2)` `/auth/**` — login/introspect permitAll, select-org authenticated
  - `@Order(3)` `/admin/**`, `/user/**`, `/category/**` — authenticated (JWT)
- **JWT:** `CustomJwtDecoder` verify token qua `AuthService#introspect`. Claims: `user_id`, `org_id`, `sub` (username), `token_type`
- **JwtUtil:** thread-local `SecurityContextHolder` → `getUserId()`, `getOrgId()`, `getUserName()`
- **API Key filters:** `DataIngestionApiKeyFilter`, `AttachmentApiKeyFilter` — cho integration endpoints (webhook, presigned)
- **Account lock:** `UserEntity.loginAttempts` + `lockedUntil` (config `security.maxLoginAttempts`, `security.accountLockDuration`)

## Key patterns
- **Ownership check:** `TopicService.validateTopicOfUser(topicId, userId)`, `NoteBookService.validateNoteBookOfUser(...)` — throw `PERMISSION_DENIED` nếu không phải owner
- **Shared methods (no ownership):** thêm overload `*Shared` (vd `getEntityByIdShared`, `getSourcesShared`) cho public access flow — **không sửa** method cũ
- **Source flow:** Topic/Notebook source → MinIO upload → ingestion service (vector) → callback/poll → `SystemEventType` SSE event
- **Xoá resource có bảng nối `*_messages` (Topic/Notebook/Draft):** phải xoá con **tường minh** trước khi xoá cha — feedback history → `*MessagesRepository` → `*VersionRepository`/source → share links → resource. Bảng nối (`topic_messages`/`notebook_messages`/`draft_messages`) có FK `NOT NULL` và **không** `ON DELETE CASCADE`, nên chỉ `deleteById(cha)` là **không đủ** (dù entity cha có khai báo `@OneToMany(cascade = ALL)` thì vẫn phải đảm bảo collection đó tồn tại, xem `TopicEntity.topicMessages`).
- **Delete queue:** `deleteStatus` (ACTIVE/PENDING_DELETE/DELETE_FAILED) + scheduler retry
- **Auto-ingestion retry:** `DataIngestionAutoImportScheduler` quét thư mục input → move sang `.processing` → `ingestLocalFile` → move về input (retry) hoặc sang `.failed` (dừng hẳn). Khi đẩy RAG FAILED, record FAILED cũ được **tái sử dụng** (tìm theo `name + parent + owner + org + fromSource + accessLevel`) để **tránh trùng lắp DB record**; retry đếm qua `retryCount` trong entity, giới hạn bởi config `auto-ingestion.max-retry-attempts` (mặc định 3, đặt 0 để không retry).
- **Auto-ingestion allowed extensions:** file có extension không nằm trong `auto-ingestion.allowed-extensions` (mặc định txt/pdf/docx/html/htm/md/csv) bị **bỏ qua hoàn toàn ngay trong filter** (không move, không tạo record DB, không gọi RAG) để tránh loop lỗi với file RAG không hỗ trợ (vd `.DS_Store`).
- **Ingestion status sync fallback (chống poll vô hạn):** scheduler đồng bộ trạng thái (mỗi phút) phân loại lỗi từ `getJobStatus`: **404 job not found** → đánh dấu `FAILED` **ngay** (lỗi vĩnh viễn); lỗi tạm thời liên tiếp ≥ `maintenance.max-status-sync-failures` (5) → `FAILED`; job kẹt non-final > `maintenance.max-status-stale-minutes` (180) → `FAILED`. Bộ đếm `statusSyncFailureCount` reset khi đọc status thành công. Retry thủ công: `POST /user/data-ingestion/{id}/ingestion/retry`, `POST /user/data-ingestion/{id}/ingestion/redo` (làm lại **mọi** trạng thái, không xóa DB/MinIO) và `POST /user/notebooks/{noteBookId}/sources/{sourceId}/ingestion/retry`. Source-guide cũng có chốt tương tự qua `summary_processing_started_at`. Xem `docs/ingestion-status-fallback.md`.
- **Purge RAG trước khi nộp lại (chống nhân đôi vector):** trước khi retry/redo/auto-import đẩy lại file lên RAG, phải gọi `ingestionService.deleteFileRag(dataIngestionId)` (best-effort: lỗi chỉ `log.warn`, **không** chặn retry) — vì DB có thể ghi `FAILED` (job rớt callback) trong khi Qdrant **đã có vector hoàn chỉnh**, nộp lại sẽ tạo vector trùng. Helper `DataIngestionService#purgeRagFileBestEffort(entity, context)` chỉ gọi RAG khi record đã có `jobId`; luồng notebook dùng `deleteFileNotebook` trong `retrySourceIngestion`. **Khác biệt `retryIngestion` vs `redoIngestion`:** `redo` chạy ở **mọi** trạng thái (kể cả `COMPLETED`) và reset nhiều hơn (`jobId`, `CREATED`, `ingestionError`, cả 2 bộ đếm), còn `retry` **chỉ chạy khi `FAILED`** và chỉ reset `statusSyncFailureCount` (giữ `retryCount` vì dùng chung ngân sách `max-delete-retries`) — cả hai đều **phải** reset `statusSyncFailureCount` để job mới không bị scheduler đánh `FAILED` ngay ở lỗi tạm thời đầu tiên.

## Secrets & cấu hình môi trường
- `application.yml` dùng placeholder `${ENV_VAR:default}` cho secrets: `DB_PASSWORD`, `REDIS_PASSWORD`, `JWT_SECRET_KEY`, `OTP_API_KEY`, `MINIO_ACCESS_KEY/SECRET_KEY`, `ATTACHMENT_API_KEY`, `DATA_INGESTION_API_KEY`, callback secrets, `LOKI_PASSWORD`, `ACTUATOR_USER_PASSWORD`.
- Mặc định giữ giá trị dev cũ để không phá local flow; **production bắt buộc đặt env riêng**.
- CORS: `security.allowed-origins` (AppProperties.Security) — rỗng = cho phép tất cả (dev); production liệt kê domain FE (hỗ trợ wildcard pattern).

## Modules
- `core/` — toàn bộ business logic, REST API
- `common/` — shared util (`ai.util`)

## Testing
- Hiện chưa có unit test convention rõ ràng. Manual test qua Postman/Swagger UI (`/swagger-ui/**`)
- Swagger UI public: `/swagger-ui/**`, `/v3/api-docs/**` (permitAll)

## Tính năng đã có
- Auth (local + LDAP/OTP), RBAC (org/role/permission), audit log
- Topic/Notebook (CRUD, sources, RAG chat SSE), Note, Draft (AI soạn thảo + version)
- Data ingestion (upload, folder, MinIO, ingestion pipeline, scheduler, **auto-import từ thư mục với retry tự động**)
- Dashboard (admin global + user personal), Reports (activity/user/data/comprehensive + CSV export)
- System settings (admin + public), System health, LDAP import/sync
- **Share link public** (Topic/Notebook read-only) — xem `docs/share-link-feature.md`
- **Quick Prompt Template** (prompt mẫu cho chat Topic/NotebookLM — SYSTEM global + USER cá nhân) — xem `docs/prompt-template-feature.md`
- **Upload config** (rào chắn upload file: số lượng file/lần, dung lượng mỗi file, loại file, tổng source notebook) — xem `docs/upload-config-feature.md`
- **Tối ưu prompt AI** (sinh tiêu đề, rolling summary, source-guide summary — chống reasoning model trả kèm phần suy luận/sai ngôn ngữ) — xem `docs/ai-prompt-optimization.md`
- **Cơ chế dự phòng đồng bộ trạng thái ingestion** (phân loại 404 vs lỗi tạm thời, chống poll vô hạn, retry thủ công) — xem `docs/ingestion-status-fallback.md`
- **Gợi ý câu hỏi cho ô chat (ask-autocomplete)** — sinh qua **đường ống completion chung của RAG** (không có client LLM riêng), có Redis cache + semaphore chống lạm dụng — xem `docs/ai-question-autocomplete.md`
- **Xuất bản soạn thảo ra file Word** — `GET /user/drafts/{draftId}/export/docx` (FE chỉ cần `draftId`; `session_id`/`format_standard` suy ra từ draft, proxy file nhị phân từ RAG)

## Prompt AI & sinh văn bản
- Prompt tập trung tại `ai/constant/AiPromptTemplates.java` (tiêu đề, rolling summary, gợi ý câu hỏi); source-guide instruction ở `NotebookSourceSummaryConfig`.
- Làm sạch output LLM bằng `ai/util/AiTextSanitizer.java` (bỏ `<thinking>`, nhãn `Title:`/`Summary:`, câu dẫn, dấu nháy, đuôi bịa thêm) — **luôn sanitize trước khi lưu DB**.
- Ngân sách input/output đọc từ System Settings: `ai.title.maxInputChars` (2000), `ai.summary.maxInputChars` (12000), `ai.summary.maxWords` (300).
- Tác vụ phụ trợ force `temperature = 0.2` (tất định) thay vì dùng `ai.temperature` của chat.
- Rolling summary: checkpoint chỉ tiến tới tin nhắn cuối **thực sự** được đưa vào prompt (phần bị cắt theo ngân sách sẽ được tóm tắt ở lần chạy sau).
- Source-guide summary có vòng đời `PROCESSING → COMPLETED/FAILED` (cột `summary_status`, `summary_retry_count`, `summary_error`, migration `V32`); tối đa 5 lần retry (setting `ai.sourceGuide.maxRetryAttempts`) rồi dừng để tránh poll vô hạn; GET trả `not_found` thì re-trigger POST; callback `failed`/summary rỗng đều tăng retry; API regenerate `POST /user/notebooks/{noteBookId}/sources/{sourceId}/source-guide/regenerate` reset retry và force regenerate.
- Clamp độ dài đầu ra LLM: title 15 từ (~105 ký tự), summary theo `ai.summary.maxWords` × ~7 ký tự/từ — cắt tại ranh giới từ, chống summary phình to dần.

## Gợi ý câu hỏi cho ô chat (ask-autocomplete)
- Endpoint `POST /user/ai/suggestions` (`AiSuggestionUserController` → `AiSuggestionService`) — sinh gợi ý câu hỏi theo prefix người dùng đang gõ.
- **Dùng chung đường ống sinh text của hệ thống**: `AiSuggestionService` → `RagService.generalQuestionsRaw()` → `RagApiService.general(dto, timeout)` → `POST /generate/v1/chat/completions_simple`. **KHÔNG có LLM client riêng** — model do RAG service quyết định.
- `RagService.generalQuestionsRaw` tái dùng `buildSimpleCompletionRequest` + `applyAiSettings` (temperature tất định 0.2) như title/summary; phần trích `choices[0].message.content` tách thành helper `extractCompletionContent` dùng chung.
- Config ở **System Settings** (nhóm AI, seed bởi `V36`), key/default khai báo ở `ai/constant/AiSuggestionConfig.java`. Chỉnh nóng không cần deploy.
- **`ai.suggestion.model` rỗng = dùng chung `ai.model`. Khi RAG có model nhỏ hơn, chỉ cần điền key này — core-service không phải sửa code.** Đây là lý do chính config nằm ở DB thay vì YAML.
- `ai.suggestion.timeoutSeconds` (mặc định 15) giới hạn thời gian chờ riêng — RAG client có read-timeout 360s không phù hợp cho autocomplete.
- **Mọi gợi ý trả về PHẢI bắt đầu bằng chính xác prefix** (FE thay thế text = true completion); prefix dài quá `maxPrefixChars` bị cắt lấy phần **đuôi**.
- **Best-effort, không bao giờ trả 5xx**: toàn bộ `suggest()` bọc `try/catch` (không chỉ quanh lời gọi model — Redis/System Setting cũng nằm trong đó). Cache Redis là **optional**: Redis down chỉ mất phần tăng tốc, gợi ý vẫn sinh bình thường. Prefix < `minPrefixChars` → trả rỗng, không gọi model.
- Chống lạm dụng 3 lớp: guard độ dài prefix → Redis cache theo `prefix|language` (TTL 20 phút, hằng số trong `RedisCacheConfig` vì lý do vòng lặp khởi tạo) → semaphore `maxConcurrentRequests` (hết permit thì fail fast).
- Parse bằng `objectMapper.readTree` với fallback tách theo dòng + bỏ code fence; lọc bỏ gợi ý không khớp prefix, dedupe không phân biệt hoa/thường.
- Xem `docs/ai-question-autocomplete.md`.

## Upload config (rào chắn upload file)
- Cấu hình giới hạn upload theo từng loại (Topic/Notebook/Draft/Data-Ingestion) lưu trong **System Settings DB** (group `UPLOAD`, `isPublic=true`), đọc qua `UploadConfigService` (`ai/service/UploadConfigService.java`) với default fallback hằng số.
- Keys: `upload.{topic|notebook|draft|dataIngestion}.{maxFileCount|maxFileSizeMb|allowedFileTypes}` + `upload.notebook.maxTotalSources`. **Quy ước: value = 0 → unlimited.**
- Rào chắn áp dụng trong: `TopicSourceService.uploadSources`, `NoteBookSourceService.addFileSources`, `DraftSourceService.uploadSources`, `DataIngestionService.uploadDataIngestion` (validate count + per-file size/type; notebook thêm validate tổng source).
- Error codes: `FILE_COUNT_EXCEEDED` (1197), `TOTAL_SOURCES_EXCEEDED` (1198), `INVALID_UPLOAD_TYPE` (1199); tái dùng `FILE_SIZE_EXCEEDED`/`FILE_TYPE_NOT_ALLOWED`.
- FE đọc config: `GET /user/upload-config/{type}` hoặc `GET /user/upload-config` (JWT authenticated) + `/public/settings/map` (public, `isPublic=true`).
- Data-Ingestion upload nhận **nhiều file** (`MultipartFile[] files`), trả `List<DataIngestionResponseDto>`.
- Giới hạn cứng HTTP `spring.servlet.multipart.max-file-size=100MB` vẫn chặn file >100MB trước khi vào controller — nếu muốn unlimited thật sự >100MB phải nâng cấp cấu hình multipart.

## Monitoring (Prometheus + Grafana + Loki + Alertmanager)
- Stack chạy qua `monitoring/docker-compose.yml` (app + metrics + logs + alerts)
- Prometheus scrape app qua `host.docker.internal:${PROMETHEUS_APP_PORT:-8080}`, basic auth `monitor/changeme` (dev)
- Alert rules Prometheus: `monitoring/prometheus/rules/core-service.yml` (app down, 5xx, p95, heap)
- Alertmanager: `monitoring/alertmanager/alertmanager.yml` (receivers TODO khi cần email/Slack)
- Grafana alert qua UI (provisioning file không hoạt động trên Grafana 13)
- **Dashboard đọc thẳng PostgreSQL** (`core-service-data`, uid `core-service-data`): số liệu nghiệp vụ (topic/notebook/draft + message theo thời gian) lấy trực tiếp từ bảng thật thay vì metric. Datasource `postgres-core` provision trong `monitoring/grafana/provisioning/datasources/datasource.yml`, biến `DB_*` khai báo ở `monitoring/.env` + `environment:` của service `grafana`. Xem `docs/grafana-postgres-dashboard.md`.
- **Migration V37** thêm `idx_message_created_at` + `idx_message_type_created_at` — bắt buộc cho panel time series (V1 không có index nào trên `message.created_at`, trước V37 mọi query đều seq scan).
- **Giám sát UP/DOWN đa máy chủ** bằng `blackbox_exporter` (`monitoring/blackbox/`) — MỘT exporter duy nhất probe mọi service trong LAN, KHÔNG cài gì trên các máy chủ khác. Target khai báo ở `monitoring/prometheus/targets/servers.yml` (`file_sd_configs`, sửa **không cần restart**). Dashboard `uid=blackbox-targets`. Alert `BlackboxTargetDown`/`BlackboxHttpDownPortOpen`/`BlackboxExporterDown` thay `CoreServiceDown`/`CoreServiceHealthDown` (đã xoá để tránh trùng nguồn up/down). Retention Prometheus 90d. Xem `docs/blackbox-monitoring.md`. **ĐÃ BỎ** agent Node.js ghi PostgreSQL (`health-agent/`) — lý do: cần credential DB trên từng server, không phát hiện được agent chết, và fallback TCP che giấu lỗi app (HTTP 503 nhưng port mở vẫn báo UP).

## Quét lỗ hổng bảo mật (OWASP Dependency-Check)
- `./mvnw dependency-check:aggregate` (hoặc `./mvnw -Psecurity-scan verify -DskipTests`) → report ở `target/dependency-check-report.{html,json,sarif}`
- **Dùng `aggregate`, KHÔNG dùng `check`**: `check` chạy theo từng module nên gọi từ root sẽ bỏ qua module con; `aggregate` gom cả reactor vào 1 report. Bắt buộc `<inherited>false</inherited>`.
- **Không bind vào lifecycle mặc định** — chỉ chạy qua profile `security-scan` hoặc gọi trực tiếp, tránh làm `mvn install` chậm bất ngờ khi chưa có NVD cache.
- Đặt env `NVD_API_KEY` trước khi quét (pom đọc qua `nvdApiKeyEnvironmentVariable`, KHÔNG hardcode key).
- Analyzer đã tắt: `knownExploitedEnabled` (CISA feed 403), `ossindexAnalyzerEnabled` (401 thiếu tài khoản, chậm 145s), `assemblyAnalyzerEnabled` (không có `dotnet`).
- ⚠️ **Bẫy tên tham số**: `cisaAnalyzerEnabled` KHÔNG tồn tại (đúng là `knownExploitedEnabled`); `ossIndexAnalyzerEnabled` cũng sai (đúng là `ossindexAnalyzerEnabled`). Tham số sai chỉ gây WARNING rồi bị bỏ qua → analyzer vẫn chạy.
- ⚠️ **Report nhiều false-positive**: NVD gán CPE theo cấp project (`vmware:spring_framework`), nên CVE của `spring-jms` bị gắn cho `spring-core`. **Nhưng không phải mọi CVE "gán sai artifact" là FP** — phải `jar tf` kiểm tra class bị lỗi có thật trong jar không.
- Suppression ở `dependency-check-suppressions.xml` (mỗi rule cần `<notes>` + `<until>`). Rule dư → plugin log `Suppression Rule had zero matches`, xoá đi.
- **Trạng thái 2026-11-05: 0 CVE / 135 dependency** (trước là 197 CVE). Đã nâng Boot 4.0.9, SBA 4.1.4, httpclient5 5.6.4, httpcore5 5.4.3, swagger-ui 5.34.1.
- ⚠️ **Pin cứng version trong module pom sẽ CHẶN BOM nâng cấp** — `spring-integration-file` từng pin 7.0.5 khiến 14 CVE quay lại khi nâng Boot. Khi BOM đã vượt qua version pin thì **xoá pin**.
- ⚠️ **`kotlin-stdlib-common` từ Kotlin 2.x không có file jar** (metadata-only) → ép version sẽ fail build; phải `exclude` khỏi `okio-jvm`.
- CI: `.github/workflows/security-scan.yml` (push đổi pom, PR, cron thứ Hai hàng tuần, upload SARIF + artifact).
- Chi tiết: `docs/security-scan-owasp.md`.

## Khi thêm tính năng mới
1. Thêm error codes vào `ApiResponseStatus` (theo dải số tương ứng, comment section header)
2. Thêm enum nếu cần (`ai.enums`)
3. Tạo entity + repository (ddl-auto=update tự sinh, nhưng thêm Flyway migration nếu cần control)
4. Tạo DTOs (`ai.dto.own.request/response`)
5. Tạo mapper (MapStruct, extends `GeneralMapper`)
6. Tạo service (Lombok `@RequiredArgsConstructor`, `@FieldDefaults PRIVATE FINAL`)
7. Tạo controller (`/admin/*` hoặc `/user/*` hoặc `/public/*`)
8. Decorate service methods với `@Audited` nếu cần audit
9. Cập nhật `SecurityConfig` nếu thêm path pattern mới
10. Cập nhật docs (`docs/` + file này nếu cần)