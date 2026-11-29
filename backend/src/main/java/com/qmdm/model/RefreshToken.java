package com.qmdm.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Refresh-токен панели: продление сессии без повторного ввода пароля.
 *
 * <p><b>Сам токен здесь не хранится</b> — только его SHA-256 ({@link #tokenHash}).
 * Сравнение выполняется constant-time в {@code RefreshTokenService}
 * ({@code 04-security-mdm.md} §5.4, §7). Таблица не должна становиться архивом ключей.
 *
 * <p><b>Ротация.</b> При каждом продлении старый токен помечается отозванным
 * ({@link #revokedAt}) и ссылается на замену ({@link #replacedById}). Повторное
 * предъявление отозванного токена — признак компрометации: сервис отзывает всю цепочку.
 *
 * <p><b>Даты.</b> Схема — {@code TIMESTAMP WITHOUT TIME ZONE} (инвариант «одной зоны»,
 * {@code 03-api-contracts.md} §1.4), поэтому тип — {@link LocalDateTime}.
 */
@Entity
@Table(name = "refresh_tokens")
@Data
@NoArgsConstructor
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** {@code users.id} (VARCHAR(255), см. V3). */
    @Column(name = "user_id", nullable = false, length = 255)
    private String userId;

    /** SHA-256 hex предъявленного токена; сам токен не хранится. */
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** Момент отзыва: logout, ротация или инцидент повторного использования. */
    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    /** id токена, которым заменён этот (цепочка ротации). */
    @Column(name = "replaced_by_id")
    private Long replacedById;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    /**
     * Токен ещё действителен: не отозван и не просрочен.
     *
     * <p>{@link JsonIgnore} — производное свойство (геттер без поля/сеттера) не должно
     * попадать в JSON, если сущность когда-либо сериализуется (урок дефекта №43).
     * В JSONB не персистится, но правило держим единым ({@code 02-server-backend.md} §6a.2.7).
     */
    @Transient
    @JsonIgnore
    public boolean isUsable() {
        return revokedAt == null && expiresAt != null && expiresAt.isAfter(LocalDateTime.now());
    }
}
