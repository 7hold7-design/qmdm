package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Состояние второго фактора пользователя («Профиль → Безопасность»).
 *
 * <p>Секрета и кодов здесь нет — только факты: включён ли фактор, когда подтверждён,
 * сколько одноразовых кодов осталось, обязателен ли он для роли и настроен ли на контуре
 * ключ шифрования (если нет — раздел объясняет, что функция недоступна).
 */
@Data
@Builder
public class TotpStatusResponse {

    /** Второй фактор включён и подтверждён. */
    private boolean enabled;
    /** Момент подтверждения привязки. */
    private LocalDateTime confirmedAt;
    /** Сколько одноразовых кодов восстановления осталось. */
    private long recoveryCodesLeft;
    /** Обязателен ли второй фактор для роли пользователя (для {@code ROLE_ADMIN} — да). */
    private boolean requiredForRole;
    /** Настроен ли ключ шифрования контура ({@code QMDM_TOTP_ENC_KEY}). */
    private boolean encryptionConfigured;
}
