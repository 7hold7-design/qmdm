package com.qmdm.service;

import com.qmdm.dto.auth.LoginRequest;
import com.qmdm.dto.auth.LoginResponse;
import com.qmdm.dto.auth.TokenResponse;
import com.qmdm.dto.auth.TotpChallengeResponse;
import com.qmdm.dto.auth.TotpSetupResponse;
import com.qmdm.model.User;
import com.qmdm.model.Role;
import com.qmdm.repository.UserRepository;
import com.qmdm.security.JwtService;
import com.qmdm.service.AuditService;
import com.qmdm.service.auth.RefreshTokenService;
import com.qmdm.service.totp.TotpChallengeService;
import com.qmdm.service.totp.TotpService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.qmdm.dto.auth.TotpStatusResponse;
import com.qmdm.model.TotpChallenge;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final RefreshTokenService refreshTokenService;
    private final AuditService auditService;
    /** Второй фактор (этап 2): политика TOTP. */
    private final TotpService totpService;
    /** Короткоживущие challenge/setup-токены второго фактора. */
    private final TotpChallengeService totpChallengeService;

    /**
     * Результат первого шага входа: либо полноценная сессия, либо требование второго фактора
     * (код аутентификатора или принудительная привязка). Ровно одно из полей не {@code null}.
     */
    public record LoginOutcome(LoginResponse tokens, TotpChallengeResponse challenge) {

        public static LoginOutcome session(LoginResponse tokens) {
            return new LoginOutcome(tokens, null);
        }

        public static LoginOutcome challenge(TotpChallengeResponse challenge) {
            return new LoginOutcome(null, challenge);
        }
    }


    /**
     * Первый шаг входа: пароль проверяет провайдер, затем решается, нужен ли второй фактор.
     *
     * <p><b>Порядок ветвей (этап 2 TOTP, ADR-016 §6):</b>
     * <ol>
     *   <li>второй фактор включён → {@code TOTP_REQUIRED} + challenge (токенов нет);</li>
     *   <li>{@code ROLE_ADMIN} без 2FA <b>и</b> настроен ключ шифрования →
     *       {@code TOTP_SETUP_REQUIRED} + ограниченный setup-токен (принудительный онбординг);</li>
     *   <li>иначе — прежняя сессия (даже для ADMIN, если ключ шифрования не настроен:
     *       иначе администраторы потеряли бы доступ — {@code plan-panel-totp-2fa.md} §9 п.1).</li>
     * </ol>
     */
    @Transactional
    public LoginOutcome login(LoginRequest request) {
        // Аутентифицируем пользователя (пароль).
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.getUsername(),
                request.getPassword()
            )
        );

        // Получаем пользователя из БД
        User user = userRepository.findByUsername(request.getUsername())
            .orElseThrow(() -> new RuntimeException("User not found"));

        // 1) Второй фактор включён — нужен код аутентификатора (токены не выдаём).
        if (user.isTotpEnabled()) {
            TotpChallengeService.Issued issued = totpChallengeService.issueLogin(user.getId());
            return LoginOutcome.challenge(TotpChallengeResponse.builder()
                    .status(TotpChallengeResponse.STATUS_REQUIRED)
                    .challengeId(issued.rawToken())
                    .expiresAt(issued.expiresAtMs())
                    .build());
        }

        // 2) Принудительный онбординг: ADMIN без 2FA (при настроенном ключе шифрования).
        if (totpService.isRequiredFor(user) && totpService.encryptionConfigured()) {
            TotpChallengeService.Issued issued = totpChallengeService.issueSetup(user.getId());
            auditService.record(AuditService.ACTION_AUTH_TOTP_SETUP, AuditService.ENTITY_USER,
                    user.getId(), Map.of("username", user.getUsername(), "reason", "required"));
            return LoginOutcome.challenge(TotpChallengeResponse.builder()
                    .status(TotpChallengeResponse.STATUS_SETUP_REQUIRED)
                    .setupToken(issued.rawToken())
                    .expiresAt(issued.expiresAtMs())
                    .build());
        }

        return LoginOutcome.session(issueTokens(user));
    }

    /**
     * Второй шаг входа: код аутентификатора или одноразовый код восстановления → полноценная сессия.
     *
     * <p>Challenge одноразовый: при успехе «сжигается», при ошибке увеличивается счётчик
     * (после {@value TotpChallengeService#MAX_ATTEMPTS} неудач токен уничтожается).
     */
    @Transactional
    public LoginResponse completeTotpLogin(String challengeId, String code) {
        TotpChallenge challenge = totpChallengeService.validate(challengeId, TotpChallenge.PURPOSE_LOGIN);
        User user = userRepository.findById(challenge.getUserId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Требуется повторный вход"));
        if (!user.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Учётная запись отключена");
        }
        TotpService.VerifyResult result = totpService.verifyCodeOrRecovery(user, code);
        if (result == TotpService.VerifyResult.REJECTED) {
            int attempts = totpChallengeService.registerFailure(challenge);
            auditService.record(AuditService.ACTION_AUTH_TOTP_FAILED, AuditService.ENTITY_USER,
                    user.getId(), Map.of("username", user.getUsername(), "attempt", attempts));
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный код");
        }
        totpChallengeService.consume(challenge);
        auditService.record(AuditService.ACTION_AUTH_TOTP_OK, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername()));
        if (result == TotpService.VerifyResult.ACCEPTED_RECOVERY) {
            auditService.record(AuditService.ACTION_AUTH_TOTP_RECOVERY_USED, AuditService.ENTITY_USER,
                    user.getId(), Map.of("username", user.getUsername(), "reason", "login"));
        }
        return issueTokens(user);
    }

    /** Выдача access + refresh — единая точка для первого и второго шага входа. */
    private LoginResponse issueTokens(User user) {
        String token = jwtService.generateToken(user);
        String refreshToken = refreshTokenService.issue(user.getId()).rawToken();
        return LoginResponse.builder()
            .token(token)
            .refreshToken(refreshToken)
            .username(user.getUsername())
            .email(user.getEmail())
            .roles(user.getRoles().stream().map(Role::getName).toList())
            .build();
    }

    /**
     * Продление сессии по refresh-токену (ротация).
     *
     * <p>Пользователь перечитывается из БД: роли могли измениться, а аккаунт — быть отключён.
     * Недействительный refresh → {@code 401} (клиент уводит на повторный вход).
     * Инцидент повторного использования токена фиксируется в аудите.
     */
    public TokenResponse refresh(String refreshToken) {
        RefreshTokenService.Rotation rotation;
        try {
            rotation = refreshTokenService.rotate(refreshToken);
        } catch (RefreshTokenService.InvalidRefreshTokenException e) {
            if (e.isReuse()) {
                // Инцидент безопасности: украденный/повторно использованный токен — в журнал.
                auditService.record(AuditService.ACTION_AUTH_TOKEN_REUSE, AuditService.ENTITY_USER,
                        e.getUserId(), Map.of("reason", "refresh_token_reuse"));
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Сессия истекла, войдите заново");
        }

        User user = userRepository.findById(rotation.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Сессия истекла, войдите заново"));
        if (!user.isEnabled()) {
            // Аккаунт отключён — refresh использовать нельзя.
            refreshTokenService.revokeAllForUser(user.getId());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Учётная запись отключена");
        }

        String access = jwtService.generateToken(user);
        auditService.record(AuditService.ACTION_AUTH_REFRESH, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername()));
        return TokenResponse.builder()
                .token(access)
                .refreshToken(rotation.rawToken())
                .expiresAt(jwtService.expirationEpochMs())
                .build();
    }

    /** Выход: отзыв предъявленного refresh-токена (идемпотентно, без ошибок). */
    public void logout(String refreshToken) {
        String userId = refreshTokenService.revoke(refreshToken);
        if (userId != null) {
            auditService.record(AuditService.ACTION_AUTH_LOGOUT, AuditService.ENTITY_USER,
                    userId, Map.of("reason", "logout"));
        }
    }

    // ------------------------------------------------------------------ второй фактор (этап 2 TOTP)

    /** Данные привязки по setup-токену (шаг «показать QR/секрет»). */
    @Transactional
    public TotpSetupResponse setup(String setupToken) {
        TotpChallenge challenge = totpChallengeService.validate(setupToken, TotpChallenge.PURPOSE_SETUP);
        User user = loadUser(challenge.getUserId());
        TotpService.SetupPayload payload = totpService.prepareSetup(user);
        return TotpSetupResponse.builder()
                .secretBase32(payload.secretBase32())
                .otpauthUri(payload.otpauthUri())
                .expiresAt(epochMs(challenge))
                .build();
    }

    /**
     * Подтверждение привязки: первый верный код + подтверждённое сохранение кодов восстановления.
     *
     * <p>По решению владельца (ADR-016 §6) после подтверждения пользователь <b>получает
     * полноценную сессию</b> — второй код вводить не требуется.
     */
    @Transactional
    public SetupCompleted confirmSetup(String setupToken, String code, boolean savedRecoveryCodes) {
        if (!savedRecoveryCodes) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Подтвердите сохранение кодов восстановления");
        }
        TotpChallenge challenge = totpChallengeService.validate(setupToken, TotpChallenge.PURPOSE_SETUP);
        User user = loadUser(challenge.getUserId());
        List<String> codes = totpService.confirmSetup(user, code);
        totpChallengeService.consume(challenge);
        auditService.record(AuditService.ACTION_AUTH_TOTP_SETUP, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername(), "reason", "confirmed"));
        return new SetupCompleted(codes, issueTokens(user));
    }

    /** Результат онбординга: одноразовые коды восстановления + выданная сессия. */
    public record SetupCompleted(List<String> recoveryCodes, LoginResponse tokens) {
    }

    /** Состояние второго фактора (для «Профиль → Безопасность»). */
    @Transactional
    public TotpStatusResponse totpStatus(String username) {
        User user = requireUser(username);
        TotpService.Status status = totpService.status(user);
        return TotpStatusResponse.builder()
                .enabled(status.enabled())
                .confirmedAt(status.confirmedAt())
                .recoveryCodesLeft(status.recoveryCodesLeft())
                .requiredForRole(status.requiredForRole())
                .encryptionConfigured(status.encryptionConfigured())
                .build();
    }
    /**
     * Отключение второго фактора (пароль + код). Для {@code ROLE_ADMIN} запрещено:
     * администратор может только сменить секрет/перепривязать (ADR-016 §6).
     */
    @Transactional
    public TotpStatusResponse disableTotp(String username, String password, String code) {
        User user = requireUser(username);
        if (totpService.isRequiredFor(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Второй фактор обязателен для администратора: доступна только перепривязка");
        }
        verifyPassword(username, password);
        TotpService.VerifyResult result = totpService.verifyCodeOrRecovery(user, code);
        if (result == TotpService.VerifyResult.REJECTED) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный код");
        }
        totpService.disable(user);
        auditService.record(AuditService.ACTION_AUTH_TOTP_DISABLED, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername()));
        if (result == TotpService.VerifyResult.ACCEPTED_RECOVERY) {
            auditService.record(AuditService.ACTION_AUTH_TOTP_RECOVERY_USED, AuditService.ENTITY_USER,
                    user.getId(), Map.of("username", user.getUsername(), "reason", "disable"));
        }
        return totpStatus(username);
    }

    /**
     * Перепривязка (смена секрета): подтверждается паролем и текущим кодом/кодом восстановления,
     * затем выдаются новый секрет и setup-токен для подтверждения привязки.
     */
    @Transactional
    public TotpSetupResponse rebindTotp(String username, String password, String code) {
        User user = requireUser(username);
        verifyPassword(username, password);
        TotpService.VerifyResult result = totpService.verifyCodeOrRecovery(user, code);
        if (result == TotpService.VerifyResult.REJECTED) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный код");
        }
        totpService.disable(user);
        TotpChallengeService.Issued issued = totpChallengeService.issueSetup(user.getId());
        TotpService.SetupPayload payload = totpService.prepareSetup(user);
        auditService.record(AuditService.ACTION_AUTH_TOTP_SETUP, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername(), "reason", "rebind"));
        if (result == TotpService.VerifyResult.ACCEPTED_RECOVERY) {
            auditService.record(AuditService.ACTION_AUTH_TOTP_RECOVERY_USED, AuditService.ENTITY_USER,
                    user.getId(), Map.of("username", user.getUsername(), "reason", "rebind"));
        }
        return TotpSetupResponse.builder()
                .secretBase32(payload.secretBase32())
                .otpauthUri(payload.otpauthUri())
                .expiresAt(issued.expiresAtMs())
                .setupToken(issued.rawToken())
                .build();
    }

    /** Перевыпуск одноразовых кодов восстановления (пароль + текущий код/код восстановления). */
    @Transactional
    public List<String> reissueRecoveryCodes(String username, String password, String code) {
        User user = requireUser(username);
        verifyPassword(username, password);
        TotpService.VerifyResult result = totpService.verifyCodeOrRecovery(user, code);
        if (result == TotpService.VerifyResult.REJECTED) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный код");
        }
        List<String> codes = totpService.reissueRecoveryCodes(user);
        auditService.record(AuditService.ACTION_AUTH_TOTP_SETUP, AuditService.ENTITY_USER,
                user.getId(), Map.of("username", user.getUsername(), "reason", "recovery-reissue"));
        return codes;
    }

    /** Пользователь по логину либо {@code 401} (сессия указывает на несуществующую учётку). */
    private User requireUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Требуется повторный вход"));
    }

    private User loadUser(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Требуется повторный вход"));
    }

    /** Проверка пароля текущего пользователя (защита операций со вторым фактором). */
    private void verifyPassword(String username, String password) {
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        } catch (BadCredentialsException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный пароль");
        }
    }

    /** Момент истечения challenge в epoch ms (колонка — стенное локальное время сервера). */
    private long epochMs(TotpChallenge challenge) {
        return challenge.getExpiresAt().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}

