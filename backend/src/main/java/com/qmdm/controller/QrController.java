package com.qmdm.controller;

import com.qmdm.dto.ApkSignatureDto;
import com.qmdm.service.ApkInspectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Вспомогательные операции «генератора QR-кода» панели.
 *
 * <p><b>Зачем отдельный контроллер.</b> Генерация payload живёт в {@code GroupController}
 * (цель — узел дерева), а здесь — то, что к цели не привязано: подсчёт signature checksum
 * по загруженному APK, чтобы администратор мог заполнить поле
 * {@code PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM}, не заводя APK в каталог.
 *
 * <p><b>Файл НЕ сохраняется</b> («предзагрузка для подсчёта»): пишем во временный файл,
 * считаем подпись, удаляем. В каталог «Приложения» APK попадает отдельным действием
 * ({@code POST /api/files/upload-apk-info}).
 */
@RestController
@RequestMapping("/api/qr")
@RequiredArgsConstructor
@Slf4j
public class QrController {

    private final ApkInspectionService apkInspectionService;

    /**
     * Потолок размера предзагружаемого APK. Совпадает с {@code spring.servlet.multipart.max-file-size}
     * (500 МиБ) — больший файл отсекает контейнер раньше.
     */
    @Value("${qmdm.hmdm.provisioning.apk-checksum-max-bytes:524288000}")
    private long maxBytes;

    /**
     * Считает signature checksum APK (Base64url SHA-256 подписи) и метаданные.
     *
     * <p>Право — {@code device:read} (как у остального генератора): операция ничего не меняет
     * и ничего не сохраняет, а результат — публичное значение для QR. Размер ограничен, чтобы
     * «предзагрузка» не стала каналом для заливки гигабайтов.
     */
    @PostMapping("/apk-signature")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ApkSignatureDto> apkSignature(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Файл APK не передан");
        }
        if (file.getSize() > maxBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "APK больше допустимого размера (" + (maxBytes / (1024 * 1024)) + " МиБ)");
        }

        Path temp = null;
        try {
            temp = Files.createTempFile("qmdm-qr-apk-", ".apk");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            }

            ApkInspectionService.ApkMetadata meta = apkInspectionService.inspect(temp);
            if (meta.signatureChecksum() == null || meta.signatureChecksum().isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Не удалось определить подпись APK (файл повреждён или не подписан)");
            }

            ApkSignatureDto dto = new ApkSignatureDto();
            dto.setSignatureChecksum(meta.signatureChecksum());
            dto.setPackageName(meta.packageName());
            dto.setAppName(meta.appName());
            dto.setVersionName(meta.versionName());
            dto.setSizeBytes(file.getSize());
            dto.setBundle(meta.bundle());
            // Файл не сохраняем; в лог — только размер и признак контейнера (без имён/путей).
            log.info("Computed APK signature checksum: sizeBytes={}, bundle={}", file.getSize(), meta.bundle());
            return ResponseEntity.ok(dto);
        } catch (IOException e) {
            log.warn("Failed to read uploaded APK for checksum: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось прочитать APK");
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // Уборку временного файла не считаем частью операции — не роняем ответ из-за неё.
                }
            }
        }
    }
}
