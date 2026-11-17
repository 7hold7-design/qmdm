package com.qmdm.controller;

import com.qmdm.dto.user.PasswordResetRequest;
import com.qmdm.dto.user.UserCreateRequest;
import com.qmdm.dto.user.UserDto;
import com.qmdm.dto.user.UserUpdateRequest;
import com.qmdm.service.AuditService;
import com.qmdm.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Управление учётными записями панели.
 *
 * <p>Доступ — <b>только {@code ROLE_ADMIN}</b>. Двойной барьер: правило
 * {@code /api/admin/**} → {@code hasRole("ADMIN")} в {@code SecurityConfig}
 * и {@code @PreAuthorize} здесь (как в {@code AdminPushController}).
 *
 * <p>Все действия пишутся в журнал аудита ({@code 04-security-mdm.md} §6.5, §7).
 * <b>Пароли в {@code details} не попадают</b> — только логин и состав ролей.
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final UserService userService;
    private final AuditService auditService;

    @GetMapping
    public List<UserDto> list(@RequestParam(required = false) String search) {
        return userService.findAll(search);
    }

    @GetMapping("/{id}")
    public UserDto get(@PathVariable String id) {
        return userService.findById(id);
    }

    @PostMapping
    public ResponseEntity<UserDto> create(@Valid @RequestBody UserCreateRequest request) {
        UserDto dto = userService.create(request);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_USER, dto.getId(),
                Map.of("username", safe(dto.getUsername()), "roles", dto.getRoles()));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PutMapping("/{id}")
    public UserDto update(@PathVariable String id, @Valid @RequestBody UserUpdateRequest request) {
        UserDto dto = userService.update(id, request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_USER, id,
                Map.of("username", safe(dto.getUsername()),
                        "enabled", dto.isEnabled(),
                        "roles", dto.getRoles()));
        return dto;
    }

    /** Сброс пароля. Значение пароля в аудит и логи не записывается. */
    @PostMapping("/{id}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable String id,
                                              @Valid @RequestBody PasswordResetRequest request) {
        userService.resetPassword(id, request.getNewPassword());
        auditService.record(AuditService.ACTION_PASSWORD_RESET, AuditService.ENTITY_USER, id, null);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        UserDto existing = userService.findById(id);
        userService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_USER, id,
                Map.of("username", safe(existing.getUsername())));
        return ResponseEntity.noContent().build();
    }

    private static String safe(String value) {
        return value != null ? value : "";
    }
}
