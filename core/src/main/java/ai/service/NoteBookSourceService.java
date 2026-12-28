package ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import ai.AppProperties;
import ai.annotation.Audited;
import ai.constant.NotebookSourceSummaryConfig;
import ai.dto.outer.ingestion.response.IngestionStatusResponseDto;
import ai.dto.outer.ingestion.response.IngestionSummaryResponseDto;
import ai.dto.outer.ingestion.response.IngestionUploadResponseDto;
import ai.dto.outer.rag.request.RagSourceGuideRequestDto;
import ai.dto.outer.rag.response.RagSourceGuideResponseDto;
import ai.dto.own.request.NoteBookSourceAddFilesRequestDto;
import ai.dto.own.request.NoteBookSourceAddNotesRequestDto;
import ai.dto.own.request.NoteBookSourceAddTextRequestDto;
import ai.dto.own.response.NoteBookSourceDownloadData;
import ai.dto.own.response.NoteBookSourceJobStatusResponseDto;
import ai.dto.own.response.NoteBookSourcePresignedUrlResponseDto;
import ai.dto.own.response.NoteBookSourceResponseDto;
import ai.entity.postgres.NoteBookEntity;
import ai.entity.postgres.NoteBookSourceEntity;
import ai.entity.postgres.NoteEntity;
import ai.enums.ApiResponseStatus;
import ai.enums.AuditAction;
import ai.enums.AuditResource;
import ai.enums.DataIngestionDeleteStatus;
import ai.enums.DataScope;
import ai.enums.SystemEventSource;
import ai.enums.SystemEventType;
import ai.enums.UploadType;
import ai.exception.AppException;
import ai.exception.IngestionServiceException;
import ai.mapper.NoteBookSourceMapper;
import ai.model.CustomPairModel;
import ai.repository.NoteBookSourceRepository;
import ai.service.api.RagApiService;
import ai.util.AiTextSanitizer;
import ai.util.JwtUtil;
import io.micrometer.core.annotation.Counted;
import io.micrometer.core.annotation.Timed;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;

@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Service
@Slf4j
public class NoteBookSourceService {
    static final int DEFAULT_PRESIGNED_EXPIRY_SECONDS = 900;
    static final int SOURCE_GUIDE_SYNC_BATCH_SIZE = 50;
    /** Ngôn ngữ mặc định cho summary source-guide khi chưa cấu hình {@code system.language}. */
    static final String DEFAULT_SUMMARY_LANGUAGE = "vi";
    /** Độ dài tối đa của chuỗi lỗi lưu vào {@code summary_error} (tránh ghi payload khổng lồ vào DB). */
    static final int MAX_SUMMARY_ERROR_LENGTH = 1000;

    NoteBookSourceRepository noteBookSourceRepository;
    NoteBookSourceMapper noteBookSourceMapper;
    NoteBookService noteBookService;
    NoteService noteService;
    MinioService minioService;
    IngestionService ingestionService;
    RagApiService ragApiService;
    AppProperties appProperties;
    SystemEventSseService systemEventSseService;
    OrganizationService organizationService;
    UserService userService;
    UploadConfigService uploadConfigService;
    SystemSettingService systemSettingService;

