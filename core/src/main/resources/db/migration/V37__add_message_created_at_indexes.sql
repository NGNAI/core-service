-- V37: Bổ sung index cho public.message phục vụ dashboard thời gian thực
-- ============================================================================
-- Lý do: V1 tạo bảng `message` nhưng KHÔNG có index trên `created_at`/`type`
-- (chỉ `message_feedback_history` được đánh index). Mọi panel Grafana dạng
-- time series đều lọc `created_at` trong một khoảng thời gian → PostgreSQL
-- phải SEQ SCAN toàn bảng message (đang ~9.000 dòng, sẽ tệ dần khi tăng).
--
-- Hai index dưới đây phủ 2 kiểu truy vấn chính của dashboard:
--   1. Lọc thuần theo thời gian (tổng số message trong khoảng)
--      → idx_message_created_at (created_at)
--   2. Lọc theo thời gian + loại (user/assistant) — phổ biến nhất
--      → idx_message_type_created_at (type, created_at)
--      Cột `type` đứng trước vì nó có độ chọn lọc thấp nhưng luôn xuất hiện
--      trong WHERE, giúp index scan chỉ đọc đúng nhánh user/assistant.
--
-- ⚠️ `CREATE INDEX` (không CONCURRENTLY) sẽ giữ lock ghi trên bảng message
--    trong lúc build. Bảng hiện nhỏ (<10k dòng) nên chỉ mất vài chục ms.
--    Nếu sau này bảng lên hàng triệu dòng, hãy chạy tay bằng
--    `CREATE INDEX CONCURRENTLY` thay vì để Flyway tự chạy.
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_message_created_at
    ON public.message (created_at);

CREATE INDEX IF NOT EXISTS idx_message_type_created_at
    ON public.message (type, created_at);
