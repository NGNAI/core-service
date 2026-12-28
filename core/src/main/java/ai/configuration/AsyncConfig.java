package ai.configuration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Cấu hình executor cho {@code @Async}.
 *
 * <p><b>Vấn đề được giải quyết (bug thật đã verify):</b>
 * {@code RequestContextHolder} lưu thông tin HTTP request (IP, User-Agent,
 * method, path) trong {@code ThreadLocal}. Method {@code @Async} chạy ở
 * <i>thread khác</i> → {@code ThreadLocal} không tồn tại ở đó →
 * {@code requestContextUtil.clientIp()} trả {@code null}.
 *
 * <p>Triệu chứng đo được trước khi sửa: dòng audit log có
 * {@code ip="" method="" path=""} dù request có header {@code X-Forwarded-For}.
 * Thread name là {@code SimpleAsyncTaskExecutor-N} → Spring Boot dùng executor
 * mặc định (không có decorator).
 *
 * <p><b>Cách sửa:</b> implement {@link AsyncConfigurer#getAsyncExecutor()} —
 * đây là API <b>chính thức</b> để chỉ định executor cho {@code @Async}.
 * (Chỉ khai báo {@code @Bean} tên {@code applicationTaskExecutor} là KHÔNG đủ
 * trên Spring Boot 4 vì auto-config vẫn có thể tạo executor riêng.)
 *
 * <p>Kèm theo {@link TaskDecorator} để propagate {@link RequestAttributes}
 * sang thread thực thi, và <b>luôn dọn dẹp</b> ở {@code finally} — nếu không,
 * thread pool tái sử dụng sẽ giữ context của request trước, khiến log của
 * request sau bị gán sai IP/user (lỗi bảo mật nghiêm trọng).
 */
@Slf4j
@Configuration
public class AsyncConfig implements AsyncConfigurer {

    /**
     * Executor mặc định cho MỌI method {@code @Async} không chỉ định tên executor.
     */
    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // Pool nhỏ là đủ: chủ yếu là audit log (I/O nhẹ) + vài tác vụ nền.
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(500);
        // Đặt prefix rõ ràng để phân biệt với SimpleAsyncTaskExecutor trong log
        executor.setThreadNamePrefix("async-audit-");
        // Hàng đợi đầy → chạy ngay trên thread gọi, KHÔNG bỏ mất audit log
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());

        // ── ĐIỂM MẤU CHỐT: propagate request context sang thread async ────────
        executor.setTaskDecorator(requestContextDecorator());

        // Chờ task đang chạy xong khi shutdown để không mất audit log cuối
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);

        executor.initialize();
        log.info("Async executor initialized: core={}, max={}, queue=500, thread-prefix=async-audit-",
                executor.getCorePoolSize(), executor.getMaxPoolSize());
        return executor;
    }

    /**
     * Copy {@link RequestAttributes} từ thread gọi sang thread chạy task.
     *
     * <p>Dùng {@code setRequestAttributes(context, true)} — tham số {@code true}
     * yêu cầu Spring tạo bản copy, tránh thread async thay đổi context của
     * request gốc.
     *
     * <p>{@code finally} <b>bắt buộc</b> phải {@code resetRequestAttributes()}:
     * thread pool được tái sử dụng, không dọn sẽ làm request kế tiếp "thấy"
     * dữ liệu IP/user của request trước đó.
     */
    private TaskDecorator requestContextDecorator() {
        return runnable -> {
            RequestAttributes context = RequestContextHolder.getRequestAttributes();
            return () -> {
                try {
                    if (context != null) {
                        RequestContextHolder.setRequestAttributes(context, true);
                    }
                    runnable.run();
                } finally {
                    // ⚠️ BẮT BUỘC: xoá ThreadLocal để không rò rỉ sang task sau
                    RequestContextHolder.resetRequestAttributes();
                }
            };
        };
    }
}
