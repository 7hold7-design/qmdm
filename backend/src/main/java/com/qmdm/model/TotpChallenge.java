package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Короткоживущий токен второго фактора (challenge второго шага входа или setup-токен привязки).
 *
 * <p><b>Почему отдельная таблица, а не поле пользователя.</b> Токен должен быть
 * одноразовым, иметь срок жизни и счётчик попыток — то есть собственное состояние.
 * Паттерн хранения совпадает с refresh-токенами (V35): в БД лежит <b>только SHA-256</b>,
 * сам токен — секрет момента ({@code 04-security-mdm.md} §5.6, §7).
 *
 * <p>Схема — миграция {@code V47__users_totp.sql}; соответствие колонок проверяется
 * тестом-стражем {@code TotpChallengeSchemaTest} (дефект «missing column» на проде).
 */
@Entity
@Table(name = "totp_challenges")
@Data
@NoArgsConstructor
public class TotpChallenge {

    /** Назначение токена: второй шаг входа. */
    public static final String PURPOSE_LOGIN = "LOGIN";
    /** Назначение токена: привязка/перепривязка секрета. */
    public static final String PURPOSE_SETUP = "SETUP";

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    /** SHA-256 hex предъявляемого токена (64 символа). */
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    /** {@link #PURPOSE_LOGIN} или {@link #PURPOSE_SETUP}. */
    @Column(name = "purpose", nullable = false, length = 16)
    private String purpose;

    /** Число неудачных попыток ввода кода. */
    @Column(name = "attempts", nullable = false)
    private int attempts;

    /** Момент использования (одноразовость); {@code null} — не использован. */
    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
