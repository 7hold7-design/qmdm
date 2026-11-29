package com.qmdm.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Запрос на продление сессии: предъявление refresh-токена.
 *
 * <p>Сам refresh-токен — секрет момента; в логи не пишется ({@code 04-security-mdm.md} §1.2).
 */
@Data
public class RefreshRequest {

    @NotBlank(message = "Укажите refresh-токен")
    private String refreshToken;
}
