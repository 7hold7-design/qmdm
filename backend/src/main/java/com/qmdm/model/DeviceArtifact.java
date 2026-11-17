package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Артефакт удалённой поддержки: снимок экрана или файл, выгруженный с устройства (B3).
 *
 * <p><b>Жизненный цикл.</b> Администратор отправляет команду устройству
 * ({@code REQUEST_SCREENSHOT}/{@code PULL_FILE}). Устройство заявляет артефакт
 * ({@code POST /rest/artifacts/declare}) и получает одноразовый токен, затем выгружает
 * содержимое по этому токену. Запись создаётся сразу в статусе {@link #STATUS_PENDING} —
 * запрос видим администратору, даже если устройство не ответило (тогда запись остаётся
 * {@code PENDING} и видна как «нет ответа»).
 *
 * <p><b>Секретов не содержит.</b> В {@code upload_token_hash} лежит SHA-256 одноразового
 * токена, а не токен: сама таблица не должна становиться архиваем ключей
 * ({@code 04-security-mdm.md} §7). {@code created_by} — только логин.
 */
@Entity
@Table(name = "device_artifacts")
@Data
@NoArgsConstructor
public class DeviceArtifact {

    /** Снимок экрана устройства. */
    public static final String KIND_SCREENSHOT = "SCREENSHOT";

    /** Файл, выгруженный с устройства. */
    public static final String KIND_PULLED_FILE = "PULLED_FILE";

    /** Запрошен, но содержимое ещё не получено. */
    public static final String STATUS_PENDING = "PENDING";

    /** Содержимое получено и проверено (SHA-256 совпал). */
    public static final String STATUS_READY = "READY";

    /** Устройство сообщило об ошибке либо выгрузка не прошла. */
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    /** {@link #KIND_SCREENSHOT} | {@link #KIND_PULLED_FILE}. */
    @Column(nullable = false, length = 16)
    private String kind;

    /** {@link #STATUS_PENDING} | {@link #STATUS_READY} | {@link #STATUS_FAILED}. */
    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    /**
     * Имя объекта в хранилище — <b>случайный UUID</b>, который генерирует сервер.
     * Ни один символ из пользовательского ввода в путь не попадает: это делает
     * path traversal структурно невозможным.
     */
    @Column(name = "storage_key", length = 128)
    private String storageKey;

    /** Имя файла на устройстве (как пришло) — только для отображения, в путь не попадает. */
    @Column(name = "original_name", length = 255)
    private String originalName;

    @Column(length = 128)
    private String mime;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    /** SHA-256 содержимого (hex): устройство заявляет, сервер подтверждает при выгрузке. */
    @Column(length = 64)
    private String sha256;

    /** SHA-256 одноразового токена выгрузки; сам токен не хранится. */
    @Column(name = "upload_token_hash", length = 64)
    private String uploadTokenHash;

    @Column(name = "token_expires_at")
    private LocalDateTime tokenExpiresAt;

    /** {@code commands.id}, если артефакт порождён командой. */
    @Column(name = "command_id", length = 255)
    private String commandId;

    /** Логин запросившего администратора (пароль/токен не пишутся). */
    @Column(name = "created_by", length = 128)
    private String createdBy;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Когда содержимое фактически принято (для ретеншена: не удалять то, что ещё едет). */
    @Column(name = "uploaded_at")
    private LocalDateTime uploadedAt;
}
