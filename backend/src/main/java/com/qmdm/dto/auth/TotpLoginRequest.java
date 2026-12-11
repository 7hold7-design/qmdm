package com.qmdm.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Второй шаг входа: код аутентификатора ({@code POST /api/auth/login/totp}).
 *
 * <p>Принимается либо 6-значный код TOTP, либо 8-значный одноразовый код восстановления
 * (дефисы допустимы — нормализуются). Формат кода проверяется сервисом: коды — секреты,
 * поэтому в сообщении об ошибке причина не раскрывается.
 */
@Data
public class TotpLoginRequest {

    @NotBlank(message = "Требуется повторный вход")
    @Size(max = 64, message = "Некорректный challenge")
    private String challengeId;

    @NotBlank(message = "Введите код")
    @Size(max = 32, message = "Некорректный код")
    @Pattern(regexp = "^[0-9\\-\\s]+$", message = "Код состоит только из цифр")
    private String code;
}
