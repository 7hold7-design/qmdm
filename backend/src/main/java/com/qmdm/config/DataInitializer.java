package com.qmdm.config;

import com.qmdm.model.Role;
import com.qmdm.model.User;
import com.qmdm.repository.RoleRepository;
import com.qmdm.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Bootstrap-администратор панели (единственная автоматическая запись в {@code users}).
 *
 * <p><b>Правила (решение владельца 2026-12-12; {@code ADR-016 §5},
 * {@code docs/panel-access-recovery.md} §5):</b>
 * <ul>
 *   <li>учётка уже существует — <b>ничего не делаем</b>: переменная окружения не требуется,
 *       прод с работающим администратором стартует как раньше;</li>
 *   <li>учётки нет (пустая/восстановленная БД) — пароль берётся <b>только</b> из окружения:
 *       {@code QMDM_BOOTSTRAP_ADMIN_PASSWORD} → {@code qmdm.bootstrap.admin-password};</li>
 *   <li>переменная не задана/пуста, короче {@value #MIN_PASSWORD_LENGTH} символов или равна прежнему
 *       значению по умолчанию — <b>fail-closed</b>: запуск останавливается. «Не настроено»
 *       не превращается в «поставим общеизвестный пароль»;</li>
 *   <li>пароль не логируется и не попадает в текст ошибки — в лог идёт только факт создания учётки.</li>
 * </ul>
 *
 * <p>Аутентификация bootstrap-администратора проходит штатный контур
 * ({@code ROLE_ADMIN} без 2FA → принудительная привязка TOTP при первом входе, ADR-016 §6.1).
 */
@Component
@Slf4j
public class DataInitializer implements CommandLineRunner {

    /** Логин bootstrap-администратора (историческое имя — на него ссылаются документация и контур). */
    static final String BOOTSTRAP_USERNAME = "admin";

    /** Минимальная длина — как у смены пароля в панели ({@code PasswordResetRequest}: 8..128). */
    static final int MIN_PASSWORD_LENGTH = 8;

    /**
     * Прежнее «значение по умолчанию» bootstrap-пароля. Запрещено: общеизвестный пароль панели —
     * это дыра, а не удобство разработчика. Отказ — осознанный (решение владельца 2026-12-12).
     */
    static final String FORBIDDEN_DEFAULT_PASSWORD = "admin123";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final String bootstrapPassword;

    public DataInitializer(UserRepository userRepository,
                           RoleRepository roleRepository,
                           PasswordEncoder passwordEncoder,
                           @Value("${qmdm.bootstrap.admin-password:}") String bootstrapPassword) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.bootstrapPassword = bootstrapPassword;
    }

    @Override
    public void run(String... args) {
        if (userRepository.existsByUsername(BOOTSTRAP_USERNAME)) {
            return;
        }

        String password = requireBootstrapPassword();
        Role adminRole = roleRepository.findByName("ROLE_ADMIN")
                .orElseThrow(() -> new IllegalStateException(
                        "Роль ROLE_ADMIN не найдена — bootstrap-администратор не создан"));

        User admin = new User();
        admin.setUsername(BOOTSTRAP_USERNAME);
        admin.setEmail("admin@qmdm.com");
        admin.setPassword(passwordEncoder.encode(password));
        admin.setFullName("System Administrator");
        admin.setRoles(Set.of(adminRole));
        userRepository.save(admin);

        log.warn("Bootstrap administrator '{}' created (password from environment); "
                        + "роль ROLE_ADMIN требует привязки 2FA при первом входе",
                BOOTSTRAP_USERNAME);
    }

    /**
     * Возвращает пароль из окружения или останавливает запуск (fail-closed).
     * Причины отказа перечислены в тексте ошибки; само значение не печатается никогда.
     */
    private String requireBootstrapPassword() {
        String password = bootstrapPassword == null ? "" : bootstrapPassword.trim();
        if (password.isEmpty()) {
            throw new IllegalStateException(
                    "Не задан QMDM_BOOTSTRAP_ADMIN_PASSWORD, а учётка '" + BOOTSTRAP_USERNAME
                            + "' отсутствует в БД. Задайте пароль в окружении контура (.env) или "
                            + "восстановите администратора — docs/panel-access-recovery.md");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("QMDM_BOOTSTRAP_ADMIN_PASSWORD короче "
                    + MIN_PASSWORD_LENGTH + " символов — bootstrap-пароль отклонён");
        }
        if (FORBIDDEN_DEFAULT_PASSWORD.equals(password)) {
            throw new IllegalStateException("QMDM_BOOTSTRAP_ADMIN_PASSWORD совпадает с прежним "
                    + "значением по умолчанию — оно общеизвестно и больше не принимается");
        }
        return password;
    }
}

