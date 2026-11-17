package com.qmdm.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Изменение учётной записи панели.
 *
 * <p>Намеренно <b>не содержит</b> ни {@code username}, ни {@code password}:
 * логин неизменяем (иначе ломаются активные JWT-сессии и аудит), а пароль
 * меняется только отдельной операцией сброса ({@link PasswordResetRequest}).
 */
@Data
public class UserUpdateRequest {

    @Email(message = "Некорректный email")
    @Size(max = 255, message = "Email: не более 255 символов")
    private String email;

    @Size(max = 255, message = "ФИО: не более 255 символов")
    private String fullName;

    /** {@code null} — не менять; иначе включить/отключить учётную запись. */
    private Boolean enabled;

    /** {@code null} — не менять; иначе полная замена набора ролей. */
    private List<String> roles;
}
