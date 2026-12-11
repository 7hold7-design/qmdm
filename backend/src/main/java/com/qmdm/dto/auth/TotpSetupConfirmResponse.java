package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Ответ на подтверждение привязки: <b>одноразовый</b> показ кодов восстановления.
 *
 * <p>Коды приходят только здесь (и при перевыпуске): в БД хранятся их SHA-256-хеши, повторно
 * получить значения невозможно. Панель предлагает «Скопировать все» и «Скачать .txt»
 * (файл формируется в браузере — коды не уходят на сервер повторно).
 */
@Data
@Builder
public class TotpSetupConfirmResponse {

    /** {@value com.qmdm.util.TotpPolicy#RECOVERY_CODES} кодов в формате {@code XXXX-XXXX}. */
    private List<String> recoveryCodes;

    /**
     * Сессия после успешного онбординга (решение владельца: полная сессия выдаётся сразу
     * после подтверждения сохранения кодов — второй ввод кода не требуется).
     */
    private String token;
    private String refreshToken;
    private String username;
    private String email;
    private List<String> roles;
}
