package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

/**
 * Ответ на первый шаг входа, когда нужен второй фактор (этап 2 TOTP).
 *
 * <p>Возвращается вместо токенов: либо {@code TOTP_REQUIRED} (нужен код аутентификатора),
 * либо {@code TOTP_SETUP_REQUIRED} (второй фактор обязателен/не настроен — сначала привязка).
 * Именно {@code status} отличает этот ответ от обычного {@link LoginResponse}.
 *
 * <p>Токен ({@code challengeId}/{@code setupToken}) — секрет момента: в БД только его SHA-256,
 * в логи/аудит не попадает, живёт только в памяти вкладки.
 */
@Data
@Builder
public class TotpChallengeResponse {

    /** Статус второго шага: {@code TOTP_REQUIRED} | {@code TOTP_SETUP_REQUIRED}. */
    public static final String STATUS_REQUIRED = "TOTP_REQUIRED";
    /** Статус принудительной первичной настройки (обязателен для {@code ROLE_ADMIN}). */
    public static final String STATUS_SETUP_REQUIRED = "TOTP_SETUP_REQUIRED";

    private String status;
    /** Одноразовый идентификатор второго шага входа (только при {@code TOTP_REQUIRED}). */
    private String challengeId;
    /** Ограниченный токен привязки (только при {@code TOTP_SETUP_REQUIRED}, TTL 10 мин). */
    private String setupToken;
    /** Момент истечения токена (epoch ms). */
    private long expiresAt;
}