    /**
     * Lấy danh sách source của notebook theo page. Kết quả trả về bao gồm tổng số lượng source và list source theo page yêu cầu
     * @param noteBookId
     * @param page
     * @param size
     * @return
     */
    public CustomPairModel<Long, List<NoteBookSourceResponseDto>> getSources(UUID noteBookId, int page, int size) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        return getSourcesShared(noteBookId, page, size);
    }

    /**
     * Lấy sources cho public share link flow — <b>không kiểm tra ownership</b>.
     */
    public CustomPairModel<Long, List<NoteBookSourceResponseDto>> getSourcesShared(UUID noteBookId, int page, int size) {
        Page<NoteBookSourceEntity> result = noteBookSourceRepository.findByNoteBookId(noteBookId, PageRequest.of(page, size));
        return new CustomPairModel<>(result.getTotalElements(),
                result.getContent().stream().map(noteBookSourceMapper::entityToResponseDto).toList());
    }

    public List<NoteBookSourceResponseDto> getAllSources(UUID noteBookId) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        List<NoteBookSourceEntity> result = noteBookSourceRepository.findByNoteBookId(noteBookId);
        return result.stream().map(noteBookSourceMapper::entityToResponseDto).toList();
    }
    
    /**
     * Thêm source cho notebook từ file upload. Mỗi file sẽ được tạo thành một source riêng biệt. Trường hợp request có nhiều file, hệ thống sẽ xử lý song song để tối ưu thời gian ingestion. Kết quả trả về là list source đã được tạo tương ứng với các file đã upload.
     * @param noteBookId
     * @param requestDto
     * @return
     */
    public List<NoteBookSourceResponseDto> addFileSources(UUID noteBookId, NoteBookSourceAddFilesRequestDto requestDto) {
        UUID userId = JwtUtil.getUserId();
        UUID orgId = JwtUtil.getOrgId();
        noteBookService.validateNoteBookOfUser(noteBookId, userId);

        MultipartFile[] files = requestDto == null ? null : requestDto.getFiles();
        List<MultipartFile> validFiles = Arrays.stream(files == null ? new MultipartFile[0] : files)
                .filter(file -> file != null && !file.isEmpty())
                .toList();

        if (validFiles.isEmpty()) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_PAYLOAD_REQUIRED);
        }

        // Rào chắn upload: giới hạn số lượng file mỗi lần upload + tổng số source của notebook
        uploadConfigService.validateFileCount(UploadType.NOTEBOOK, validFiles.size());
        long currentSourceCount = noteBookSourceRepository.countByNoteBookId(noteBookId);
        uploadConfigService.validateTotalSources(UploadType.NOTEBOOK, currentSourceCount, validFiles.size());

        int poolSize = Math.min(validFiles.size(), Math.max(1, Runtime.getRuntime().availableProcessors()));
        ExecutorService executorService = Executors.newFixedThreadPool(poolSize);

        try {
            List<CompletableFuture<NoteBookSourceResponseDto>> futures = validFiles.stream()
                    .map(file -> CompletableFuture.supplyAsync(
                        () -> uploadSingleFileAndAttach(noteBookId, file, userId, orgId),
                            executorService))
                    .toList();

            return futures.stream().map(future -> {
                try {
                    return future.join();
                } catch (CompletionException exception) {
                    throw unwrapCompletionException(exception);
                }
            }).toList();
        } finally {
            executorService.shutdown();
        }
    }

    /**
     * Thêm source cho notebook từ text input. Trường displayName là không bắt buộc, nếu người dùng không cung cấp thì hệ thống sẽ tự động tạo displayName theo format "text-source-{8 ký tự random}". Kết quả trả về là source đã được tạo tương ứng với text đã nhập.
     * @param noteBookId
     * @param requestDto
     * @return
     */
    @Transactional
    public NoteBookSourceResponseDto addTextSource(UUID noteBookId, NoteBookSourceAddTextRequestDto requestDto) {
        UUID userId = JwtUtil.getUserId();
        UUID orgId = JwtUtil.getOrgId();
        noteBookService.validateNoteBookOfUser(noteBookId, userId);

        // Rào chắn upload: giới hạn tổng số source của notebook
        long currentSourceCount = noteBookSourceRepository.countByNoteBookId(noteBookId);
        uploadConfigService.validateTotalSources(UploadType.NOTEBOOK, currentSourceCount, 1);

        String textContent = normalizeText(requestDto.getTextContent());
        String textDisplayName = normalizeText(requestDto.getDisplayName());

        String displayName = textDisplayName != null
                ? textDisplayName
                : "text-source-" + UUID.randomUUID().toString().substring(0, 8);

        if (noteBookSourceRepository.existsByNoteBookIdAndDisplayNameAndSourceType(
                noteBookId,
                displayName,
                NoteBookSourceEntity.SourceType.TEXT)) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_ALREADY_EXISTS);
        }

        // Để đảm bảo tính nhất quán và dễ dàng quản lý file, tất cả source dù là file upload hay text input đều sẽ được lưu dưới dạng file trên MinIO. Đối với text input, hệ thống sẽ tạo một file tạm thời chứa nội dung text, sau đó upload file này lên MinIO và lưu đường dẫn file vào database. Cách làm này giúp đồng nhất cách thức lưu trữ và xử lý các source notebook, đồng thời tận dụng được các tính năng của MinIO như quản lý lifecycle, bảo mật truy cập, v.v.
        String objectPath = uploadTemporaryTextFileAndStore(
            noteBookId,
            userId,
            displayName,
            textContent);

        NoteBookEntity noteBook = noteBookService.getEntityById(noteBookId);
        NoteBookSourceEntity entity = NoteBookSourceEntity.builder()
                .noteBook(noteBook)
                .note(null)
                .sourceType(NoteBookSourceEntity.SourceType.TEXT)
                .displayName(displayName)
                .rawContent(textContent)
                .filePath(objectPath)
                .summary(null)
                .metadata(null)
                .vectorStatus(NoteBookSourceEntity.VectorStatus.CREATED)
                .jobId(null)
                .ownerId(userId)
                .organizationId(orgId)
                .deleteStatus(DataIngestionDeleteStatus.ACTIVE)
                .build();

        NoteBookSourceEntity savedEntity = noteBookSourceRepository.save(entity);
        return dispatchSourceForIngestion(savedEntity);
    }

    /**
     * Thêm source cho notebook từ các note đã có. Mỗi note sẽ được tạo thành một source riêng biệt. Kết quả trả về là list source đã được tạo tương ứng với các note đã chọn.
     * @param noteBookId
     * @param requestDto
     * @return
     */
    @Transactional
    public List<NoteBookSourceResponseDto> addNoteSources(UUID noteBookId, NoteBookSourceAddNotesRequestDto requestDto) {
        UUID userId = JwtUtil.getUserId();
        UUID orgId = JwtUtil.getOrgId();
        noteBookService.validateNoteBookOfUser(noteBookId, userId);

        List<UUID> noteIds = requestDto.getNoteIds().stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        // Rào chắn upload: giới hạn tổng số source của notebook
        long currentSourceCount = noteBookSourceRepository.countByNoteBookId(noteBookId);
        uploadConfigService.validateTotalSources(UploadType.NOTEBOOK, currentSourceCount, noteIds.size());

        return noteIds.stream()
                .map(noteId -> createNoteSource(noteBookId, noteId, userId, orgId))
                .toList();
    }

    /**
     * Tạo source cho notebook từ note đã có. Kết quả trả về là source đã được tạo tương ứng với note đã chọn.
     * @param noteBookId
     * @param noteId
     * @param userId
     * @param orgId
     * @return
     */
    @Transactional
    protected NoteBookSourceResponseDto createNoteSource(UUID noteBookId, UUID noteId, UUID userId, UUID orgId) {
        noteBookService.validateNoteBookOfUser(noteBookId, userId);
        noteService.validateNoteOfUser(noteId, userId);

        if (noteBookSourceRepository.existsByNoteBookIdAndNote_IdAndSourceType(
                noteBookId,
                noteId,
                NoteBookSourceEntity.SourceType.NOTE)) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_ALREADY_EXISTS);
        }

        NoteEntity note = noteService.getEntityById(noteId);
        String displayName = normalizeText(note.getTitle());
        if (displayName == null) {
            displayName = "note-source-" + note.getId().toString().substring(0, 8);
        }

        String rawContent = normalizeText(note.getContent());
        if (rawContent == null) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_PAYLOAD_REQUIRED);
        }

        // Tương tự như source từ text input, source từ note cũng sẽ được lưu dưới dạng file trên MinIO để đảm bảo tính nhất quán trong cách thức lưu trữ và xử lý. Hệ thống sẽ tạo một file tạm thời chứa nội dung của note, sau đó upload file này lên MinIO và lưu đường dẫn file vào database. Cách làm này giúp đồng nhất cách thức lưu trữ và xử lý các source notebook, đồng thời tận dụng được các tính năng của MinIO như quản lý lifecycle, bảo mật truy cập, v.v.
        String objectPath = uploadTemporaryTextFileAndStore(
                noteBookId,
                userId,
                displayName,
                rawContent);

        NoteBookEntity noteBook = noteBookService.getEntityById(noteBookId);
        NoteBookSourceEntity entity = NoteBookSourceEntity.builder()
                .noteBook(noteBook)
                .note(note)
                .sourceType(NoteBookSourceEntity.SourceType.NOTE)
                .displayName(displayName)
                .rawContent(rawContent)
                .filePath(objectPath)
                .summary(null)
                .metadata(null)
                .vectorStatus(NoteBookSourceEntity.VectorStatus.CREATED)
                .jobId(null)
                .ownerId(userId)
                .organizationId(orgId)
                .deleteStatus(DataIngestionDeleteStatus.ACTIVE)
                .build();

        NoteBookSourceEntity savedEntity = noteBookSourceRepository.save(entity);
        return dispatchSourceForIngestion(savedEntity);
    }

    /**
     * Xóa source của notebook. Thực chất là đánh dấu source là PENDING_DELETE để hệ thống xử lý xóa sau.
     * @param noteBookId
     * @param sourceId
     */
    @Transactional
    public void removeSource(UUID noteBookId, UUID sourceId) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        NoteBookSourceEntity entity = getSourceEntity(noteBookId, sourceId);
        queueDelete(entity);
    }

    /**
     * Tải xuống source của notebook.
     * @param noteBookId
     * @param sourceId
     * @return
     */
    public NoteBookSourceDownloadData downloadSource(UUID noteBookId, UUID sourceId) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        NoteBookSourceEntity source = getSourceEntity(noteBookId, sourceId);
        validateDownloadableSource(source);

        // Stream trực tiếp từ MinIO để tránh load toàn bộ file vào RAM khi tải file lớn
        MinioService.MinioObjectStream objectStream = minioService.getObjectStream(source.getFilePath(), notebookBucket());
        return new NoteBookSourceDownloadData(resolveFileName(source), objectStream.getContentType(), objectStream.getInputStream(), objectStream.getSize());
    }

    /**
     * Lấy URL tải xuống có thời hạn của source notebook. URL này được tạo bởi MinIO và sẽ hết hạn sau một khoảng thời gian nhất định (mặc định là 15 phút). Trường expiresInSeconds cho phép người dùng tùy chỉnh thời gian hết hạn của URL, nếu không cung cấp hoặc cung cấp giá trị không hợp lệ thì sẽ sử dụng giá trị mặc định.
     * @param noteBookId
     * @param sourceId
     * @param expiresInSeconds
     * @return
     */
    public NoteBookSourcePresignedUrlResponseDto getSourceDownloadUrl(UUID noteBookId, UUID sourceId, Integer expiresInSeconds) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        return getSourceDownloadUrlShared(noteBookId, sourceId, expiresInSeconds);
    }

    /**
     * Lấy presigned download URL cho public share link flow — <b>không kiểm tra ownership</b>.
     */
    public NoteBookSourcePresignedUrlResponseDto getSourceDownloadUrlShared(UUID noteBookId, UUID sourceId, Integer expiresInSeconds) {
        NoteBookSourceEntity source = getSourceEntity(noteBookId, sourceId);
        validateDownloadableSource(source);

        int effectiveExpiry = expiresInSeconds == null || expiresInSeconds <= 0
                ? DEFAULT_PRESIGNED_EXPIRY_SECONDS
                : expiresInSeconds;

        String url = minioService.generatePresignedDownloadUrl(source.getFilePath(), effectiveExpiry, notebookBucket());
        return NoteBookSourcePresignedUrlResponseDto.builder()
                .url(url)
                .expiresInSeconds(effectiveExpiry)
                .build();
    }

    /**
     * Đồng bộ trạng thái vector của các source notebook đang chờ xử lý hoặc đang xử lý trên ingestion service. Phương thức này thường được gọi định kỳ bởi scheduler để đảm bảo trạng thái vector của các source notebook luôn được cập nhật kịp thời và chính xác, đặc biệt là những source có jobId đã được gửi lên ingestion service nhưng chưa có callback về hoặc có callback về nhưng trạng thái vẫn là processing.
     */
    public void syncPendingVectorStatuses() {
        log.info("Start syncing notebook source vector statuses...");
        int maxDispatchRetries = resolveMaxDispatchRetries();
        noteBookSourceRepository.findSourcesForIngestionMaintenance(maxDispatchRetries).forEach(source -> {
            try {
                if (!DataIngestionDeleteStatus.ACTIVE.equals(resolveDeleteStatus(source))) {
                    return;
                }

                if (source.getJobId() == null) {
                    dispatchSourceForIngestion(source);
                    return;
                }

                IngestionStatusResponseDto statusResponse;
                try {
                    statusResponse = ingestionService.getJobStatus(source.getJobId());
                } catch (IngestionServiceException exception) {
                    handleVectorSyncFailure(source, exception);
                    return;
                }

                // Đọc trạng thái thành công → reset bộ đếm lỗi liên tiếp (nếu trước đó có lỗi tạm thời)
                resetVectorSyncFailureCount(source);

                // Chốt dự phòng cuối: RAG trả về mãi trạng thái non-final → đánh dấu FAILED
                // sau khi vượt max-status-stale-minutes để dừng poll vô hạn.
                if (isStaleVectorNonFinal(source, statusResponse)) {
                    markVectorSyncFailed(source, "Ingestion job kẹt ở trạng thái trung gian quá lâu");
                    return;
                }

                updateStatusAndBuildResponse(source, statusResponse, true);
            } catch (Exception exception) {
                log.error("Error syncing notebook source with ID: {}", source.getId(), exception);
            }
        });
        log.info("Finished syncing notebook source vector statuses.");
    }

    /**
     * Xử lý khi đồng bộ trạng thái vector thất bại. Phân biệt 2 loại lỗi:
     * <ul>
     *   <li><b>Lỗi vĩnh viễn (404 — job không tồn tại trên RAG):</b> poll lại chắc chắn vẫn thất bại
     *       → đánh dấu FAILED ngay để dừng vòng lặp vô hạn.</li>
     *   <li><b>Lỗi tạm thời (timeout, mất kết nối, 5xx):</b> tăng bộ đếm lỗi liên tiếp;
     *       chỉ đánh dấu FAILED khi vượt ngưỡng {@code maintenance.max-status-sync-failures},
     *       còn lại giữ nguyên để lần scheduler sau thử lại.</li>
     * </ul>
     */
    private void handleVectorSyncFailure(NoteBookSourceEntity source, IngestionServiceException exception) {
        if (exception.isNotFound()) {
            log.warn("Ingestion job not found on RAG service, marking notebook source FAILED to stop polling. id={}, jobId={}",
                    source.getId(), source.getJobId());
            markVectorSyncFailed(source, exception.getErrorBody());
            return;
        }

        int failures = (source.getStatusSyncFailureCount() == null ? 0 : source.getStatusSyncFailureCount()) + 1;
        source.setStatusSyncFailureCount(failures);
        int maxFailures = resolveMaxStatusSyncFailures();
        if (failures >= maxFailures) {
            log.warn("Vector status sync failed {} consecutive times (>= {}), marking notebook source FAILED. id={}, jobId={}",
                    failures, maxFailures, source.getId(), source.getJobId());
            markVectorSyncFailed(source, exception.getErrorBody());
            return;
        }

        log.warn("Vector status sync failed ({}/{}) for notebook source id={}, jobId={}, will retry. error={}",
                failures, maxFailures, source.getId(), source.getJobId(), exception.getMessage());
        noteBookSourceRepository.save(source);
    }

    /**
     * Đánh dấu source là FAILED (kèm lý do) để dừng mọi vòng poll tiếp theo và phát event SSE.
     */
    private void markVectorSyncFailed(NoteBookSourceEntity source, String reason) {
        if (NoteBookSourceEntity.VectorStatus.FAILED.equals(source.getVectorStatus())) {
            return;
        }

        source.setVectorStatus(NoteBookSourceEntity.VectorStatus.FAILED);
        source = noteBookSourceRepository.save(source);
        publishStatusEvent(source, NoteBookSourceEntity.VectorStatus.FAILED);
        log.warn("Notebook source marked FAILED due to status sync failure. id={}, reason={}", source.getId(), reason);
    }

    /**
     * Kiểm tra source có đang kẹt ở trạng thái vector non-final quá lâu hay không.
     */
    private boolean isStaleVectorNonFinal(NoteBookSourceEntity source, IngestionStatusResponseDto statusResponse) {
        NoteBookSourceEntity.VectorStatus resolvedStatus = resolveVectorStatus(
                statusResponse == null ? null : statusResponse.getStatus(),
                source.getVectorStatus());
        if (NoteBookSourceEntity.VectorStatus.COMPLETED.equals(resolvedStatus)
                || NoteBookSourceEntity.VectorStatus.FAILED.equals(resolvedStatus)) {
            return false;
        }

        Instant updatedAt = source.getAudit() == null ? null : source.getAudit().getUpdatedAt();
        if (updatedAt == null) {
            return false;
        }

        return updatedAt.plus(Duration.ofMinutes(resolveMaxStatusStaleMinutes())).isBefore(Instant.now());
    }

    /**
     * Lấy ngưỡng số lần đồng bộ trạng thái thất bại liên tiếp tối đa (mặc định 5).
     */
    private int resolveMaxStatusSyncFailures() {
        if (appProperties.getMaintenance() == null
                || appProperties.getMaintenance().getMaxStatusSyncFailures() == null
                || appProperties.getMaintenance().getMaxStatusSyncFailures() <= 0) {
            return 5;
        }
        return appProperties.getMaintenance().getMaxStatusSyncFailures();
    }

    /**
     * Lấy ngưỡng thời gian kẹt trạng thái trung gian tối đa, tính bằng phút (mặc định 180).
     */
    private int resolveMaxStatusStaleMinutes() {
        if (appProperties.getMaintenance() == null
                || appProperties.getMaintenance().getMaxStatusStaleMinutes() == null
                || appProperties.getMaintenance().getMaxStatusStaleMinutes() <= 0) {
            return 180;
        }
        return appProperties.getMaintenance().getMaxStatusStaleMinutes();
    }

    private void resetVectorSyncFailureCount(NoteBookSourceEntity source) {
        int current = source.getStatusSyncFailureCount() == null ? 0 : source.getStatusSyncFailureCount();
        if (current != 0) {
            source.setStatusSyncFailureCount(0);
            noteBookSourceRepository.save(source);
        }
    }

    /**
     * Xử lý hàng đợi xóa các source notebook. Phương thức này thường được gọi định kỳ bởi scheduler để thực hiện xóa các source notebook đã được đánh dấu là PENDING_DELETE nhưng chưa được xóa ngay do có thể đang chờ xử lý trên ingestion service hoặc đang trong quá trình xóa mà gặp lỗi cần retry. Việc xử lý hàng đợi xóa định kỳ giúp đảm bảo các source notebook không còn cần thiết sẽ được xóa sạch sẽ khỏi hệ thống, đồng thời giải phóng tài nguyên lưu trữ và tránh nhầm lẫn cho người dùng khi nhìn thấy các source đã bị xóa nhưng vẫn còn hiển thị trong giao diện.
     */
    public void processPendingDeleteQueue() {
        log.info("Start processing pending notebook source deletions...");
        int maxDeleteRetries = resolveMaxDeleteRetries();
        noteBookSourceRepository.findByDeleteStatusIn(List.of(
                DataIngestionDeleteStatus.PENDING_DELETE,
                DataIngestionDeleteStatus.DELETE_FAILED)).forEach(source -> {
            try {
                if (shouldSkipDelete(source, maxDeleteRetries)) {
                    return;
                }
                executeDelete(source);
            } catch (Exception exception) {
                log.error("Error processing delete for notebook source with ID: {}", source.getId(), exception);
            }
        });
        log.info("Finished processing pending notebook source deletions.");
    }

    /**
     * Giới hạn số lần retry xóa tối đa trong delete queue (tránh retry vô hạn khi lỗi vĩnh viễn).
     */
    private int resolveMaxDeleteRetries() {
        if (appProperties.getMaintenance() == null
                || appProperties.getMaintenance().getMaxDeleteRetries() == null
                || appProperties.getMaintenance().getMaxDeleteRetries() <= 0) {
            return 5;
        }
        return appProperties.getMaintenance().getMaxDeleteRetries();
    }

    /**
     * Giới hạn số lần retry tối đa cho việc re-dispatch source lên ingestion service (tránh retry vô hạn).
     */
    private int resolveMaxDispatchRetries() {
        if (appProperties.getMaintenance() == null
                || appProperties.getMaintenance().getMaxDispatchRetries() == null
                || appProperties.getMaintenance().getMaxDispatchRetries() <= 0) {
            return 5;
        }
        return appProperties.getMaintenance().getMaxDispatchRetries();
    }

    /**
     * Bỏ qua source đã vượt quá số lần retry xóa tối đa, tránh retry vô hạn.
     */
    private boolean shouldSkipDelete(NoteBookSourceEntity source, int maxDeleteRetries) {
        int retried = source.getDeleteRetryCount() == null ? 0 : source.getDeleteRetryCount();
        if (retried >= maxDeleteRetries) {
            log.warn("Skip notebook source delete: exceeded max retries ({}). id={}", maxDeleteRetries, source.getId());
            return true;
        }
        return false;
    }

    /**
     * Gửi source notebook lên ingestion service để xử lý embedding. Phương thức này được gọi khi tạo mới source notebook hoặc khi đồng bộ trạng thái vector của các source notebook đang chờ xử lý trên ingestion service nhưng chưa có callback về. Kết quả trả về là source notebook đã được cập nhật trạng thái vector tương ứng với kết quả xử lý từ ingestion service (processing, completed hoặc error).
     * @param source
     * @return
     */
    @Counted(value = "notebook.source.dispatch.calls", description = "Số lần đẩy source notebook lên ingestion (kể cả thất bại)")
    @Timed(value = "notebook.source.dispatch", description = "Thời gian đẩy source notebook lên ingestion")
    @Transactional(noRollbackFor = AppException.class)
    public NoteBookSourceResponseDto dispatchSourceForIngestion(NoteBookSourceEntity source) {
        if (source == null) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS);
        }

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        log.debug("Processing notebook source: {} - {} - {}", source.getId(), source.getDisplayName(), source.getFilePath());

        try {
            String fileName = resolvePayloadFileName(source);
            String callbackUrl = resolveCallbackUrl();

            String userId = source.getOwnerId() != null ? source.getOwnerId().toString() : null;
            String userName = resolveUserName(source);
            String unitId = source.getOrganizationId() != null
                    ? source.getOrganizationId().toString()
                    : source.getNoteBook().getId().toString();
            String unitName = resolveUnitName(source);

            IngestionUploadResponseDto ingestionResponse;
            if (source.getFilePath() != null && !source.getFilePath().isBlank()) {
                // Stream trực tiếp từ MinIO lên ingestion service để tránh load toàn bộ file vào RAM với file lớn
                try (MinioService.MinioObjectStream objectStream = minioService.getObjectStream(source.getFilePath(), notebookBucket())) {
                    ingestionResponse = ingestionService.uploadNoteBook(
                            objectStream.getInputStream(),
                            objectStream.getSize(),
                            fileName,
                            source.getId().toString(),
                            userId,
                            userName,
                            unitId,
                            unitName,
                            DataScope.PERSONAL,
                            source.getNoteBook().getId().toString(),
                            callbackUrl);
                }
            } else {
                byte[] payloadBytes = source.getRawContent() == null
                        ? new byte[0]
                        : source.getRawContent().getBytes(StandardCharsets.UTF_8);
                ingestionResponse = ingestionService.uploadNoteBook(
                        payloadBytes,
                        fileName,
                        source.getId().toString(),
                        userId,
                        userName,
                        unitId,
                        unitName,
                        DataScope.PERSONAL,
                        source.getNoteBook().getId().toString(),
                        callbackUrl);
            }

            if (ingestionResponse == null || ingestionResponse.getJobId() == null) {
                source.setVectorStatus(NoteBookSourceEntity.VectorStatus.FAILED);
                source.setDispatchRetryCount((source.getDispatchRetryCount() == null ? 0 : source.getDispatchRetryCount()) + 1);
                source = noteBookSourceRepository.save(source);
                publishStatusEvent(source, NoteBookSourceEntity.VectorStatus.FAILED);
                return noteBookSourceMapper.entityToResponseDto(source);
            }

            source.setJobId(ingestionResponse.getJobId());
            source.setVectorStatus(NoteBookSourceEntity.VectorStatus.CREATED);
            source.setDispatchRetryCount(0);
            source = noteBookSourceRepository.save(source);
            publishStatusEvent(source, NoteBookSourceEntity.VectorStatus.CREATED);
            return noteBookSourceMapper.entityToResponseDto(source);
        } catch (Exception exception) {
            source.setVectorStatus(NoteBookSourceEntity.VectorStatus.FAILED);
            source.setDispatchRetryCount((source.getDispatchRetryCount() == null ? 0 : source.getDispatchRetryCount()) + 1);
            source = noteBookSourceRepository.save(source);
            publishStatusEvent(source, NoteBookSourceEntity.VectorStatus.FAILED);
            return noteBookSourceMapper.entityToResponseDto(source);
        }
    }

    /**
     * Poll trạng thái xử lý ingestion job bằng jobId trả về từ phương thức pushToVector. Thông thường sẽ cần gọi phương thức này nhiều lần sau khi gọi pushToVector để theo dõi tiến độ xử lý của ingestion job, cho đến khi trạng thái trả về là success hoặc failed thì thôi
     * @param noteBookId
     * @param sourceId
     * @return
     */
    @Transactional
    @Counted(value = "notebook.source.poll.calls", description = "Số lần poll trạng thái source notebook")
    @Timed(value = "notebook.source.poll", description = "Thời gian poll trạng thái source notebook")
    public NoteBookSourceJobStatusResponseDto pollIngestionJobStatus(UUID noteBookId, UUID sourceId) {
        NoteBookSourceEntity source = noteBookSourceRepository.findByNoteBookIdAndId(noteBookId, sourceId)
                .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        if (source.getJobId() == null) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_JOB_ID_NOT_EXISTS);
        }

        IngestionStatusResponseDto statusResponse = ingestionService.getJobStatus(source.getJobId());
        return updateStatusAndBuildResponse(source, statusResponse, true);
    }

    /**
     * Retry thủ công cho một source notebook đã FAILED.
     * <p>
     * Dùng cho trường hợp dự phòng: job trên ingestion service (RAG) không còn tồn tại (404)
     * hoặc service lỗi liên tục khiến scheduler đánh dấu source FAILED để dừng poll vô hạn.
     * Phương thức này reset toàn bộ bộ đếm (dispatch/status sync/summary) rồi gửi lại source
     * lên ingestion service từ đầu.
     *
     * @param noteBookId notebook chứa source
     * @param sourceId   source cần retry
     * @return source sau khi gửi lại lên ingestion service
     */
    @Audited(action = AuditAction.INGEST, resource = AuditResource.NOTEBOOK_SOURCE, resourceIdExpression = "#arg1", description = "Thử lại ingest source notebook: {0}")
    @Transactional(noRollbackFor = AppException.class)
    @Counted(value = "notebook.source.retry.calls", description = "Số lần retry ingest source notebook")
    public NoteBookSourceResponseDto retrySourceIngestion(UUID noteBookId, UUID sourceId) {
        noteBookService.validateNoteBookOfUser(noteBookId, JwtUtil.getUserId());
        NoteBookSourceEntity source = getSourceEntity(noteBookId, sourceId);

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        // Chỉ cho phép retry khi source đang FAILED (tránh giẫm lên job đang chạy bình thường)
        if (!NoteBookSourceEntity.VectorStatus.FAILED.equals(source.getVectorStatus())) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_COMPLETED);
        }

        // Dọn file cũ trên RAG (best-effort) trước khi gửi lại, tránh vector cũ còn nằm trong Qdrant
        // khiến dữ liệu bị nhân đôi sau khi nạp lại. Lỗi ở bước này chỉ log warn, không chặn retry.
        if (source.getJobId() != null) {
            try {
                ingestionService.deleteFileNotebook(source.getId().toString());
            } catch (Exception exception) {
                log.warn("Best-effort purge RAG notebook file failed during retrySourceIngestion. sourceId={}, jobId={}, error={}",
                        source.getId(), source.getJobId(), exception.getMessage());
            }
        }

        // Reset toàn bộ dấu vết của lần thất bại trước: jobId cũ không còn giá trị trên RAG,
        // bộ đếm retry phải về 0 để scheduler tiếp tục theo dõi source này.
        source.setJobId(null);
        source.setDispatchRetryCount(0);
        source.setStatusSyncFailureCount(0);
        source.setVectorStatus(NoteBookSourceEntity.VectorStatus.CREATED);
        source.setSummaryProcessingStartedAt(null);
        source = noteBookSourceRepository.save(source);

        if (source.getFilePath() != null && !source.getFilePath().isBlank()) {
            // Source dạng file: đẩy lại từ MinIO lên RAG
            return dispatchSourceForIngestion(source);
        }

        // Source dạng TEXT/NOTE: nội dung nằm trong rawContent, dispatchSourceForIngestion
        // cũng xử lý được nhưng cần đảm bảo rawContent còn nguyên.
        if (source.getRawContent() == null || source.getRawContent().isBlank()) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_PAYLOAD_REQUIRED);
        }
        return dispatchSourceForIngestion(source);
    }

    /**
     * Xử lý callback trạng thái từ ingestion service sau khi hoàn thành xử lý embedding cho source notebook. Phương thức này sẽ được gọi bởi ingestion service thông qua callback URL đã đăng ký khi gửi source lên ingestion service. Kết quả trả về là source notebook đã được cập nhật trạng thái vector tương ứng với kết quả xử lý từ ingestion service (completed hoặc error).
     * @param callbackDto
     * @return
     */
    @Transactional
    @Counted(value = "notebook.source.callback.calls", description = "Số lần nhận callback trạng thái source notebook")
    public NoteBookSourceJobStatusResponseDto handleIngestionCallback(IngestionStatusResponseDto callbackDto) {
        if (callbackDto == null) {
            throw new AppException(ApiResponseStatus.INVALID_REQUEST_INFORMATION);
        }

        NoteBookSourceEntity source;
        if (callbackDto.getMeta() != null && callbackDto.getMeta().getFile_id() != null) {
            source = noteBookSourceRepository.findById(callbackDto.getMeta().getFile_id())
                    .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));
        } else if (callbackDto.getJobId() != null) {
            source = noteBookSourceRepository.findByJobId(callbackDto.getJobId())
                    .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));
        } else {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_JOB_ID_NOT_EXISTS);
        }

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        return updateStatusAndBuildResponse(source, callbackDto, true);
    }

    /**
     * Yêu cầu sinh lại summary (source-guide) cho một source notebook.
     * <p>
     * Dùng khi summary trước đó {@code FAILED} (cạn retry) hoặc user muốn làm mới nội dung.
     * Reset bộ đếm retry về 0, đánh dấu PROCESSING rồi trigger lại POST; nếu RAG service
     * lỗi ngay lần này, scheduler sẽ tiếp tục retry theo cấu hình.
     * <p>
     * Cần {@code forceRegenerate = true} khi source đã có summary — bảo RAG service
     * ghi đè kết quả cũ thay vì trả về kết quả cache.
     *
     * @param noteBookId id notebook chứa source
     * @param sourceId   id source cần sinh lại summary
     * @return source sau khi đã reset trạng thái và trigger
     */
    @Audited(action = AuditAction.UPDATE, resource = AuditResource.NOTEBOOK_SOURCE,
            resourceIdExpression = "#arg1", description = "Regenerate source guide summary: {1}")
    @Transactional
    @Counted(value = "notebook.source.guide.regenerate.calls", description = "Số lần regenerate source-guide")
    public NoteBookSourceResponseDto regenerateSourceGuide(UUID noteBookId, UUID sourceId) {
        if (!NotebookSourceSummaryConfig.USE_RAG_SOURCE_GUIDE) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS);
        }

        NoteBookSourceEntity source = noteBookSourceRepository.findByNoteBookIdAndId(noteBookId, sourceId)
                .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        // Source chưa hoàn thành embedding thì chưa đủ dữ liệu để sinh summary
        if (!NoteBookSourceEntity.VectorStatus.COMPLETED.equals(source.getVectorStatus())) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_COMPLETED);
        }

        // Reset trạng thái: coi như một chu kỳ sinh summary mới
        boolean hasExistingSummary = source.getSummary() != null && !source.getSummary().isBlank();
        source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.PROCESSING);
        source.setSummaryRetryCount(0);
        source.setSummaryError(null);
        source = noteBookSourceRepository.save(source);

        try {
            RagSourceGuideRequestDto requestDto = RagSourceGuideRequestDto.builder()
                    .fileId(source.getId().toString())
                    .notebookId(source.getNoteBook() == null ? null : source.getNoteBook().getId().toString())
                    .organizationId(source.getOrganizationId() == null ? null : source.getOrganizationId().toString())
                    .scopes(List.of("personal"))
                    .userId(source.getOwnerId() == null ? null : source.getOwnerId().toString())
                    // Đã có summary thì bắt buộc RAG service sinh lại thay vì trả cache
                    .forceRegenerate(hasExistingSummary)
                    .language(resolveSummaryLanguage())
                    .generationInstruction(resolveSummaryGenerationInstruction())
                    .callbackUrl(resolveSourceGuideCallbackUrl())
                    .build();

            RagSourceGuideResponseDto response = ragApiService.triggerSourceGuide(requestDto);
            log.info("Re-triggered source guide for notebook source ID: {}, status={}",
                    source.getId(), response == null ? null : response.getStatus());
        } catch (Exception exception) {
            log.error("Failed to regenerate source guide for notebook source ID: {}", source.getId(), exception);
            registerSummaryFailure(source,
                    "Regenerate source-guide thất bại: " + exception.getMessage(),
                    maxSummaryRetryAttempts());
        }

        return noteBookSourceMapper.entityToResponseDto(source);
    }

    /**
     * Xử lý callback trạng thái source-guide (NotebookLM) từ RAG service sau khi trigger sinh summary.
     * Chỉ lưu summary vào NoteBookSourceEntity khi status = completed và summary không rỗng.
     * Các status khác (failed / processing / not_found) chỉ được log để theo dõi.
     * @param callbackDto
     * @return
     */
    @Transactional
    public NoteBookSourceResponseDto handleSourceGuideCallback(RagSourceGuideResponseDto callbackDto) {
        if (callbackDto == null || callbackDto.getFileId() == null || callbackDto.getFileId().isBlank()) {
            throw new AppException(ApiResponseStatus.INVALID_REQUEST_INFORMATION);
        }

        UUID sourceId;
        try {
            sourceId = UUID.fromString(callbackDto.getFileId());
        } catch (IllegalArgumentException exception) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS);
        }

        NoteBookSourceEntity source = noteBookSourceRepository.findById(sourceId)
                .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_DELETE_IN_PROGRESS);
        }

        String status = callbackDto.getStatus();
        if ("completed".equalsIgnoreCase(status)) {
            if (applySourceGuideSummary(source, callbackDto.getSummary())) {
                source = noteBookSourceRepository.save(source);
                publishStatusEvent(source, source.getVectorStatus());
                log.info("Saved source guide summary for notebook source ID: {}", source.getId());
            } else {
                // RAG service báo completed nhưng summary rỗng → coi như một lần thất bại
                // để bộ đếm retry tiến dần và không kẹt ở PROCESSING vĩnh viễn.
                registerSummaryFailure(source, "Callback status=completed nhưng summary rỗng",
                        maxSummaryRetryAttempts());
                source = noteBookSourceRepository.findById(source.getId()).orElse(source);
            }
        } else if ("failed".equalsIgnoreCase(status)) {
            // Callback báo lỗi → tăng retry để scheduler biết dừng sau khi cạn số lần thử.
            // Nếu không tăng retry thì source kẹt ở PROCESSING, scheduler poll vô hạn.
            registerSummaryFailure(source, buildSummaryError(status, callbackDto.getError()),
                    maxSummaryRetryAttempts());
            log.warn("Source guide callback FAILED for notebook source ID: {}, retryCount={}, error={}",
                    source.getId(), source.getSummaryRetryCount(), callbackDto.getError());
        } else {
            // processing / status khác: chỉ ghi nhận lỗi để debug, không tăng retry
            source.setSummaryError(buildSummaryError(status, callbackDto.getError()));
            source = noteBookSourceRepository.save(source);
            log.debug("Source guide callback for notebook source ID: {} status={}, error={}",
                    source.getId(), status, callbackDto.getError());
        }

        return noteBookSourceMapper.entityToResponseDto(source);
    }

    /**
     * Scheduler recovery cho source-guide: GET kết quả source-guide của các source COMPLETED nhưng chưa có summary
     * (callback có thể bị mất/trễ). Chỉ lưu summary khi status = completed và summary không rỗng.
     * <p>
     * Có giới hạn retry ({@link NotebookSourceSummaryConfig}) để tránh poll vô hạn với source
     * mà RAG service không bao giờ sinh được summary. Khi guide trả về {@code not_found}
     * (RAG service đã mất state, thường do trigger trước đó thất bại) thì re-trigger POST
     * thay vì tiếp tục GET vô ích.
     */
    @Transactional
    public void syncCompletedSourceGuides() {
        if (!NotebookSourceSummaryConfig.USE_RAG_SOURCE_GUIDE) {
            return;
        }

        int maxRetry = maxSummaryRetryAttempts();
        List<NoteBookSourceEntity> sources = noteBookSourceRepository.findCompletedWithoutSummary(
                maxRetry, PageRequest.of(0, SOURCE_GUIDE_SYNC_BATCH_SIZE));
        if (sources.isEmpty()) {
            return;
        }

        log.info("Syncing source guides for {} completed notebook source(s) without summary", sources.size());
        for (NoteBookSourceEntity source : sources) {
            try {
                RagSourceGuideResponseDto response = ragApiService.getSourceGuide(
                        source.getId().toString(),
                        source.getNoteBook() == null ? null : source.getNoteBook().getId().toString());
                if (response == null) {
                    registerSummaryFailure(source, "RAG service trả về response rỗng", maxRetry);
                    continue;
                }

                if ("completed".equalsIgnoreCase(response.getStatus())) {
                    if (applySourceGuideSummary(source, response.getSummary())) {
                        noteBookSourceRepository.save(source);
                        publishStatusEvent(source, source.getVectorStatus());
                        log.info("Synced source guide summary for notebook source ID: {}", source.getId());
                    } else {
                        registerSummaryFailure(source, "Summary rỗng dù status=completed", maxRetry);
                    }
                } else if ("not_found".equalsIgnoreCase(response.getStatus())) {
                    // RAG service không còn state của source-guide → trigger lại thay vì poll vô ích
                    log.info("Source guide not found for notebook source ID: {}, re-triggering", source.getId());
                    registerSummaryFailure(source, "RAG service không còn source-guide (not_found)", maxRetry);
                    if (!isSummaryRetryExhausted(source, maxRetry)) {
                        triggerSourceGuideForSource(source);
                    }
                } else if ("failed".equalsIgnoreCase(response.getStatus())) {
                    // RAG báo sinh source-guide thất bại → tăng retry để bộ đếm tiến dần và
                    // dừng sau maxRetry. Nếu chỉ log debug như trước thì source kẹt ở PROCESSING
                    // và scheduler GET lại mãi mỗi phút (vòng lặp vô hạn, xem log thực tế).
                    registerSummaryFailure(source,
                            buildSummaryError(response.getStatus(), response.getError()),
                            maxRetry);
                    log.warn("Source guide FAILED for notebook source ID: {}, retryCount={}, error={}",
                            source.getId(), source.getSummaryRetryCount(), response.getError());
                } else if (isSummaryProcessingStale(source)) {
                    // RAG trả về "processing" mãi không hoàn thành → chốt chặn dừng poll vô hạn.
                    registerSummaryFailure(source, "Source guide kẹt ở trạng thái processing quá lâu", maxRetry);
                    log.warn("Source guide processing stale for notebook source ID: {}, marked FAILED. startedAt={}",
                            source.getId(), source.getSummaryProcessingStartedAt());
                } else {
                    log.debug("Source guide not ready for notebook source ID: {}, status={}",
                            source.getId(), response.getStatus());
                }
            } catch (Exception exception) {
                log.error("Failed to sync source guide for notebook source ID: {}", source.getId(), exception);
                registerSummaryFailure(source, exception.getMessage(), maxRetry);
            }
        }
    }

    /**
     * Áp dụng summary vào source: làm sạch văn bản trước khi lưu (loại bỏ khối suy luận
     * {@code <thinking>}, tiền tố "Summary:", câu dẫn... mà reasoning model hay thêm vào),
     * đánh dấu COMPLETED và xóa lỗi/retry cũ.
     *
     * @param source  entity source cần cập nhật
     * @param rawSummary summary thô từ RAG service
     * @return {@code true} nếu summary hợp lệ và đã được gán; {@code false} nếu rỗng
     */
    private boolean applySourceGuideSummary(NoteBookSourceEntity source, String rawSummary) {
        String summary = AiTextSanitizer.sanitize(rawSummary, false);
        if (summary == null) {
            return false;
        }

        source.setSummary(summary);
        source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.COMPLETED);
        source.setSummaryRetryCount(0);
        source.setSummaryError(null);
        source.setSummaryProcessingStartedAt(null);
        return true;
    }

    /**
     * Ghi nhận một lần thất bại khi sinh summary: tăng bộ đếm retry và đánh dấu FAILED
     * khi đã vượt giới hạn (dừng poll vô hạn, giữ lại lý do để debug).
     *
     * @param source   entity source
     * @param error    thông báo lỗi gần nhất
     * @param maxRetry số lần thử tối đa
     */
    private void registerSummaryFailure(NoteBookSourceEntity source, String error, int maxRetry) {
        int retryCount = (source.getSummaryRetryCount() == null ? 0 : source.getSummaryRetryCount()) + 1;
        source.setSummaryRetryCount(retryCount);
        source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.PROCESSING);
        source.setSummaryError(truncateError(error));
        // Chỉ gán mốc bắt đầu chờ lần đầu, không reset mỗi lần retry — nếu không, chốt chặn
        // stale (dựa trên mốc này) sẽ không bao giờ đạt ngưỡng.
        if (source.getSummaryProcessingStartedAt() == null) {
            source.setSummaryProcessingStartedAt(Instant.now());
        }

        if (retryCount >= maxRetry) {
            source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.FAILED);
            log.warn("Source guide summary for notebook source ID: {} marked FAILED after {} attempts",
                    source.getId(), retryCount);
        }

        noteBookSourceRepository.save(source);
    }

    /**
     * Kiểm tra source-guide có đang kẹt ở trạng thái chờ (PROCESSING) quá lâu hay không.
     * Trường hợp RAG trả về mãi {@code processing} (không failed, không not_found) thì bộ đếm
     * retry không tăng, khiến source bị GET lại mỗi phút vô thời hạn. Chốt chặn này dựa trên
     * mốc {@code summary_processing_started_at} để dừng hẳn sau ngưỡng cấu hình.
     *
     * @param source entity source đang chờ summary
     * @return {@code true} nếu đã chờ quá lâu
     */
    private boolean isSummaryProcessingStale(NoteBookSourceEntity source) {
        Instant startedAt = source.getSummaryProcessingStartedAt();
        if (startedAt == null) {
            return false;
        }

        long staleMinutes = resolveMaxStatusStaleMinutes();
        return startedAt.plus(Duration.ofMinutes(staleMinutes)).isBefore(Instant.now());
    }

    /**
     * Kiểm tra source đã cạn số lần retry sinh summary hay chưa.
     */
    private boolean isSummaryRetryExhausted(NoteBookSourceEntity source, int maxRetry) {
        int retryCount = source.getSummaryRetryCount() == null ? 0 : source.getSummaryRetryCount();
        return retryCount >= maxRetry;
    }

    /**
     * Ghép thông báo lỗi từ RAG service thành chuỗi ngắn gọn để lưu vào
     * {@code summary_error} (chặn ghi payload khổng lồ vào DB).
     */
    private String truncateError(String error) {
        if (error == null || error.isBlank()) {
            return null;
        }
        String normalized = error.replaceAll("\\s+", " ").trim();
        return normalized.length() > MAX_SUMMARY_ERROR_LENGTH
                ? normalized.substring(0, MAX_SUMMARY_ERROR_LENGTH) + "..."
                : normalized;
    }

    /**
     * Tạo thông báo lỗi từ status/error của RAG service khi callback báo thất bại.
     */
    private String buildSummaryError(String status, String error) {
        String prefix = status == null ? "unknown" : status;
        if (error == null || error.isBlank()) {
            return truncateError("status=" + prefix);
        }
        return truncateError("status=" + prefix + " - " + error);
    }

    /**
     * Xóa source của notebook. Thực chất là đánh dấu source là PENDING_DELETE để hệ thống xử lý xóa sau.
     * @param source
     * @return
     */
    @Transactional
    public NoteBookSourceResponseDto queueDelete(NoteBookSourceEntity source) {
        if (source == null) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS);
        }

        if (DataIngestionDeleteStatus.PENDING_DELETE.equals(resolveDeleteStatus(source))) {
            return noteBookSourceMapper.entityToResponseDto(source);
        }

        source.setDeleteStatus(DataIngestionDeleteStatus.PENDING_DELETE);
        source = noteBookSourceRepository.save(source);

        publishDeleteEvent(source, SystemEventType.NOTEBOOK_SOURCE_DELETE_QUEUED, noteBookSourceMapper.entityToResponseDto(source));

        try {
            executeDelete(source);
        } catch (Exception exception) {
            log.error("Immediate delete failed for notebook source with ID: {}", source.getId(), exception);
        }

        return noteBookSourceMapper.entityToResponseDto(source);
    }

    /**
     * Thực hiện xóa source của notebook. Phương thức này sẽ được gọi bởi processPendingDeleteQueue để thực hiện xóa các source notebook đã được đánh dấu là PENDING_DELETE nhưng chưa được xóa ngay do có thể đang chờ xử lý trên ingestion service hoặc đang trong quá trình xóa mà gặp lỗi cần retry. Việc xử lý hàng đợi xóa định kỳ giúp đảm bảo các source notebook không còn cần thiết sẽ được xóa sạch sẽ khỏi hệ thống, đồng thời giải phóng tài nguyên lưu trữ và tránh nhầm lẫn cho người dùng khi nhìn thấy các source đã bị xóa nhưng vẫn còn hiển thị trong giao diện.
     * @param source
     */
    private void executeDelete(NoteBookSourceEntity source) {
        NoteBookSourceResponseDto deletingData = noteBookSourceMapper.entityToResponseDto(source);

        try {
            if (source.getFilePath() != null
                    && !source.getFilePath().isBlank()) {
                minioService.delete(source.getFilePath(), notebookBucket());
            }

            if (source.getJobId() != null) {
                ingestionService.deleteFileNotebook(source.getId().toString());
            }

            noteBookSourceRepository.delete(source);
            publishDeleteEvent(source, SystemEventType.NOTEBOOK_SOURCE_DELETED, deletingData);
        } catch (Exception exception) {
            noteBookSourceRepository.findById(source.getId()).ifPresent(entity -> {
                entity.setDeleteStatus(DataIngestionDeleteStatus.DELETE_FAILED);
                entity.setDeleteRetryCount((entity.getDeleteRetryCount() == null ? 0 : entity.getDeleteRetryCount()) + 1);
                NoteBookSourceEntity savedEntity = noteBookSourceRepository.save(entity);
                publishDeleteEvent(savedEntity, SystemEventType.NOTEBOOK_SOURCE_DELETE_FAILED, noteBookSourceMapper.entityToResponseDto(savedEntity));
            });
            throw exception;
        }
    }

    /**
     * Cập nhật trạng thái vector của source notebook dựa trên phản hồi trạng thái từ ingestion service, đồng thời xây dựng response DTO để trả về cho client. Phương thức này sẽ được gọi sau khi nhận được phản hồi trạng thái từ ingestion service thông qua phương thức pollIngestionJobStatus hoặc handleIngestionCallback. Nếu trạng thái vector của source notebook có sự thay đổi so với trước đó, hệ thống sẽ cập nhật lại trong database và phát đi sự kiện cập nhật trạng thái để client có thể nhận biết được sự thay đổi này.
     * @param source
     * @param ingestionStatusResponse
     * @param emitEvent
     * @return
     */
    private NoteBookSourceJobStatusResponseDto updateStatusAndBuildResponse(
            NoteBookSourceEntity source,
            IngestionStatusResponseDto ingestionStatusResponse,
            boolean emitEvent) {
        boolean shouldSave = false;
        boolean statusChanged = false;
        NoteBookSourceEntity.VectorStatus resolvedStatus = resolveVectorStatus(
                ingestionStatusResponse == null ? null : ingestionStatusResponse.getStatus(),
                source.getVectorStatus());

        if (source.getVectorStatus() == null || !resolvedStatus.equals(source.getVectorStatus())) {
            source.setVectorStatus(resolvedStatus);
            shouldSave = true;
            statusChanged = true;

            if (ingestionStatusResponse != null
                    && ingestionStatusResponse.getMeta() != null
                    && ingestionStatusResponse.getMeta().getUnit_id() != null) {
                source.setOrganizationId(ingestionStatusResponse.getMeta().getUnit_id());
                shouldSave = true;
            }
        }

        if (NoteBookSourceEntity.VectorStatus.COMPLETED.equals(resolvedStatus)
                && (source.getSummary() == null || source.getSummary().isBlank())) {
            if (NotebookSourceSummaryConfig.USE_RAG_SOURCE_GUIDE) {
                // Cách mới: trigger source-guide (NotebookLM) bất đồng bộ — summary sẽ về qua webhook callback.
                // Chỉ trigger khi chưa có lần thử nào (tránh spam RAG service ở mỗi lần poll status);
                // trường hợp trigger lỗi sẽ do scheduler syncCompletedSourceGuides xử lý retry.
                if (source.getSummaryStatus() == null) {
                    source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.PROCESSING);
                    source.setSummaryError(null);
                    // Ghi mốc bắt đầu chờ để chốt chặn stale trong syncCompletedSourceGuides
                    // có thể dừng poll nếu RAG mãi không trả kết quả final.
                    source.setSummaryProcessingStartedAt(Instant.now());
                    shouldSave = true;
                    triggerSourceGuideForSource(source);
                }
            } else {
                // Cách cũ: lấy summary đồng bộ từ ingestion service /summarize
                String summary = fetchNotebookSourceSummary(source.getId());
                if (summary != null) {
                    source.setSummary(summary);
                    source.setSummaryStatus(NoteBookSourceEntity.SummaryStatus.COMPLETED);
                    shouldSave = true;
                }
            }
        }

        if (shouldSave) {
            source = noteBookSourceRepository.save(source);
        }

        if (emitEvent && statusChanged) {
            publishStatusEvent(source, resolvedStatus);
        }

        return NoteBookSourceJobStatusResponseDto.builder()
                .sourceId(source.getId())
                .noteBookId(source.getNoteBook() == null ? null : source.getNoteBook().getId())
                .jobId(source.getJobId())
                .vectorStatus(resolvedStatus.name())
                .message(ingestionStatusResponse == null ? null : ingestionStatusResponse.getMessage())
                .build();
    }

    /**
     * Giải mã tên file để sử dụng làm fileName khi gửi payload lên ingestion service hoặc khi trả về cho client khi tải xuống source notebook. Đối với source có kiểu FILE, nếu trường displayName có giá trị hợp lệ thì sẽ sử dụng displayName làm fileName, ngược lại sẽ sử dụng id của source cộng với đuôi .bin làm fileName. Đối với source có kiểu TEXT hoặc NOTE, nếu trường displayName có giá trị hợp lệ thì sẽ sử dụng displayName làm base name, sau đó thêm đuôi .txt nếu base name chưa có đuôi này, ngược lại sẽ sử dụng id của source cộng với đuôi .txt làm fileName.
     * @param source
     * @return
     */
    private String resolvePayloadFileName(NoteBookSourceEntity source) {
        if (NoteBookSourceEntity.SourceType.FILE.equals(source.getSourceType())) {
            if (source.getDisplayName() != null && !source.getDisplayName().isBlank()) {
                return source.getDisplayName();
            }
            return source.getId().toString() + ".bin";
        }

        String baseName = (source.getDisplayName() == null || source.getDisplayName().isBlank())
                ? source.getId().toString()
                : source.getDisplayName().trim();
        return baseName.endsWith(".txt") ? baseName : baseName + ".txt";
    }

    /**
     * Giải mã trạng thái vector trả về từ ingestion service thành enum VectorStatus của hệ thống. Phương thức này sẽ được sử dụng để chuyển đổi trạng thái vector nhận được từ ingestion service (thường là chuỗi như "processing", "completed", "error", v.v.) thành enum VectorStatus tương ứng trong hệ thống (PROCESSING, PROCESSED, ERROR, NOT_PROCESSED). Nếu trạng thái nhận được không hợp lệ hoặc không khớp với bất kỳ giá trị nào đã định nghĩa, phương thức sẽ trả về fallbackStatus nếu có hoặc mặc định là PROCESSING để đảm bảo hệ thống vẫn hoạt động ổn định mà không bị lỗi do trạng thái không hợp lệ.
     * @param rawStatus
     * @param fallbackStatus
     * @return
     */
    private NoteBookSourceEntity.VectorStatus resolveVectorStatus(
            String rawStatus,
            NoteBookSourceEntity.VectorStatus fallbackStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) {
            return fallbackStatus == null ? NoteBookSourceEntity.VectorStatus.CREATED : fallbackStatus;
        }

        String normalized = rawStatus.trim().toUpperCase();
        if ("SUCCESS".equals(normalized) || "DONE".equals(normalized) || "COMPLETED".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.COMPLETED;
        }

        if ("ERROR".equals(normalized) || "FAILED".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.FAILED;
        }

        if ("EXTRACTING".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.EXTRACTING;
        }

        if ("CHUNKING".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.CHUNKING;
        }

        if ("EMBEDDING".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.EMBEDDING;
        }

        if ("STORING".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.STORING;
        }

        if ("CREATED".equals(normalized)) {
            return NoteBookSourceEntity.VectorStatus.CREATED;
        }

        return NoteBookSourceEntity.VectorStatus.CREATED;
    }

    /**
     * Phát đi sự kiện cập nhật trạng thái vector của source notebook để client có thể nhận biết được sự thay đổi này. Phương thức này sẽ được gọi sau khi cập nhật trạng thái vector của source notebook trong database, nếu emitEvent là true thì sẽ phát đi sự kiện với thông tin về source notebook đã được cập nhật trạng thái vector, ngược lại sẽ không phát đi sự kiện nào. Sự kiện được phát đi sẽ bao gồm organizationId, ownerId, eventType (được xác định dựa trên trạng thái vector mới), source (NOTEBOOK_SOURCE) và payload là thông tin chi tiết của source notebook đã được cập nhật.
     * @param source
     * @param vectorStatus
     */
    private void publishStatusEvent(NoteBookSourceEntity source, NoteBookSourceEntity.VectorStatus vectorStatus) {
        if (source == null
                || source.getOwnerId() == null
                || source.getOrganizationId() == null) {
            return;
        }

        systemEventSseService.publish(
                source.getOrganizationId(),
                source.getOwnerId(),
                resolveStatusEventType(vectorStatus),
                SystemEventSource.NOTEBOOK_SOURCE,
                noteBookSourceMapper.entityToResponseDto(source));
    }

    /**
     * Phát đi sự kiện liên quan đến xóa source notebook để client có thể nhận biết được các sự kiện này. Phương thức này sẽ được gọi sau khi đánh dấu source notebook là PENDING_DELETE hoặc sau khi thực hiện xóa source notebook, với eventType tương ứng là NOTEBOOK_SOURCE_DELETE_QUEUED hoặc NOTEBOOK_SOURCE_DELETED. Sự kiện được phát đi sẽ bao gồm organizationId, ownerId, eventType (được xác định dựa trên hành động xóa), source (NOTEBOOK_SOURCE) và payload là thông tin chi tiết của source notebook đã được đánh dấu xóa hoặc đã bị xóa.
     * @param source
     * @param type
     * @param payload
     */
    private void publishDeleteEvent(NoteBookSourceEntity source, SystemEventType type, Object payload) {
        if (source == null
                || source.getOwnerId() == null
                || source.getOrganizationId() == null) {
            return;
        }

        systemEventSseService.publish(
                source.getOrganizationId(),
                source.getOwnerId(),
                type,
                SystemEventSource.NOTEBOOK_SOURCE,
                payload);
    }

    /**
     * Xác định eventType của sự kiện cập nhật trạng thái vector dựa trên giá trị của vectorStatus. Nếu vectorStatus là PROCESSED thì eventType sẽ là NOTEBOOK_SOURCE_COMPLETED, nếu vectorStatus là ERROR thì eventType sẽ là NOTEBOOK_SOURCE_FAILED, ngược lại sẽ là NOTEBOOK_SOURCE_STATUS_UPDATED. Việc xác định eventType chính xác giúp client có thể nhận biết được ý nghĩa của sự kiện và cập nhật giao diện người dùng một cách phù hợp.
     * @param vectorStatus
     * @return
     */
    private SystemEventType resolveStatusEventType(NoteBookSourceEntity.VectorStatus vectorStatus) {
        if (vectorStatus == null) {
            return SystemEventType.NOTEBOOK_SOURCE_STATUS_UPDATED;
        }

        if (NoteBookSourceEntity.VectorStatus.COMPLETED.equals(vectorStatus)) {
            return SystemEventType.NOTEBOOK_SOURCE_COMPLETED;
        }

        if (NoteBookSourceEntity.VectorStatus.FAILED.equals(vectorStatus)) {
            return SystemEventType.NOTEBOOK_SOURCE_FAILED;
        }

        return SystemEventType.NOTEBOOK_SOURCE_STATUS_UPDATED;
    }

    /**
     * Giải mã trạng thái xóa của source notebook. Phương thức này sẽ được sử dụng để chuyển đổi trạng thái xóa nhận được từ database (có thể là null, ACTIVE, PENDING_DELETE hoặc DELETE_FAILED) thành enum DataIngestionDeleteStatus tương ứng trong hệ thống. Nếu trạng thái nhận được là null thì phương thức sẽ trả về ACTIVE để đảm bảo hệ thống vẫn hoạt động ổn định mà không bị lỗi do trạng thái null.
     * @param source
     * @return
     */
    private DataIngestionDeleteStatus resolveDeleteStatus(NoteBookSourceEntity source) {
        return source.getDeleteStatus() == null ? DataIngestionDeleteStatus.ACTIVE : source.getDeleteStatus();
    }

    /**
     * Giải mã tên đơn vị (unit name) để sử dụng làm thông tin metadata khi gửi payload lên ingestion service. Đối với source notebook có organizationId hợp lệ thì sẽ lấy tên tổ chức tương ứng từ OrganizationService, ngược lại sẽ sử dụng tên notebook nếu có hoặc fallback sang "notebook" nếu không có tên notebook. Việc giải mã tên đơn vị chính xác giúp cung cấp thông tin đầy đủ và chính xác cho ingestion service, từ đó hỗ trợ việc quản lý và phân loại các nguồn dữ liệu một cách hiệu quả hơn.
     * @param source
     * @return
     */
    private String resolveUnitName(NoteBookSourceEntity source) {
        UUID orgId = source.getOrganizationId();
        if (orgId != null) {
            try {
                return organizationService.getEntityById(orgId).getName();
            } catch (Exception ignored) {
                // fallback below
            }
        }

        return source.getNoteBook() == null ? "notebook" : source.getNoteBook().getTitle();
    }

    /**
     * Giải mã callback URL để sử dụng khi gửi payload lên ingestion service. Hệ thống sẽ ưu tiên sử dụng URL được cấu hình riêng cho notebook source callback nếu có, ngược lại sẽ fallback sang URL chung cho data ingestion callback nếu có, nếu cả hai đều không có thì sẽ trả về null. Việc giải mã callback URL chính xác giúp đảm bảo rằng ingestion service có thể gửi phản hồi trạng thái về đúng endpoint đã đăng ký, từ đó hệ thống có thể cập nhật trạng thái vector của source notebook một cách kịp thời và chính xác.
     * @return
     */
    private String resolveCallbackUrl() {
        if (appProperties.getIntegration() != null
                && appProperties.getIntegration().getNotebookSourceCallback() != null
                && appProperties.getIntegration().getNotebookSourceCallback().getUrl() != null
                && !appProperties.getIntegration().getNotebookSourceCallback().getUrl().trim().isEmpty()) {
            return appProperties.getIntegration().getNotebookSourceCallback().getUrl().trim();
        }
        return null;
    }

    /**
     * Giải mã tên người dùng để sử dụng làm thông tin metadata khi gửi payload lên ingestion service. Hệ thống sẽ lấy ownerId từ source notebook, sau đó truy vấn UserService để lấy thông tin người dùng tương ứng và trả về userName. Nếu không lấy được ownerId hoặc không tìm thấy người dùng tương ứng thì sẽ fallback sang "notebook-user". Việc giải mã tên người dùng chính xác giúp cung cấp thông tin đầy đủ và chính xác cho ingestion service, từ đó hỗ trợ việc quản lý và phân loại các nguồn dữ liệu một cách hiệu quả hơn.
     * @param source
     * @return
     */
    private String resolveUserName(NoteBookSourceEntity source) {
        if (source.getOwnerId() == null) {
            return "notebook-user";
        }

        try {
            return userService.getEntityById(source.getOwnerId()).getUserName();
        } catch (Exception ignored) {
            return "notebook-user";
        }
    }

    /**
     * Giải mã ngoại lệ CompletionException để lấy ra nguyên nhân gốc (root cause) và trả về dưới dạng RuntimeException. Phương thức này sẽ được sử dụng để xử lý các ngoại lệ phát sinh trong quá trình gọi các phương thức bất đồng bộ (asynchronous) có thể ném ra CompletionException, nhằm mục đích lấy ra nguyên nhân gốc của lỗi để có thể xử lý hoặc thông báo lỗi một cách chính xác hơn. Nếu nguyên nhân gốc là một RuntimeException thì sẽ trả về nguyên nhân đó, ngược lại sẽ trả về một AppException với status UNEXPECTED để đảm bảo hệ thống vẫn hoạt động ổn định mà không bị lỗi do ngoại lệ không mong muốn.
     * @param exception
     * @return
     */
    private RuntimeException unwrapCompletionException(CompletionException exception) {
        Throwable cause = exception;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }

        if (cause instanceof RuntimeException runtimeException) {
            return runtimeException;
        }

        return new AppException(ApiResponseStatus.UNEXPECTED);
    }

    /**
     * Xử lý upload một file và tạo source notebook tương ứng. Phương thức này sẽ được gọi khi người dùng muốn thêm một file làm nguồn dữ liệu cho notebook. Hệ thống sẽ thực hiện upload file lên MinIO, sau đó tạo một bản ghi NoteBookSourceEntity với thông tin liên quan đến file đã upload, cuối cùng gửi source notebook mới tạo lên ingestion service để xử lý embedding. Kết quả trả về là response DTO chứa thông tin chi tiết của source notebook đã được tạo và gửi lên ingestion service.
     * @param noteBookId
     * @param file
     * @param userId
     * @param orgId
     * @return
     */
    private NoteBookSourceResponseDto uploadSingleFileAndAttach(UUID noteBookId, MultipartFile file, UUID userId, UUID orgId) {
        // Rào chắn upload: giới hạn dung lượng và loại file
        uploadConfigService.validateFile(UploadType.NOTEBOOK, file);

        String originalName = file.getOriginalFilename();
        String displayName = (originalName == null || originalName.isBlank())
                ? "unnamed-source"
                : originalName;

        if (noteBookSourceRepository.existsByNoteBookIdAndDisplayNameAndSourceType(
                noteBookId,
                displayName,
                NoteBookSourceEntity.SourceType.FILE)) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_ALREADY_EXISTS);
        }

        String objectPath = minioService.upload(
                file,
                userId.toString(),
                noteBookId.toString(),
                notebookBucket());

        NoteBookEntity noteBook = noteBookService.getEntityById(noteBookId);
        NoteBookSourceEntity entity = NoteBookSourceEntity.builder()
                .noteBook(noteBook)
                .note(null)
                .sourceType(NoteBookSourceEntity.SourceType.FILE)
                .displayName(displayName)
                .rawContent(null)
                .filePath(objectPath)
                .summary(null)
                .metadata(null)
                .vectorStatus(NoteBookSourceEntity.VectorStatus.CREATED)
                .jobId(null)
                .ownerId(userId)
                .organizationId(orgId)
                .deleteStatus(DataIngestionDeleteStatus.ACTIVE)
                .build();

        NoteBookSourceEntity savedEntity = noteBookSourceRepository.save(entity);
        return dispatchSourceForIngestion(savedEntity);
    }

    /**
     * Lấy entity của source notebook dựa trên noteBookId và sourceId, đồng thời kiểm tra xem source notebook có thuộc về notebook tương ứng với noteBookId hay không. Nếu không tìm thấy source notebook
     * @param noteBookId
     * @param sourceId
     * @return
     */
    private NoteBookSourceEntity getSourceEntity(UUID noteBookId, UUID sourceId) {
        return noteBookSourceRepository.findByNoteBookIdAndId(noteBookId, sourceId)
                .orElseThrow(() -> new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS));
    }

    /**
     * Kiểm tra xem source notebook có đủ điều kiện để tải xuống hay không. Đối với source có kiểu FILE, hệ thống sẽ kiểm tra xem filePath đã tồn tại và hợp lệ hay chưa, nếu không
     * @param source
     */
    private void validateDownloadableSource(NoteBookSourceEntity source) {
        if (!NoteBookSourceEntity.SourceType.FILE.equals(source.getSourceType())
                || source.getFilePath() == null
                || source.getFilePath().isBlank()) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_NOT_EXISTS);
        }
    }

    /**
     * Giải mã tên file để sử dụng làm fileName khi trả về cho client khi tải xuống source notebook. Đối với source có kiểu FILE, nếu trường displayName có giá trị hợp lệ thì sẽ sử dụng displayName làm fileName, ngược lại sẽ sử dụng tên file gốc từ filePath nếu có hoặc fallback sang id của source nếu không có tên file gốc. Việc giải mã tên file chính xác giúp cung cấp trải nghiệm người dùng tốt hơn khi tải xuống source notebook, thay vì chỉ nhận được một tên file mặc định không có ý nghĩa.
     * @param source
     * @return
     */
    private String resolveFileName(NoteBookSourceEntity source) {
        if (source.getDisplayName() != null && !source.getDisplayName().isBlank()) {
            return source.getDisplayName();
        }

        Path filePath = Path.of(source.getFilePath());
        Path fileName = filePath.getFileName();
        return fileName == null ? source.getId().toString() : fileName.toString();
    }

    /**
     * Chuẩn hóa chuỗi văn bản bằng cách loại bỏ khoảng trắng ở đầu và cuối, nếu sau khi loại bỏ khoảng trắng mà chuỗi trở nên rỗng thì sẽ trả về null. Phương thức này sẽ được sử dụng để đảm bảo rằng các trường văn bản như displayName, summary, metadata, v.v. được lưu trữ trong database một cách nhất quán và không chứa các giá trị không mong muốn như chuỗi rỗng hoặc chỉ chứa khoảng trắng.
     * @param value
     * @return
     */
    private String normalizeText(String value) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Lấy tóm tắt (summary) của source notebook từ ingestion service sau khi hoàn thành xử lý embedding. Phương thức này sẽ được gọi sau khi nhận được trạng thái COMPLETED từ ingestion service, nhằm mục đích lấy tóm tắt đã được tạo ra trong quá trình xử lý embedding để lưu vào trường summary của NoteBookSourceEntity. Nếu không lấy được tóm tắt hoặc có lỗi xảy ra trong quá trình gọi ingestion service, phương thức sẽ trả về null để đảm bảo hệ thống vẫn hoạt động ổn định mà không bị lỗi do ngoại lệ không mong muốn.
     * <p>
     * Kết quả được làm sạch bằng {@link AiTextSanitizer#sanitize(String, boolean)} —
     * dù là mode cũ ingestion {@code /summarize} thì model phía sau vẫn có thể trả về
     * khối suy luận hoặc nhãn "Summary:".
     * @param sourceId
     * @return
     */
    private String fetchNotebookSourceSummary(UUID sourceId) {
        try {
            IngestionSummaryResponseDto summaryResponse = ingestionService.getIngestionSummary(sourceId.toString());
            return AiTextSanitizer.sanitize(
                    summaryResponse == null ? null : summaryResponse.getSummary(), false);
        } catch (Exception exception) {
            log.error("Failed to fetch ingestion summary for notebook source ID: {}", sourceId, exception);
            return null;
        }
    }

    /**
     * Chế độ mới: trigger source-guide (NotebookLM) để RAG service sinh summary bất đồng bộ.
     * Kết quả sẽ được RAG service callback về webhook /sources/source-guide/status.
     * Nếu trigger lỗi, scheduler syncCompletedSourceGuides (dùng GET) sẽ lấy lại sau.
     * <p>
     * Request gửi kèm {@code generation_instruction} để neo chất lượng summary cho các
     * model nhỏ ({@code gpt-oss-20b}): chỉ dẫn rõ ngôn ngữ đầu ra và cấu trúc mong muốn,
     * thay vì để model tự suy diễn (nguyên nhân phổ biến khiến summary lẫn phần suy luận
     * hoặc trả về tiếng Anh trong khi tài liệu là tiếng Việt).
     * <p>
     * Chỉ dẫn đọc từ System Setting {@code ai.sourceGuide.generationInstruction} — admin
     * chỉnh được qua UI mà không cần deploy lại.
     *
     * @param source source cần sinh summary (đã được set summaryStatus trước khi gọi)
     */
    private void triggerSourceGuideForSource(NoteBookSourceEntity source) {
        try {
            RagSourceGuideRequestDto requestDto = RagSourceGuideRequestDto.builder()
                    .fileId(source.getId().toString())
                    .notebookId(source.getNoteBook() == null ? null : source.getNoteBook().getId().toString())
                    .organizationId(source.getOrganizationId() == null ? null : source.getOrganizationId().toString())
                    .scopes(List.of("personal"))
                    .userId(source.getOwnerId() == null ? null : source.getOwnerId().toString())
                    .forceRegenerate(false)
                    .language(resolveSummaryLanguage())
                    .generationInstruction(resolveSummaryGenerationInstruction())
                    .callbackUrl(resolveSourceGuideCallbackUrl())
                    .build();

            RagSourceGuideResponseDto response = ragApiService.triggerSourceGuide(requestDto);
            log.info("Triggered source guide for notebook source ID: {}, status={}",
                    source.getId(), response == null ? null : response.getStatus());
        } catch (Exception exception) {
            log.error("Failed to trigger source guide for notebook source ID: {}", source.getId(), exception);
            registerSummaryFailure(source,
                    "Trigger source-guide thất bại: " + exception.getMessage(),
                    maxSummaryRetryAttempts());
        }
    }

    /**
     * Ngôn ngữ mong muốn cho summary source-guide. Đọc từ system setting
     * {@code system.language} (mặc định "vi") để summary khớp ngôn ngữ giao diện hệ thống,
     * tránh model trả về tiếng Anh cho tài liệu tiếng Việt.
     */
    private String resolveSummaryLanguage() {
        String language = systemSettingService.getString("system.language", DEFAULT_SUMMARY_LANGUAGE);
        return (language == null || language.isBlank()) ? DEFAULT_SUMMARY_LANGUAGE : language.trim();
    }

    /**
     * Chỉ dẫn sinh summary đọc từ System Setting, fallback về giá trị mặc định trong
     * {@link NotebookSourceSummaryConfig} khi setting chưa có hoặc rỗng.
     */
    private String resolveSummaryGenerationInstruction() {
        String instruction = systemSettingService.getString(
                NotebookSourceSummaryConfig.KEY_SUMMARY_GENERATION_INSTRUCTION,
                NotebookSourceSummaryConfig.DEFAULT_SUMMARY_GENERATION_INSTRUCTION);
        return (instruction == null || instruction.isBlank())
                ? NotebookSourceSummaryConfig.DEFAULT_SUMMARY_GENERATION_INSTRUCTION
                : instruction.trim();
    }

    /**
     * Số lần thử sinh summary tối đa, đọc từ System Setting
     * {@code ai.sourceGuide.maxRetryAttempts}, fallback {@link NotebookSourceSummaryConfig#DEFAULT_MAX_SUMMARY_RETRY_ATTEMPTS}.
     * Giá trị &lt;= 0 hoặc không parse được → dùng mặc định.
     */
    private int maxSummaryRetryAttempts() {
        int configured = systemSettingService.getInt(
                NotebookSourceSummaryConfig.KEY_MAX_SUMMARY_RETRY_ATTEMPTS,
                NotebookSourceSummaryConfig.DEFAULT_MAX_SUMMARY_RETRY_ATTEMPTS);
        return configured > 0
                ? configured
                : NotebookSourceSummaryConfig.DEFAULT_MAX_SUMMARY_RETRY_ATTEMPTS;
    }

    /**
     * Giải mã callback URL cho source-guide webhook. Tái dùng cấu hình integration.notebook-source-callback.url
     * (cùng host/base path), chỉ thay suffix path /ingestion/webhook/status → /source-guide/webhook/status.
     * @return
     */
    private String resolveSourceGuideCallbackUrl() {
        String callbackUrl = resolveCallbackUrl();
        if (callbackUrl == null || callbackUrl.isBlank()) {
            return null;
        }

        if (callbackUrl.endsWith("/ingestion/webhook/status")) {
            return callbackUrl.substring(0, callbackUrl.length() - "/ingestion/webhook/status".length())
                    + "/source-guide/webhook/status";
        }

        log.warn("Cannot derive source-guide callback URL from notebook-source-callback URL: {}", callbackUrl);
        return null;
    }

    /**
     * Tên bucket MinIO dùng cho source của Notebook — đọc từ cấu hình {@code minio.notebook-bucket}.
     */
    private String notebookBucket() {
        return appProperties.getMinio().getNotebookBucket();
    }

    /**
     * Xử lý upload một chuỗi văn bản dưới dạng file và tạo source notebook tương ứng. Phương thức này sẽ được gọi khi người dùng muốn thêm một chuỗi văn bản làm nguồn dữ liệu cho notebook. Hệ thống sẽ tạo một file tạm thời chứa nội dung của chuỗi văn bản, sau đó thực hiện upload file này lên MinIO, cuối cùng tạo một bản ghi NoteBookSourceEntity với thông tin liên quan đến file đã upload và gửi source notebook mới tạo lên ingestion service để xử lý embedding. Kết quả trả về là đường dẫn của file đã được upload trên MinIO, sau đó sẽ được lưu vào trường filePath của NoteBookSourceEntity để sử dụng làm payload khi gửi lên ingestion service.
     * @param noteBookId
     * @param userId
     * @param displayName
     * @param content
     * @return
     */
    private String uploadTemporaryTextFileAndStore(UUID noteBookId, UUID userId, String displayName, String content) {
        String normalizedContent = normalizeText(content);
        if (normalizedContent == null) {
            throw new AppException(ApiResponseStatus.NOTEBOOK_SOURCE_PAYLOAD_REQUIRED);
        }

        String baseName = normalizeText(displayName);
        if (baseName == null) {
            baseName = "unnamed-source";
        }
        String fileName = baseName.endsWith(".txt") ? baseName : baseName + ".txt";

        Path tempFilePath = null;
        try {
            tempFilePath = Files.createTempFile("notebook-source-", ".txt");
            Files.writeString(
                    tempFilePath,
                    normalizedContent,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.TRUNCATE_EXISTING);

            long size = Files.size(tempFilePath);
            try (InputStream stream = Files.newInputStream(tempFilePath)) {
                return minioService.upload(
                        stream,
                        size,
                        fileName,
                        MediaType.TEXT_PLAIN_VALUE,
                        userId.toString(),
                        noteBookId.toString(),
                        notebookBucket());
            }
        } catch (IOException exception) {
            throw new AppException(ApiResponseStatus.DATA_INGESTION_UPLOAD_FAILED);
        } finally {
            if (tempFilePath != null) {
                try {
                    Files.deleteIfExists(tempFilePath);
                } catch (IOException ignored) {
                    // Ignore cleanup failure of temp file.
                }
            }
        }
    }
}
