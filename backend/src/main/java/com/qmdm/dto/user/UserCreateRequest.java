package com.qmdm.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Создание учётной записи панели.
 *
 * <p>Ввод администратора считается <b>недоверенным</b> ({@code 02-server-backend.md} §2):
 * все поля валидируются, пароль в открытом виде живёт только в этом запросе и сразу
 * хешируется BCrypt.
 */
@Data
public class UserCreateRequest {

    @NotBlank(message = "Укажите имя пользователя")
    @Size(min = 3, max = 64, message = "Имя пользователя: от 3 до 64 символов")
    @Pattern(regexp = "^[A-Za-z0-9._-]+$",
            message = "Имя пользователя: только латиница, цифры, точка, дефис и подчёркивание")
    private String username;

    @NotBlank(message = "Укажите email")
    @Email(message = "Некорректный email")
    @Size(max = 255, message = "Email: не более 255 символов")
    private String email;

    @NotBlank(message = "Укажите пароль")
    @Size(min = 8, max = 128, message = "Пароль: от 8 до 128 символов")
    private String password;

    @Size(max = 255, message = "ФИО: не более 255 символов")
    private String fullName;

    /** По умолчанию учётная запись активна. */
    private Boolean enabled;

    /** Роли ({@code ROLE_ADMIN} / {@code ROLE_OPERATOR} / {@code ROLE_VIEWER}). */
    private List<String> roles;
}
