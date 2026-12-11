package com.qmdm.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос данных привязки аутентификатора ({@code POST /api/auth/totp/setup}).
 *
 * <p>Панель на этом шаге ещё не аутентифицирована: право даёт только {@code setupToken},
 * выданный первым шагом входа (или перепривязкой). Токен живёт 10 минут и пригоден
 * только для эндпоинтов привязки.
 */
@Data
public class TotpSetupRequest {

    @NotBlank(message = "Требуется токен привязки")
    @Size(max = 64, message = "Некорректный токен привязки")
    private String setupToken;
}
