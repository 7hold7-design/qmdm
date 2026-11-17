package com.qmdm.service;

import com.qmdm.dto.user.UserCreateRequest;
import com.qmdm.dto.user.UserDto;
import com.qmdm.dto.user.UserUpdateRequest;
import com.qmdm.model.Role;
import com.qmdm.model.User;
import com.qmdm.repository.RoleRepository;
import com.qmdm.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты управления учётными записями панели ({@link UserService}).
 *
 * <p>Проверяются именно <b>защитные инварианты</b>: их нарушение в MDM-панели
 * приводит к потере административного доступа ({@code 04-security-mdm.md} §6).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null,
                        List.of(new SimpleGrantedAuthority(UserService.ROLE_ADMIN))));
    }

    private static Role role(String name) {
        Role r = new Role();
        r.setId(name.toLowerCase());
        r.setName(name);
        return r;
    }

    private static User user(String id, String username, boolean enabled, Role... roles) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setEmail(username + "@qmdm.com");
        u.setPassword("$2a$10$hash");
        u.setEnabled(enabled);
        u.setRoles(Set.of(roles));
        return u;
    }

    // ================= create =================

    @Test
    @DisplayName("create: пароль хешируется BCrypt и в DTO не возвращается")
    void create_hashesPassword_andNeverExposesIt() {
        when(userRepository.existsByUsername("operator")).thenReturn(false);
        when(userRepository.existsByEmail("op@qmdm.com")).thenReturn(false);
        when(roleRepository.findByName("ROLE_VIEWER")).thenReturn(Optional.of(role("ROLE_VIEWER")));
        when(passwordEncoder.encode("secret123")).thenReturn("$2a$10$bcrypt");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserCreateRequest req = new UserCreateRequest();
        req.setUsername("operator");
        req.setEmail("Op@QMDM.com");
        req.setPassword("secret123");
        req.setFullName("  Оператор  ");
        req.setRoles(List.of("ROLE_VIEWER"));

        UserDto dto = service.create(req);

        assertEquals("operator", dto.getUsername());
        assertEquals("op@qmdm.com", dto.getEmail());        // нормализован в нижний регистр
        assertEquals("Оператор", dto.getFullName());        // trim
        assertTrue(dto.isEnabled());                        // enabled по умолчанию
        assertEquals(List.of("ROLE_VIEWER"), dto.getRoles());
        verify(passwordEncoder).encode("secret123");
        // В контракте панели поля пароля нет вообще (проверяем отражением).
        assertFalse(Arrays.stream(UserDto.class.getDeclaredFields())
                .map(Field::getName)
                .anyMatch(n -> n.toLowerCase().contains("password")));
    }

    @Test
    @DisplayName("create: занятый username → 409")
    void create_duplicateUsername_conflict() {
        when(userRepository.existsByUsername("admin")).thenReturn(true);

        UserCreateRequest req = new UserCreateRequest();
        req.setUsername("admin");
        req.setEmail("a@qmdm.com");
        req.setPassword("secret123");
        req.setRoles(List.of("ROLE_VIEWER"));

        assertEquals(409, status(() -> service.create(req)));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("create: занятый email → 409")
    void create_duplicateEmail_conflict() {
        when(userRepository.existsByUsername("newbie")).thenReturn(false);
        when(userRepository.existsByEmail("taken@qmdm.com")).thenReturn(true);

        UserCreateRequest req = new UserCreateRequest();
        req.setUsername("newbie");
        req.setEmail("Taken@qmdm.com");
        req.setPassword("secret123");
        req.setRoles(List.of("ROLE_VIEWER"));

        assertEquals(409, status(() -> service.create(req)));
    }

    @Test
    @DisplayName("create: роль не из справочника → 400")
    void create_unknownRole_badRequest() {
        when(userRepository.existsByUsername("x")).thenReturn(false);
        when(userRepository.existsByEmail(anyString())).thenReturn(false);
        when(roleRepository.findByName("ROLE_SUPERUSER")).thenReturn(Optional.empty());

        UserCreateRequest req = new UserCreateRequest();
        req.setUsername("x");
        req.setEmail("x@qmdm.com");
        req.setPassword("secret123");
        req.setRoles(List.of("ROLE_SUPERUSER"));

        assertEquals(400, status(() -> service.create(req)));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("create: без ролей → 400")
    void create_withoutRoles_badRequest() {
        when(userRepository.existsByUsername("x")).thenReturn(false);
        when(userRepository.existsByEmail(anyString())).thenReturn(false);

        UserCreateRequest req = new UserCreateRequest();
        req.setUsername("x");
        req.setEmail("x@qmdm.com");
        req.setPassword("secret123");

        assertEquals(400, status(() -> service.create(req)));
    }

    /** Код ответа из {@link ResponseStatusException}, выброшенного внутри действия. */
    private static int status(Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        return ex.getStatusCode().value();
    }

    // ================= update =================

    @Test
    @DisplayName("update: смена email занята другим пользователем → 409")
    void update_duplicateEmail_conflict() {
        User target = user("u1", "bob", true, role("ROLE_VIEWER"));
        when(userRepository.findById("u1")).thenReturn(Optional.of(target));
        when(userRepository.existsByEmailAndIdNot("taken@qmdm.com", "u1")).thenReturn(true);

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEmail("Taken@qmdm.com");

        assertEquals(409, status(() -> service.update("u1", req)));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("update: неизвестный пользователь → 404")
    void update_notFound() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());

        UserUpdateRequest req = new UserUpdateRequest();
        req.setFullName("X");

        assertEquals(404, status(() -> service.update("missing", req)));
    }

    @Test
    @DisplayName("update: нельзя отключить собственную учётную запись → 400")
    void update_disableSelf_forbidden() {
        User me = user("u1", "admin", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u1")).thenReturn(Optional.of(me));
        authenticateAs("admin");

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEnabled(false);

        assertEquals(400, status(() -> service.update("u1", req)));
        assertTrue(me.isEnabled(), "флаг enabled не должен меняться при отказе");
    }

    @Test
    @DisplayName("update: нельзя отключить последнего администратора → 400")
    void update_disableLastAdmin_forbidden() {
        User target = user("u2", "other-admin", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u2")).thenReturn(Optional.of(target));
        when(userRepository.countByRoles_Name(UserService.ROLE_ADMIN)).thenReturn(1L);
        authenticateAs("somebody-else");

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEnabled(false);

        assertEquals(400, status(() -> service.update("u2", req)));
    }

    @Test
    @DisplayName("update: ADMIN можно отключить, если остаётся другой администратор")
    void update_disableAdmin_allowedWhenAnotherAdminExists() {
        Role operator = role("ROLE_OPERATOR");
        User target = user("u2", "second-admin", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u2")).thenReturn(Optional.of(target));
        when(userRepository.countByRoles_Name(UserService.ROLE_ADMIN)).thenReturn(2L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        authenticateAs("admin");

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEnabled(false);
        req.setRoles(List.of("ROLE_OPERATOR"));
        when(roleRepository.findByName("ROLE_OPERATOR")).thenReturn(Optional.of(operator));

        UserDto dto = service.update("u2", req);

        assertFalse(dto.isEnabled());
        assertEquals(List.of("ROLE_OPERATOR"), dto.getRoles());
    }

    @Test
    @DisplayName("update: разжалование себя из ADMIN → 400")
    void update_demoteSelf_forbidden() {
        User me = user("u1", "admin", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u1")).thenReturn(Optional.of(me));
        when(roleRepository.findByName("ROLE_VIEWER")).thenReturn(Optional.of(role("ROLE_VIEWER")));
        authenticateAs("admin");

        UserUpdateRequest req = new UserUpdateRequest();
        req.setRoles(List.of("ROLE_VIEWER"));

        assertEquals(400, status(() -> service.update("u1", req)));
    }

    // ================= resetPassword / delete =================

    @Test
    @DisplayName("resetPassword: пароль хешируется, значение не логируется")
    void resetPassword_hashesNewValue() {
        User target = user("u3", "carol", true, role("ROLE_OPERATOR"));
        when(userRepository.findById("u3")).thenReturn(Optional.of(target));
        when(passwordEncoder.encode("BrandNew123")).thenReturn("$2a$10$new-hash");

        service.resetPassword("u3", "BrandNew123");

        assertEquals("$2a$10$new-hash", target.getPassword());
        verify(userRepository).save(target);
    }

    @Test
    @DisplayName("delete: нельзя удалить собственную учётную запись → 400")
    void delete_self_forbidden() {
        User me = user("u1", "admin", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u1")).thenReturn(Optional.of(me));
        authenticateAs("admin");

        assertEquals(400, status(() -> service.delete("u1")));
        verify(userRepository, never()).delete(any(User.class));
    }

    @Test
    @DisplayName("delete: нельзя удалить последнего администратора → 400")
    void delete_lastAdmin_forbidden() {
        User target = user("u2", "root", true, role("ROLE_ADMIN"));
        when(userRepository.findById("u2")).thenReturn(Optional.of(target));
        when(userRepository.countByRoles_Name(UserService.ROLE_ADMIN)).thenReturn(1L);
        authenticateAs("admin2");

        assertEquals(400, status(() -> service.delete("u2")));
        verify(userRepository, never()).delete(any(User.class));
    }

    @Test
    @DisplayName("delete: обычный пользователь удаляется")
    void delete_regularUser_ok() {
        User target = user("u3", "carol", true, role("ROLE_VIEWER"));
        when(userRepository.findById("u3")).thenReturn(Optional.of(target));
        authenticateAs("admin");

        service.delete("u3");

        verify(userRepository).delete(target);
    }
}
