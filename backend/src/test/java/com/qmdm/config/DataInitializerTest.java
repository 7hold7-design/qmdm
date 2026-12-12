package com.qmdm.config;

import com.qmdm.model.Role;
import com.qmdm.model.User;
import com.qmdm.repository.RoleRepository;
import com.qmdm.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bootstrap-администратор: пароль только из окружения, fail-closed, запрет прежнего значения
 * по умолчанию (решение владельца 2026-12-12; {@code docs/panel-access-recovery.md} §5).
 * БД не нужна: репозитории мокаются, хеширование — настоящий {@link BCryptPasswordEncoder}.
 */
class DataInitializerTest {

    private static final String VALID = "S3cret-Panel-Pass";

    private final UserRepository users = Mockito.mock(UserRepository.class);
    private final RoleRepository roles = Mockito.mock(RoleRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private final ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);

    private DataInitializer initializer(String envPassword) {
        return new DataInitializer(users, roles, encoder, envPassword);
    }

    private void adminMissing() {
        when(users.existsByUsername(DataInitializer.BOOTSTRAP_USERNAME)).thenReturn(false);
    }

    private void adminRoleExists() {
        Role role = new Role();
        role.setName("ROLE_ADMIN");
        when(roles.findByName("ROLE_ADMIN")).thenReturn(Optional.of(role));
    }

    @Test
    void existingAdminNeedsNoEnvironmentPassword() {
        when(users.existsByUsername(DataInitializer.BOOTSTRAP_USERNAME)).thenReturn(true);

        assertDoesNotThrow(() -> initializer(null).run());

        verify(users, never()).save(any());
        verify(roles, never()).findByName(any());
    }

    @Test
    void missingAdminWithoutEnvironmentPasswordFailsClosed() {
        adminMissing();

        for (String envPassword : new String[]{null, "", "   "}) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> initializer(envPassword).run());
            assertTrue(error.getMessage().contains("QMDM_BOOTSTRAP_ADMIN_PASSWORD"),
                    "ошибка обязана называть переменную окружения");
        }
        verify(users, never()).save(any());
    }

    @Test
    void tooShortEnvironmentPasswordIsRejected() {
        adminMissing();

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> initializer("short12").run());

        assertTrue(error.getMessage().contains(String.valueOf(DataInitializer.MIN_PASSWORD_LENGTH)));
        verify(users, never()).save(any());
    }

    @Test
    void legacyDefaultPasswordIsForbiddenAndNotEchoed() {
        adminMissing();

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> initializer(DataInitializer.FORBIDDEN_DEFAULT_PASSWORD).run());

        assertFalse(error.getMessage().contains(DataInitializer.FORBIDDEN_DEFAULT_PASSWORD));
        verify(users, never()).save(any());
    }

    @Test
    void missingAdminWithEnvironmentPasswordCreatesAdminWithBcryptHash() {
        adminMissing();
        adminRoleExists();

        initializer(VALID).run();

        verify(users).save(saved.capture());
        User created = saved.getValue();
        assertEquals(DataInitializer.BOOTSTRAP_USERNAME, created.getUsername());
        assertEquals("admin@qmdm.com", created.getEmail());
        assertNotEquals(VALID, created.getPassword(), "открытый пароль в БД не хранится");
        assertTrue(created.getPassword().startsWith("$2"), "ожидается BCrypt-хеш");
        assertTrue(encoder.matches(VALID, created.getPassword()));
        assertEquals(Set.of("ROLE_ADMIN"),
                created.getRoles().stream().map(Role::getName).collect(Collectors.toSet()));
    }

    @Test
    void environmentPasswordIsTrimmed() {
        adminMissing();
        adminRoleExists();

        initializer("  " + VALID + "  ").run();

        verify(users).save(saved.capture());
        assertTrue(encoder.matches(VALID, saved.getValue().getPassword()));
    }

    @Test
    void missingAdminRoleStopsStartup() {
        adminMissing();
        when(roles.findByName("ROLE_ADMIN")).thenReturn(Optional.empty());

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> initializer(VALID).run());

        assertTrue(error.getMessage().contains("ROLE_ADMIN"));
        verify(users, never()).save(any());
    }
}
