package com.qmdm.controller;

import com.qmdm.dto.auth.LoginRequest;
import com.qmdm.dto.auth.LoginResponse;
import com.qmdm.dto.auth.RefreshRequest;
import com.qmdm.dto.auth.TokenResponse;
import com.qmdm.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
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
            LoginResponse response = authService.login(request);
            log.info("Login successful for user: {}", request.getUsername());
            return ResponseEntity.ok(response);
            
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

}
