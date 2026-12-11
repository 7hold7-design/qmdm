package com.qmdm.service;

import com.qmdm.dto.user.UserCreateRequest;
import com.qmdm.dto.user.UserDto;
import com.qmdm.dto.user.UserUpdateRequest;
import com.qmdm.model.Role;
import com.qmdm.model.User;
import com.qmdm.repository.RoleRepository;
import com.qmdm.repository.UserRepository;
import com.qmdm.service.totp.TotpService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Управление учётными записями панели администратора.
 *
 * <p>Контур административный: доступ проверяется на уровне контроллера
 * ({@code hasRole('ADMIN')} + правило {@code /api/admin/**} в {@code SecurityConfig}).
 *
 * <h3>Инварианты безопасности (проверяются здесь, а не «по договорённости»)</h3>
 * <ol>
 *   <li>Пароли — <b>только</b> BCrypt; значение пароля не логируется и наружу не возвращается.</li>
 *   <li>Нельзя отключить/удалить/разжаловать <b>себя</b> — иначе администратор блокирует
 *       себе доступ, и восстановление возможно только правкой БД.</li>
 *   <li>Нельзя оставить систему <b>без активного администратора</b> (последний ADMIN
 *       не может быть удалён, отключён или лишён роли).</li>
 *   <li>Логин ({@code username}) неизменяем; роли берутся только из справочника
 *       {@code roles} — произвольные строки не принимаются.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /** Имя роли администратора (в БД хранится с префиксом {@code ROLE_}). */
    public static final String ROLE_ADMIN = "ROLE_ADMIN";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    /** Второй фактор: сброс TOTP администратором (этап 2). */
    private final TotpService totpService;

    // ================= Чтение =================

    @Transactional(readOnly = true)
    public List<UserDto> findAll(String search) {
        String needle = (search == null || search.isBlank()) ? null : search.trim().toLowerCase();
        return userRepository.findAll().stream()
                .filter(u -> needle == null
                        || contains(u.getUsername(), needle)
                        || contains(u.getEmail(), needle)
                        || contains(u.getFullName(), needle))
                .map(UserDto::fromEntity)
                .sorted(Comparator.comparing(UserDto::getUsername,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    @Transactional(readOnly = true)
    public UserDto findById(String id) {
        return UserDto.fromEntity(requireUser(id));
    }

    // ================= Изменение =================

    @Transactional
    public UserDto create(UserCreateRequest request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Пользователь с таким именем уже существует");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Пользователь с таким email уже существует");
        }

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(trimToNull(request.getFullName()));
        user.setEnabled(request.getEnabled() == null || request.getEnabled());
        user.setRoles(resolveRoles(request.getRoles(), true));
        user.setPassword(passwordEncoder.encode(request.getPassword()));

        User saved = userRepository.save(user);
        log.info("Created panel user username={} enabled={} roles={}",
                saved.getUsername(), saved.isEnabled(), roleNames(saved));
        return UserDto.fromEntity(saved);
    }

    @Transactional
    public UserDto update(String id, UserUpdateRequest request) {
        User user = requireUser(id);

        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String email = request.getEmail().trim().toLowerCase();
            if (userRepository.existsByEmailAndIdNot(email, id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Пользователь с таким email уже существует");
            }
            user.setEmail(email);
        }

        if (request.getFullName() != null) {
            user.setFullName(trimToNull(request.getFullName()));
        }

        if (request.getEnabled() != null) {
            boolean disabling = user.isEnabled() && !request.getEnabled();
            if (disabling) {
                guardNotSelf(user, "Нельзя отключить собственную учётную запись");
                guardNotLastAdmin(user, "Нельзя отключить последнего администратора");
            }
            user.setEnabled(request.getEnabled());
        }

        if (request.getRoles() != null) {
            Set<Role> roles = resolveRoles(request.getRoles(), false);
            boolean losesAdmin = isAdmin(user) && roles.stream().noneMatch(this::isAdminRole);
            if (losesAdmin) {
                guardNotSelf(user, "Нельзя снять с себя роль администратора");
                guardNotLastAdmin(user, "Нельзя снять роль администратора с последнего администратора");
            }
            user.setRoles(roles);
        }

        User saved = userRepository.save(user);
        log.info("Updated panel user username={} enabled={} roles={}",
                saved.getUsername(), saved.isEnabled(), roleNames(saved));
        return UserDto.fromEntity(saved);
    }

    /** Сброс пароля учётной записи (выполняет администратор). */
    @Transactional
    public void resetPassword(String id, String newPassword) {
        User user = requireUser(id);
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        // Значение пароля в лог НЕ попадает — только факт смены.
        log.info("Reset password for panel user username={}", user.getUsername());
    }

    /**
     * Снимает второй фактор (TOTP) у пользователя — действие другого {@code ROLE_ADMIN}
     * при утере телефона и кодов восстановления (ADR-016 §6, §3.5).
     *
     * <p>Секрет и коды удаляются; при следующем входе пользователя с ролью ADMIN сработает
     * принудительная первичная настройка ({@code TOTP_SETUP_REQUIRED}).
     */
    @Transactional
    public UserDto resetTotp(String id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Пользователь не найден"));
        totpService.disable(user);
        return UserDto.fromEntity(user);
    }

    @Transactional
    public void delete(String id) {
        User user = requireUser(id);
        guardNotSelf(user, "Нельзя удалить собственную учётную запись");
        guardNotLastAdmin(user, "Нельзя удалить последнего администратора");
        userRepository.delete(user);
        log.info("Deleted panel user username={}", user.getUsername());
    }

    // ================= Инварианты и хелперы =================

    private User requireUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Пользователь не найден"));
    }

    /** Операцию над собственной учётной записью запрещаем. */
    private void guardNotSelf(User target, String message) {
        String current = currentUsername();
        if (current != null && current.equalsIgnoreCase(target.getUsername())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    /** Операцию, оставляющую систему без администратора, запрещаем. */
    private void guardNotLastAdmin(User target, String message) {
        if (!isAdmin(target)) {
            return;
        }
        if (userRepository.countByRoles_Name(ROLE_ADMIN) <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private boolean isAdmin(User user) {
        return user.getRoles() != null && user.getRoles().stream().anyMatch(this::isAdminRole);
    }

    private boolean isAdminRole(Role role) {
        return role != null && ROLE_ADMIN.equals(role.getName());
    }

    private List<String> roleNames(User user) {
        return user.getRoles() == null
                ? List.of()
                : user.getRoles().stream().map(Role::getName).sorted().toList();
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Преобразует имена ролей из запроса в сущности справочника {@code roles}.
     *
     * @param required {@code true} — набор обязателен (создание учётной записи)
     */
    private Set<Role> resolveRoles(List<String> requested, boolean required) {
        if (requested == null || requested.isEmpty()) {
            if (required) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите хотя бы одну роль");
            }
            return Set.of();
        }

        Set<Role> resolved = new LinkedHashSet<>();
        for (String name : new TreeSet<>(requested)) {
            String normalized = name == null ? "" : name.trim().toUpperCase();
            if (normalized.isEmpty()) {
                continue;
            }
            Role role = roleRepository.findByName(normalized)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Неизвестная роль: " + normalized));
            resolved.add(role);
        }

        if (resolved.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите хотя бы одну роль");
        }
        return resolved;
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth == null || !auth.isAuthenticated()) ? null : auth.getName();
    }
}


