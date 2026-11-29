package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

/**
 * Ответ на продление сессии: новая пара токенов (access + refresh).
 *
 * <p>Ротация обязательна: клиент обязан заменить сохранённый refresh-токен новым,
 * иначе следующее продление предъявит уже отозванный токен и сервер отклонит сессию
 * как инцидент повторного использования.
 */
@Data
@Builder
public class TokenResponse {
    /** Новый access-токен (JWT). */
    private String token;
    /** Новый refresh-токен (опаковый, взамен предъявленного). */
    private String refreshToken;
    /** Момент истечения access-токена (epoch ms) — для диагностики на клиенте. */
    private long expiresAt;
}
