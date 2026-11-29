package com.qmdm.service;

import com.qmdm.dto.auth.LoginRequest;
import com.qmdm.dto.auth.LoginResponse;
import com.qmdm.dto.auth.TokenResponse;
import com.qmdm.model.User;
import com.qmdm.model.Role;
import com.qmdm.repository.UserRepository;
import com.qmdm.security.JwtService;
import com.qmdm.service.AuditService;
import com.qmdm.service.auth.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final RefreshTokenService refreshTokenService;
    private final AuditService auditService;

    public LoginResponse login(LoginRequest request) {
        // Аутентифицируем пользователя
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.getUsername(),
                request.getPassword()
            )
        );

        // Получаем пользователя из БД
        User user = userRepository.findByUsername(request.getUsername())
            .orElseThrow(() -> new RuntimeException("User not found"));

        // access + refresh: access — короткоживущий JWT, refresh продлевает сессию прозрачно.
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
}

