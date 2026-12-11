package com.qmdm.dto.user;

import com.qmdm.model.Role;
import com.qmdm.model.User;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * Контракт панели: учётная запись панели администратора.
 *
 * <p><b>Пароль и его хеш в DTO не попадают никогда</b> ({@code 04-security-mdm.md} §1.2, §7) —
 * сущность {@link User} наружу не сериализуется, поля {@code password} здесь нет.
 */
@Data
public class UserDto {

    private String id;
    private String username;
    private String email;
    private String fullName;
    private boolean enabled;
    /** Имена ролей в формате {@code ROLE_*} (отсортированы — стабильный вывод в UI). */
    private List<String> roles;
    /**
     * Включён ли второй фактор (этап 2 TOTP) — для бейджа «2FA» в списке пользователей.
     * Секрет и коды в DTO не попадают никогда.
     */
    private boolean totpEnabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static UserDto fromEntity(User u) {
        UserDto d = new UserDto();
        d.setId(u.getId());
        d.setUsername(u.getUsername());
        d.setEmail(u.getEmail());
        d.setFullName(u.getFullName());
        d.setEnabled(u.isEnabled());
        d.setTotpEnabled(u.isTotpEnabled());
        d.setRoles(u.getRoles() == null
                ? List.of()
                : u.getRoles().stream()
                    .map(Role::getName)
                    .sorted(Comparator.naturalOrder())
                    .toList());
        d.setCreatedAt(u.getCreatedAt());
        d.setUpdatedAt(u.getUpdatedAt());
        return d;
    }
}
