package com.qmdm.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Подтверждение первичной привязки ({@code POST /api/auth/totp/setup/confirm}).
 *
 * <p>{@code savedRecoveryCodes} обязателен: до подтверждения сохранения кодов восстановления
 * полноценная сессия не выдаётся (решение владельца, ADR-016 §6 — «чекбокс я сохранил коды»).
 */
@Data
public class TotpSetupConfirmRequest {

    @NotBlank(message = "Требуется токен привязки")
    @Size(max = 64, message = "Некорректный токен привязки")
    private String setupToken;

    @NotBlank(message = "Введите код из приложения")
    @Pattern(regexp = "^[0-9]{6}$", message = "Код состоит из 6 цифр")
    private String code;

    /** Подтверждение сохранения кодов восстановления (обязательно {@code true}). */
    @NotNull(message = "Подтвердите сохранение кодов восстановления")
    private Boolean savedRecoveryCodes;
}
