package com.qmdm.controller;

import com.qmdm.dto.artifact.DeviceArtifactDto;
import com.qmdm.dto.artifact.DeviceFileListingDto;
import com.qmdm.model.DeviceArtifact;
import com.qmdm.service.ArtifactService;
import com.qmdm.service.AuditService;
import com.qmdm.service.DeviceFileService;
import com.qmdm.util.ArtifactFilenamePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Артефакты удалённой поддержки для панели (B3).
 *
 * <p><b>Права.</b> Чтение ({@code device:read}) — артефакты относятся к карточке устройства.
 * События об артефактах при этом адресуются ADMIN/OPERATOR: содержимое экрана рабочего
 * места не должно видеть только читающий (VIEWER).
 *
 * <p><b>Раздача содержимого — только отсюда.</b> Публичный {@code /files/**} отдаёт всё
 * содержимое {@code /app/uploads} без авторизации, поэтому артефакты лежат в отдельном
 * каталоге, а скачивание идёт через {@link #content} под JWT. Заголовки ответа запрещают
 * кэширование и MIME-сниффинг: содержимое — приватные данные
 * ({@code 04-security-mdm.md} §6, §7).
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ArtifactController {

    private final ArtifactService artifactService;
    private final DeviceFileService deviceFileService;
    private final AuditService auditService;

    /**
     * Артефакты устройства (снимки экрана, выгруженные файлы).
     *
     * <p>DTO отдаёт {@code downloadUrl} — внутренний путь панели, а не путь на диске:
     * раскладка хранилища наружу не уходит.
     */
    @GetMapping("/devices/{deviceId}/artifacts")
    @PreAuthorize("hasAuthority('device:read')")
    public List<DeviceArtifactDto> listArtifacts(@PathVariable String deviceId) {
        return artifactService.listByDevice(deviceId);
    }

    /** Снимки каталогов устройства (ответы на {@code LIST_FILES}). */
    @GetMapping("/devices/{deviceId}/file-listings")
    @PreAuthorize("hasAuthority('device:read')")
    public List<DeviceFileListingDto> listFileListings(@PathVariable String deviceId) {
        return deviceFileService.listByDevice(deviceId);
    }

    /**
     * Содержимое артефакта (скачивание).
     *
     * <p>Отдаётся стримом. Заголовки: {@code no-store} (приватные данные не кэшировать),
     * {@code nosniff} (браузер не должен «догадываться» о типе) и {@code attachment}
     * с <b>читаемым</b> именем файла — вид артефакта + имя устройства + время
     * ({@link ArtifactFilenamePolicy}). Имя из БД очищено при сохранении, но фильтруется
     * повторно: значение пришло с устройства, а заголовок — чувствительная точка
     * (защита от инъекции заголовка, {@code 04-security-mdm.md} §2.4).
     */
    @GetMapping("/artifacts/{id}/content")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Resource> content(@PathVariable Long id) {
        DeviceArtifact artifact = artifactService.getReady(id);
        Resource resource = new InputStreamResource(artifactService.openContent(artifact));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(artifact.getMime() != null
                ? artifact.getMime() : MediaType.APPLICATION_OCTET_STREAM_VALUE));
        headers.setCacheControl("no-store");
        headers.add("X-Content-Type-Options", "nosniff");
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(downloadFilename(artifact), StandardCharsets.UTF_8)
                .build());
        if (artifact.getSizeBytes() != null) {
            headers.setContentLength(artifact.getSizeBytes());
        }

        // Скачивание снимка экрана — факт доступа к приватным данным, он обязан
        // быть восстановим по журналу (04-security-mdm.md §7).
        auditService.record(AuditService.ACTION_EXPORT, AuditService.ENTITY_ARTIFACT,
                String.valueOf(artifact.getId()),
                Map.of("deviceId", artifact.getDeviceId(),
                        "kind", artifact.getKind() == null ? "" : artifact.getKind()));

        log.info("Artifact downloaded: id={} deviceId={}", artifact.getId(), artifact.getDeviceId());
        return ResponseEntity.ok().headers(headers).body(resource);
    }

    /** Удаление артефакта (в т.ч. досрочное — «хранить больше не нужно»). */
    @DeleteMapping("/artifacts/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        // Аудит пишем ДО удаления: после него известен только идентификатор.
        DeviceArtifactDto removed = artifactService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_ARTIFACT,
                String.valueOf(removed.getId()),
                Map.of("deviceId", removed.getDeviceId() == null ? "" : removed.getDeviceId(),
                        "kind", removed.getKind() == null ? "" : removed.getKind()));
        return ResponseEntity.noContent().build();
    }

    /**
     * Читаемое имя файла для {@code Content-Disposition}: вид артефакта + имя устройства +
     * время получения. Формат — чистая политика {@link ArtifactFilenamePolicy}, имя
     * устройства отдаёт сервис (контроллер не обращается к БД напрямую).
     */
    private String downloadFilename(DeviceArtifact artifact) {
        return ArtifactFilenamePolicy.build(
                artifact.getKind(),
                artifact.getOriginalName(),
                artifact.getMime(),
                artifactService.deviceDisplayName(artifact.getDeviceId()),
                artifact.getUploadedAt() != null ? artifact.getUploadedAt() : artifact.getCreatedAt());
    }
}
