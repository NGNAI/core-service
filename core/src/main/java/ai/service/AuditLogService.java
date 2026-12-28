package ai.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ai.dto.own.request.audit.AuditLogRequest;
import ai.dto.own.request.filter.AuditLogFilterDto;
import ai.dto.own.response.AuditLogResponseDto;
import ai.entity.postgres.AuditLogEntity;
import ai.entity.postgres.OrganizationEntity;
import ai.enums.AuditStatus;
import ai.mapper.AuditLogMapper;
import ai.model.CustomPairModel;
import ai.repository.AuditLogRepository;
import ai.repository.OrganizationRepository;
import ai.util.JwtUtil;
import ai.util.RequestContextUtil;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuditLogService {

    /**
     * Logger riêng cho audit trail — đã khai báo trong {@code logback-spring.xml}:
     * <pre>
     * &lt;logger name="AUDIT_TRAIL" level="INFO" additivity="false"&gt;
     *     &lt;appender-ref ref="AuditFile" /&gt;
     *     &lt;appender-ref ref="Console" /&gt;
     * &lt;/logger&gt;
     * </pre>
     * Nhờ {@code additivity=false} nên log audit KHÔNG đi vào root logger,
     * tránh trùng lặp với log thường. Muốn log này lên Loki thì thêm
     * {@code <appender-ref ref="LOKI" />} vào logger đó trong logback-spring.xml.
     */
    private static final org.slf4j.Logger AUDIT_LOGGER =
            org.slf4j.LoggerFactory.getLogger("AUDIT_TRAIL");

    AuditLogRepository auditLogRepository;
    AuditLogMapper auditLogMapper;
    RequestContextUtil requestContextUtil;
    OrganizationRepository organizationRepository;

    /**
     * Bất đồng bộ ghi log. 
     * Sử dụng trong hầu hết các trường hợp để tránh ảnh hưởng đến hiệu năng của luồng chính. 
     * Trong trường hợp caller cần đảm bảo log đã được ghi trước khi tiếp tục, có thể sử dụng method recordSync.
     * @param request
     */
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditLogRequest request) {
        try {
            AuditLogEntity.AuditLogEntityBuilder builder = AuditLogEntity.builder()
                    .action(request.getAction())
                    .resource(request.getResource())
                    .resourceId(truncate(request.getResourceId(), 128))
                    .resourceName(truncate(request.getResourceName(), 512))
                    .description(truncate(request.getDescription(), 1024))
                    .userId(request.getUserId() != null ? request.getUserId() : JwtUtil.getUserId())
                    .userName(request.getUserName() != null
                            ? request.getUserName()
                            : requestContextUtil.userName(
                                    request.getUserId() != null ? request.getUserId() : JwtUtil.getUserId()))
                    .orgId(request.getOrgId() != null ? request.getOrgId() : JwtUtil.getOrgId())
                    .organizationName(request.getOrganizationName() != null
                            ? request.getOrganizationName()
                            : resolveOrgName(request.getOrgId() != null ? request.getOrgId() : JwtUtil.getOrgId()))
                    .ipAddress(request.getIpAddress() != null ? request.getIpAddress() : requestContextUtil.clientIp())
                    .userAgent(request.getUserAgent() != null ? request.getUserAgent() : requestContextUtil.userAgent())
                    .method(request.getMethod() != null ? request.getMethod() : requestContextUtil.method())
                    .path(request.getPath() != null ? request.getPath() : requestContextUtil.path())
                    .status(request.isSuccess() ? AuditStatus.SUCCESS : AuditStatus.FAILED)
                    .details(request.getDetails())
                    .errorMessage(truncate(request.getErrorMessage(), 2048));

            AuditLogEntity entity = builder.build();
            auditLogRepository.save(entity);

            // ── Ghi audit ra LOKI (logfmt) ─────────────────────────────────────
            // Mục đích: cho phép alert/dashboard theo USERNAME + IP mà KHÔNG phải
            // thêm tag vào metric Prometheus (tránh tăng cardinality).
            // Loki tách các cặp key=value thành field truy vấn được qua `| logfmt`.
            //
            // Chỉ log những field hữu ích cho việc điều tra bảo mật. Không log
            // `details` (có thể chứa dữ liệu lớn/không an toàn).
            //
            // Dùng logger "AUDIT_TRAIL" (đã khai báo trong logback-spring.xml)
            // -> đi tới AuditFile + Console + LOKI.
            AUDIT_LOGGER.info("audit action={} resource={} status={} user={} ip={} org={} method={} path={} error={}",
                    logfmt(entity.getAction() != null ? entity.getAction().name() : null),
                    logfmt(entity.getResource() != null ? entity.getResource().name() : null),
                    request.isSuccess() ? "SUCCESS" : "FAILED",
                    logfmt(entity.getUserName()),
                    logfmt(entity.getIpAddress()),
                    logfmt(entity.getOrganizationName()),
                    logfmt(entity.getMethod()),
                    logfmt(entity.getPath()),
                    logfmt(entity.getErrorMessage()));
        } catch (Exception ex) {
            // Audit logging must never break the main flow
            log.error("Failed to persist audit log entry", ex);
        }
    }

    /**
     * Chuẩn hoá một giá trị thành token logfmt hợp lệ.
     *
     * <p>Loki parse log bằng {@code | logfmt}; định dạng yêu cầu {@code key=value}
     * trong đó value chứa khoảng trắng/ký tự đặc biệt phải bọc trong dấu nháy kép.
     * Nếu không escape, một description/user-agent có khoảng trắng sẽ làm hỏng
     * toàn bộ phần parse phía sau (các field tiếp theo bị Loki bỏ qua).
     *
     * <p>Quy tắc:
     * <ul>
     *   <li>{@code null} → {@code ""} (Loki không nhận giá trị rỗng không nháy)</li>
     *   <li>Bỏ ký tự xuống dòng (mỗi dòng log phải trên 1 line)</li>
     *   <li>Escape {@code "} và {@code \}</li>
     *   <li>Luôn bọc trong dấu nháy kép cho an toàn</li>
     * </ul>
     *
     * @param value giá trị cần chuẩn hoá
     * @return token logfmt dạng {@code "escaped-value"}
     */
    private String logfmt(String value) {
        if (value == null || value.isBlank()) {
            return "\"\"";
        }
        String sanitized = value
                .replace("\r", " ")
                .replace("\n", " ")
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
        // Giới hạn độ dài để 1 dòng log không phình to (Loki có giới hạn line size)
        int max = 200;
        if (sanitized.length() > max) {
            sanitized = sanitized.substring(0, max) + "...";
        }
        return "\"" + sanitized + "\"";
    }

    /**
     * Đồng bộ ghi log, đảm bảo log đã được lưu vào database trước khi tiếp tục. 
     * Sử dụng trong trường hợp caller cần chắc chắn log đã được ghi lại, ví dụ như trong các luồng xử lý quan trọng hoặc khi cần kiểm tra log ngay sau đó.
     * @param request
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSync(AuditLogRequest request) {
        record(request);
    }

    public CustomPairModel<Long, java.util.List<AuditLogResponseDto>> getRecentActivities(AuditLogFilterDto filterDto) {
        Page<AuditLogEntity> page = auditLogRepository.findAll(filterDto.createSpec(), filterDto.createPageable());
        return new CustomPairModel<>(page.getTotalElements(),
                auditLogMapper.entitiesToResponseDtos(page.getContent()));
    }

    public java.util.List<AuditLogResponseDto> getRecentActivities(int limit) {
        int size = limit <= 0 ? 20 : Math.min(limit, 200);
        return auditLogMapper.entitiesToResponseDtos(
                auditLogRepository.findAll(
                        org.springframework.data.domain.PageRequest.of(0, size,
                                org.springframework.data.domain.Sort.by(
                                        org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))
                ).getContent());
    }

    public Map<UUID, String> resolveOrgNames() {
        return organizationRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(OrganizationEntity::getId, OrganizationEntity::getName, (a, b) -> a));
    }

    private String resolveOrgName(UUID orgId) {
        if (orgId == null) return null;
        return organizationRepository.findById(orgId).map(OrganizationEntity::getName).orElse(null);
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() > max ? value.substring(0, max) : value;
    }

    public Page<AuditLogResponseDto> getAll(AuditLogFilterDto filterDto) {
        Page<AuditLogEntity> page = auditLogRepository.findAll(filterDto.createSpec(), filterDto.createPageable());
        return page.map(auditLogMapper::entityToResponseDto);
    }

    /**
     * Lấy danh sách hoạt động (audit log) của chính user đang đăng nhập trong org hiện tại.
     * <p>
     * Ép filter theo {@code userId} và {@code orgId} lấy từ JWT để đảm bảo user chỉ thấy
     * log của chính mình trong org hiện tại, bất kể client truyền giá trị nào trong filter.
     * 
     * @param filterDto bộ lọc (action, resource, status, from, to, keyword, phân trang) — userId/orgId bị bỏ qua
     * @return trang AuditLogResponseDto của user hiện tại
     */
    public Page<AuditLogResponseDto> getMyActivities(AuditLogFilterDto filterDto) {
        filterDto.setUserId(JwtUtil.getUserId());
        filterDto.setOrgId(JwtUtil.getOrgId());
        return getAll(filterDto);
    }

    public AuditLogResponseDto getById(UUID id) {
        return auditLogRepository.findById(id)
                .map(auditLogMapper::entityToResponseDto)
                .orElse(null);
    }

   
}
