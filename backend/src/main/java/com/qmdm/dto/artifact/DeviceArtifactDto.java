package com.qmdm.dto.artifact;

import com.qmdm.model.DeviceArtifact;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Артефакт удалённой поддержки для панели (B3).
 *
 * <p><b>Что здесь важно.</b> Наружу отдаётся {@code downloadUrl} — <b>внутренний путь
 * панели</b> ({@code /api/artifacts/{id}/content}), а не путь на диске. Имя объекта в
 * хранилище ({@code storageKey}) и хеш токена выгрузки наружу не уходят: администратору
 * они не нужны, а раскрывать внутреннюю раскладку хранилища не следует
 * ({@code 04-security-mdm.md} §2).
 *
 * <p>Секретов нет: {@code createdBy} — логин, {@code errorMessage} — текст с устройства,
 * очищенный сервером от путей и содержимого файла.
 */
@Data
public class DeviceArtifactDto {

    private Long id;

    /** {@code devices.device_id} (не UUID). */
    private String deviceId;

    /** {@code SCREENSHOT} | {@code PULLED_FILE}. */
    private String kind;

    /** {@code PENDING} | {@code READY} | {@code FAILED}. */
    private String status;

    /** Имя файла на устройстве (для отображения). */
    private String originalName;

    private String mime;

    private Long sizeBytes;

    /** SHA-256 содержимого — позволяет администратору сверить файл с оригиналом. */
    private String sha256;

    /** Логин запросившего администратора. */
    private String createdBy;

    /** Причина сбоя (если статус {@code FAILED}). */
    private String errorMessage;

    /** Готов ли артефакт к скачиванию (флаг вместо проверки статуса на клиенте). */
    private Boolean downloadable;

    /** Внутренний путь панели для получения содержимого; {@code null}, если файла нет. */
    private String downloadUrl;

    private LocalDateTime createdAt;

    private LocalDateTime uploadedAt;

    public static DeviceArtifactDto fromEntity(DeviceArtifact entity) {
        DeviceArtifactDto dto = new DeviceArtifactDto();
        dto.setId(entity.getId());
        dto.setDeviceId(entity.getDeviceId());
        dto.setKind(entity.getKind());
        dto.setStatus(entity.getStatus());
        dto.setOriginalName(entity.getOriginalName());
        dto.setMime(entity.getMime());
        dto.setSizeBytes(entity.getSizeBytes());
        dto.setSha256(entity.getSha256());
        dto.setCreatedBy(entity.getCreatedBy());
        dto.setErrorMessage(entity.getErrorMessage());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUploadedAt(entity.getUploadedAt());
        dto.setDownloadable(DeviceArtifact.STATUS_READY.equals(entity.getStatus())
                && entity.getStorageKey() != null);
        dto.setDownloadUrl(dto.getDownloadable() ? "/api/artifacts/" + entity.getId() + "/content" : null);
        return dto;
    }
}
