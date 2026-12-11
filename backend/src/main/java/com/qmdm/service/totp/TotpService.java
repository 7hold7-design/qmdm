package com.qmdm.service.totp;

import com.qmdm.model.Role;
import com.qmdm.model.User;
import com.qmdm.repository.UserRepository;
import com.qmdm.security.TotpSecretCipher;
import com.qmdm.util.TotpPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Политика второго фактора (TOTP) для входа в веб-панель — этап 2.
 *
 * <p><b>Принятые решения (ADR-016 §6):</b> 2FA <b>обязательна для {@code ROLE_ADMIN}</b>
 * (для остальных ролей — добровольна); календарной отсечки нет — принудительный онбординг
 * выполняется при входе ({@code TOTP_SETUP_REQUIRED}); коды восстановления — 8 штук по 8 цифр
 * ({@code XXXX-XXXX}), одноразовые, хранятся хешами; отключить 2FA ADMIN не может
 * (только перепривязка/смена секрета), сброс — другим администратором.
 *
 * <p><b>Секреты</b> ({@code 04 §1.2}): открытый секрет живёт только в памяти этой операции и в
 * ответе на привязку/перепривязку; в БД — AES-256-GCM шифротекст ({@link TotpSecretCipher});
 * коды и хеши никогда не логируются.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TotpService {

    /** Роль, для которой второй фактор обязателен (ADR-016 §6). */
    public static final String ROLE_ADMIN = "ROLE_ADMIN";

    private final UserRepository userRepository;
    private final TotpSecretCipher cipher;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Состояние 2FA пользователя (для «Профиль → Безопасность»). */
    public record Status(boolean enabled, LocalDateTime confirmedAt, long recoveryCodesLeft,
                         boolean requiredForRole, boolean encryptionConfigured) {
    }

    /** Данные привязки: секрет (Base32) и {@code otpauth}-URI для QR. */
    public record SetupPayload(String secretBase32, String otpauthUri) {
    }

    /** Итог проверки кода: принят ли и использован ли при этом код восстановления. */
    public enum VerifyResult {
        /** Код TOTP принят. */
        ACCEPTED_TOTP,
        /** Принят одноразовый код восстановления (он израсходован). */
        ACCEPTED_RECOVERY,
        /** Код не принят. */
        REJECTED
    }

    /** Второй фактор обязателен для этой роли? (ADMIN ⇒ да, ADR-016 §6.) */
    public boolean isRequiredFor(User user) {
        return user != null && user.getRoles() != null && user.getRoles().stream()
                .map(Role::getName)
                .anyMatch(ROLE_ADMIN::equals);
    }

    /** Настроен ли ключ шифрования (иначе TOTP недоступен, но вход не блокируется). */
    public boolean encryptionConfigured() {
        return cipher.encryptionConfigured();
    }

    /** Состояние 2FA пользователя. */
    public Status status(User user) {
        return new Status(user.isTotpEnabled(), user.getTotpConfirmedAt(), recoveryCodesLeft(user),
                isRequiredFor(user), cipher.encryptionConfigured());
    }

    /** Сколько одноразовых кодов восстановления осталось. */
    public long recoveryCodesLeft(User user) {
        return recoveryHashLines(user.getTotpRecoveryHashes()).size();
    }

    /**
     * Готовит секрет для привязки (идемпотентно: если секрет уже сгенерирован и не подтверждён —
     * возвращается он же, чтобы F5 не ломал уже отсканированный QR).
     */
    @Transactional
    public SetupPayload prepareSetup(User user) {
        String secret = cipher.decrypt(user.getTotpSecretEnc());
        if (secret == null) {
            secret = TotpPolicy.generateSecret(TotpPolicy.Algorithm.SHA256, secureRandom);
            String enc = cipher.encrypt(secret);
            if (enc == null) {
                throw TotpChallengeService.encryptionUnavailable();
            }
            user.setTotpSecretEnc(enc);
            user.setTotpEnabled(false);
            user.setTotpConfirmedAt(null);
            user.setTotpLastStep(null);
            userRepository.save(user);
        }
        String uri = TotpPolicy.otpauthUri("Qurity MDM", accountLabel(user), secret,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.DIGITS, TotpPolicy.STEP_SECONDS);
        return new SetupPayload(secret, uri);
    }
    /**
     * Подтверждает привязку первым верным кодом: включает второй фактор и выдаёт <b>один раз</b>
     * {@value TotpPolicy#RECOVERY_CODES} одноразовых кодов восстановления.
     *
     * @throws org.springframework.web.server.ResponseStatusException {@code 401} — неверный код;
     *         {@code 503} — не настроен ключ шифрования
     */
    @Transactional
    public List<String> confirmSetup(User user, String code) {
        String secret = requireSecret(user);
        TotpPolicy.Result result = TotpPolicy.verify(TotpPolicy.base32Decode(secret), code,
                TotpPolicy.secondsOfMillis(System.currentTimeMillis()),
                TotpPolicy.STEP_SECONDS, TotpPolicy.DIGITS, TotpPolicy.Algorithm.SHA256,
                TotpPolicy.WINDOW_STEPS, -1L);
        if (!result.ok) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.UNAUTHORIZED, "Неверный код");
        }
        user.setTotpEnabled(true);
        user.setTotpConfirmedAt(LocalDateTime.now());
        user.setTotpLastStep(result.step);
        List<String> codes = generateRecoveryCodes(user);
        userRepository.save(user);
        log.info("TOTP enabled for user id={}", user.getId());
        return codes;
    }

    /** Проверяет код второго фактора при входе (replay-guard по шагу времени). */
    @Transactional
    public boolean verifyLoginCode(User user, String code) {
        String secret = cipher.decrypt(user.getTotpSecretEnc());
        if (secret == null) {
            return false;
        }
        TotpPolicy.Result result = TotpPolicy.verify(TotpPolicy.base32Decode(secret), code,
                TotpPolicy.secondsOfMillis(System.currentTimeMillis()),
                TotpPolicy.STEP_SECONDS, TotpPolicy.DIGITS, TotpPolicy.Algorithm.SHA256,
                TotpPolicy.WINDOW_STEPS, user.getTotpLastStep() == null ? -1L : user.getTotpLastStep());
        if (!result.ok) {
            return false;
        }
        user.setTotpLastStep(result.step);
        userRepository.save(user);
        return true;
    }

    /**
     * Проверяет код TOTP <b>или</b> одноразовый код восстановления (отключение/перепривязка).
     * Израсходованный код восстановления удаляется (одноразовость).
     */
    @Transactional
    public VerifyResult verifyCodeOrRecovery(User user, String code) {
        if (verifyLoginCode(user, code)) {
            return VerifyResult.ACCEPTED_TOTP;
        }
        String candidate = TotpPolicy.normalizeRecoveryCode(code);
        if (candidate.length() != TotpPolicy.RECOVERY_LENGTH) {
            return VerifyResult.REJECTED;
        }
        String candidateHash = TotpPolicy.sha256Hex(candidate);
        List<String> remaining = new ArrayList<>();
        boolean consumed = false;
        for (String hash : recoveryHashLines(user.getTotpRecoveryHashes())) {
            if (!consumed && TotpPolicy.constantTimeEquals(hash, candidateHash)) {
                consumed = true; // использованный код в новый список не попадает
                continue;
            }
            remaining.add(hash);
        }
        if (!consumed) {
            return VerifyResult.REJECTED;
        }
        user.setTotpRecoveryHashes(String.join("\n", remaining));
        userRepository.save(user);
        log.info("TOTP recovery code used for user id={}, left={}", user.getId(), remaining.size());
        return VerifyResult.ACCEPTED_RECOVERY;
    }

    /** Перевыпускает коды восстановления (старые становятся недействительными). */
    @Transactional
    public List<String> reissueRecoveryCodes(User user) {
        if (!user.isTotpEnabled()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Второй фактор не включён");
        }
        List<String> codes = generateRecoveryCodes(user);
        userRepository.save(user);
        log.info("TOTP recovery codes reissued for user id={}", user.getId());
        return codes;
    }

    /** Снимает второй фактор: секрет, коды и replay-состояние удаляются. */
    @Transactional
    public void disable(User user) {
        user.setTotpEnabled(false);
        user.setTotpSecretEnc(null);
        user.setTotpConfirmedAt(null);
        user.setTotpRecoveryHashes(null);
        user.setTotpLastStep(null);
        userRepository.save(user);
        log.info("TOTP disabled for user id={}", user.getId());
    }
    /** Секрет пользователя либо {@code 503}, если ключ шифрования не настроен/секрет потерян. */
    private String requireSecret(User user) {
        String secret = cipher.decrypt(user.getTotpSecretEnc());
        if (secret == null) {
            throw TotpChallengeService.encryptionUnavailable();
        }
        return secret;
    }

    /** Генерирует {@value TotpPolicy#RECOVERY_CODES} кодов и сохраняет только их SHA-256-хеши. */
    private List<String> generateRecoveryCodes(User user) {
        List<String> codes = new ArrayList<>(TotpPolicy.RECOVERY_CODES);
        List<String> hashes = new ArrayList<>(TotpPolicy.RECOVERY_CODES);
        for (int i = 0; i < TotpPolicy.RECOVERY_CODES; i++) {
            String digits = TotpPolicy.generateRecoveryCode(secureRandom);
            codes.add(TotpPolicy.formatRecoveryCode(digits));
            hashes.add(TotpPolicy.recoveryCodeHash(digits));
        }
        user.setTotpRecoveryHashes(String.join("\n", hashes));
        return codes;
    }

    /** Непустые строки хешей кодов восстановления. */
    private List<String> recoveryHashLines(String stored) {
        List<String> lines = new ArrayList<>();
        if (stored == null || stored.isBlank()) {
            return lines;
        }
        for (String line : stored.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    /** Метка учётной записи для {@code otpauth}-URI (логин; e-mail — если логина нет). */
    private String accountLabel(User user) {
        if (user.getUsername() != null && !user.getUsername().isBlank()) {
            return user.getUsername();
        }
        return user.getEmail() == null ? "user" : user.getEmail();
    }
}
