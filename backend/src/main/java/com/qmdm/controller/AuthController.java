package com.qmdm.controller;

import com.qmdm.dto.auth.LoginRequest;
import com.qmdm.dto.auth.LoginResponse;
import com.qmdm.dto.auth.RefreshRequest;
import com.qmdm.dto.auth.TokenResponse;
import com.qmdm.dto.auth.TotpCodeRequest;
import com.qmdm.dto.auth.TotpLoginRequest;
import com.qmdm.dto.auth.TotpRecoveryReissueResponse;
import com.qmdm.dto.auth.TotpSetupConfirmRequest;
import com.qmdm.dto.auth.TotpSetupConfirmResponse;
import com.qmdm.dto.auth.TotpSetupRequest;
import com.qmdm.dto.auth.TotpSetupResponse;
import com.qmdm.dto.auth.TotpStatusResponse;
import com.qmdm.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        log.info("========== LOGIN ATTEMPT ==========");
        log.info("Username: {}", request.getUsername());
        
        try {
            AuthService.LoginOutcome outcome = authService.login(request);
            if (outcome.challenge() != null) {
                // Второй фактор (этап 2 TOTP): токены не выдаются, панель переходит на второй шаг.
                log.info("Second factor required for user: {} (status={})",
                        request.getUsername(), outcome.challenge().getStatus());
                return ResponseEntity.ok(outcome.challenge());
            }
            log.info("Login successful for user: {}", request.getUsername());
            return ResponseEntity.ok(outcome.tokens());
            
        } catch (BadCredentialsException e) {
            log.error("Bad credentials for user: {}", request.getUsername());
            Map<String, String> error = new HashMap<>();
            error.put("error", "Invalid username or password");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
            
        } catch (DisabledException e) {
            log.error("User disabled: {}", request.getUsername());
            Map<String, String> error = new HashMap<>();
            error.put("error", "User account is disabled");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
            
        } catch (LockedException e) {
            log.error("User locked: {}", request.getUsername());
            Map<String, String> error = new HashMap<>();
            error.put("error", "User account is locked");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
            
        } catch (Exception e) {
            log.error("Login failed for user: {}", request.getUsername(), e);
            Map<String, String> error = new HashMap<>();
            // Без деталей внутренней ошибки наружу (02-server-backend.md §3.1).
            error.put("error", "Internal server error");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }

    /**
     * Продление сессии по refresh-токену (ротация: выдаётся новая пара).
     *
     * <p>Контур {@code /api/auth/**} публичный ({@code permitAll}) — аутентификация здесь
     * выполняется самим refresh-токеном (опаковый секрет, хранится в БД только хешем).
     * Недействительный refresh → {@code 401} с понятным телом (панель уводит на вход).
     */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest request) {
        try {
            TokenResponse response = authService.refresh(request.getRefreshToken());
            return ResponseEntity.ok(response);
        } catch (ResponseStatusException e) {
            Map<String, String> error = new HashMap<>();
            error.put("message", e.getReason() != null ? e.getReason() : "Сессия истекла, войдите заново");
            error.put("status", "error");
            return ResponseEntity.status(e.getStatusCode()).body(error);
        }
    }

    /**
     * Выход: отзыв refresh-токена на сервере (клиент также чистит localStorage).
     * Идемпотентно: неизвестный/пустой токен не является ошибкой.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) RefreshRequest request) {
        if (request != null) {
            authService.logout(request.getRefreshToken());
        }
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------------ второй фактор (этап 2 TOTP)

    /**
     * Второй шаг входа: код аутентификатора либо одноразовый код восстановления.
     *
     * <p>Challenge одноразовый (TTL 5 мин): при успехе «сжигается», при ошибке растёт счётчик
     * (после 5 неудач токен уничтожается — {@code 429}). Коды в логи не попадают.
     */
    @PostMapping("/login/totp")
    public ResponseEntity<LoginResponse> loginTotp(@Valid @RequestBody TotpLoginRequest request) {
        return ResponseEntity.ok(authService.completeTotpLogin(request.getChallengeId(), request.getCode()));
    }

    /** Данные привязки (секрет + {@code otpauth}-URI) по setup-токену. */
    @PostMapping("/totp/setup")
    public ResponseEntity<TotpSetupResponse> setup(@Valid @RequestBody TotpSetupRequest request) {
        return ResponseEntity.ok(authService.setup(request.getSetupToken()));
    }

    /**
     * Подтверждение привязки: первый верный 6-значный код + подтверждённое сохранение
     * кодов восстановления (без него сессия не выдаётся — ADR-016 §6).
     */
    @PostMapping("/totp/setup/confirm")
    public ResponseEntity<TotpSetupConfirmResponse> confirmSetup(
            @Valid @RequestBody TotpSetupConfirmRequest request) {
        AuthService.SetupCompleted completed = authService.confirmSetup(request.getSetupToken(),
                request.getCode(), Boolean.TRUE.equals(request.getSavedRecoveryCodes()));
        LoginResponse tokens = completed.tokens();
        return ResponseEntity.ok(TotpSetupConfirmResponse.builder()
                .recoveryCodes(completed.recoveryCodes())
                .token(tokens.getToken())
                .refreshToken(tokens.getRefreshToken())
                .username(tokens.getUsername())
                .email(tokens.getEmail())
                .roles(tokens.getRoles())
                .build());
    }

    /** Состояние второго фактора («Профиль → Безопасность»). Только для аутентифицированных. */
    @GetMapping("/totp/status")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TotpStatusResponse> totpStatus(Authentication authentication) {
        return ResponseEntity.ok(authService.totpStatus(authentication.getName()));
    }

    /** Отключение второго фактора (пароль + код). Для {@code ROLE_ADMIN} — {@code 403}. */
    @PostMapping("/totp/disable")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TotpStatusResponse> disableTotp(@Valid @RequestBody TotpCodeRequest request,
                                                          Authentication authentication) {
        return ResponseEntity.ok(authService.disableTotp(authentication.getName(),
                request.getPassword(), request.getCode()));
    }

    /** Перепривязка/смена секрета (пароль + текущий код или код восстановления). */
    @PostMapping("/totp/rebind/start")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TotpSetupResponse> rebindTotp(@Valid @RequestBody TotpCodeRequest request,
                                                        Authentication authentication) {
        return ResponseEntity.ok(authService.rebindTotp(authentication.getName(),
                request.getPassword(), request.getCode()));
    }

    /** Перевыпуск одноразовых кодов восстановления (пароль + код). */
    @PostMapping("/totp/recovery-codes")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TotpRecoveryReissueResponse> reissueRecoveryCodes(
            @Valid @RequestBody TotpCodeRequest request, Authentication authentication) {
        List<String> codes = authService.reissueRecoveryCodes(authentication.getName(),
                request.getPassword(), request.getCode());
        return ResponseEntity.ok(TotpRecoveryReissueResponse.builder().recoveryCodes(codes).build());
    }

}
