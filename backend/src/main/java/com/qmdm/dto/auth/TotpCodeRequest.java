package com.qmdm.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос, подтверждаемый паролем <b>и</b> кодом второго фактора:
 * отключение 2FA, перепривязка, перевыпуск кодов восстановления.
 *
 * <p>Требование пароля обязательно даже при валидной сессии: это защита от действий
 * с чужого незапертого места. Код — либо 6-значный TOTP, либо 8-значный код восстановления.
 */
@Data
public class TotpCodeRequest {

    @NotBlank(message = "Введите пароль")
    @Size(max = 128, message = "Некорректный пароль")
    private String password;

    @NotBlank(message = "Введите код")
    @Size(max = 32, message = "Некорректный код")
    @Pattern(regexp = "^[0-9\\-\\s]+$", message = "Код состоит только из цифр")
    private String code;
}
