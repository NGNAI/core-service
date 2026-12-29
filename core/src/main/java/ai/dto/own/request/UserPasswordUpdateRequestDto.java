package ai.dto.own.request;

import ai.constant.InputValidateKey;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.experimental.FieldDefaults;

@Data
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UserPasswordUpdateRequestDto {
    @NotBlank(message = InputValidateKey.USER_PASSWORD_CAN_NOT_BE_NULL_OR_EMPTY)
    String oldPassword;
    @NotBlank(message = InputValidateKey.USER_PASSWORD_CAN_NOT_BE_NULL_OR_EMPTY)
    // Dùng @Size (độ dài ký tự) thay vì @Min (so sánh số học) — @Min trên String sẽ parse
    // chuỗi thành số nên các mật khẩu như "P@ssw0rd" bị từ chối sai.
    // max = 72 theo giới hạn cứng của BCrypt (byte UTF-8), tránh lỗi 500 khi encode.
    @Size(min = 5, max = 72, message = InputValidateKey.INVALID_PASSWORD)
    String newPassword;
}
