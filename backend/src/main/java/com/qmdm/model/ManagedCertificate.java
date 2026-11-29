package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Публичный CA-сертификат, раздаваемый устройствам (G9).
 *
 * <p><b>Что здесь хранится.</b> Только <b>публичные</b> сертификаты (PEM) — корневые или
 * промежуточные CA, которым устройства должны доверять. Приватные ключи и пароли VPN
 * через панель <b>не передаются никогда</b> ({@code 04-security-mdm.md} §1, §4): они живут
 * на устройстве в Android Keystore.
 *
 * <p><b>Метаданные пересчитываются на сервере.</b> {@code subject}, {@code issuer},
 * {@code notBefore}, {@code notAfter} извлекаются из самого PEM через {@code CertificateFactory},
 * а не принимаются из тела запроса: иначе панель могла бы «назвать» сертификат чужим именем,
 * и администратор принял бы решение по неверным данным.
 *
 * <p>{@code sha256} — хеш содержимого PEM: используется для дедупликации на сервере и для
 * проверки целостности на устройстве (оно сверяет хеш перед {@code installCaCert}).
 */
@Entity
@Table(name = "managed_certificates")
@Data
@NoArgsConstructor
public class ManagedCertificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Имя для UI (вводит администратор; недоверенное — нормализуется в сервисе). */
    @Column(nullable = false, length = 255)
    private String name;

    @Column(length = 512)
    private String subject;

    @Column(length = 512)
    private String issuer;

    @Column(length = 128)
    private String serial;

    @Column(name = "not_before")
    private LocalDateTime notBefore;

    @Column(name = "not_after")
    private LocalDateTime notAfter;

    /** SHA-256 содержимого PEM (hex, 64 символа). */
    @Column(nullable = false, length = 64)
    private String sha256;

    /** Содержимое сертификата в формате PEM (публичный — не секрет). */
    @Column(nullable = false, columnDefinition = "text")
    private String pem;

    /** Логин загрузившего администратора (пароль/токен не пишутся). */
    @Column(name = "created_by", length = 128)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * Истёк ли срок действия сертификата на момент проверки.
     * UI показывает предупреждение, сервер не блокирует раздачу (решение администратора).
     */
    @Transient
    public boolean isExpired() {
        return notAfter != null && notAfter.isBefore(LocalDateTime.now());
    }
}
