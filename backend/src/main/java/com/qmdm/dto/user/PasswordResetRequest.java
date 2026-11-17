package com.qmdm.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Сброс пароля учётной записи панели (выполняет ADMIN).
 *
 * <p>Пароль из этого DTO немедленно хешируется BCrypt и никогда не логируется.
 */
@Data
public class PasswordResetRequest {

    @NotBlank(message = "Укажите новый пароль")
    @Size(min = 8, max = 128, message = "Пароль: от 8 до 128 символов")
    private String newPassword;
}
