package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

/**
 * Данные привязки аутентификатора: секрет (Base32) и {@code otpauth}-URI для QR.
 *
 * <p><b>Секрет — чувствительные данные:</b> показывается администратору при привязке и
 * не логируется. В панели секрет скрыт до явного «Показать»; повторный вызов привязки
 * возвращает тот же (неподтверждённый) секрет, поэтому обновление страницы не ломает QR.
 */
@Data
@Builder
public class TotpSetupResponse {

    /** Секрет в Base32 (только для показа/ручного ввода; в БД хранится шифротекст). */
    private String secretBase32;
    /** URI {@code otpauth://totp/...} — источник QR-кода. */
    private String otpauthUri;
    /** Момент истечения setup-токена (epoch ms). */
    private long expiresAt;
    /**
     * Setup-токен для подтверждения привязки. Заполняется только при перепривязке
     * ({@code POST /api/auth/totp/rebind/start}) — там панель ещё не имеет токена привязки.
     * При первичной настройке токен выдан первым шагом входа и здесь не дублируется.
     */
    private String setupToken;
}
