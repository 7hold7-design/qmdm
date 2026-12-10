package com.qmdm.controller;

import com.qmdm.dto.license.LicenseStatusDto;
import com.qmdm.license.LicenseProperties;
import com.qmdm.license.LicenseService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Лицензия QMDM (офлайн-модель): просмотр статуса, загрузка файла из панели и её сброс.
 *
 * <p><b>Загрузка из панели (ранее отклонена — пересмотрено).</b> Администратор загружает
 * подписанный файл лицензии прямо в панели; содержимое хранится в {@code app_settings}
 * (ключ {@code license.content}) и становится основным источником. Это убирает обязательность
 * указания пути на сборке ({@code QMDM_LICENSE_FILE} остаётся необязательным фолбэком).
 * Подпись всё равно проверяется встроенным публичным ключом (<b>подделать нельзя</b>),
 * а содержимое проходит полную криптопроверку <b>до</b> сохранения.
 *
 * <p><b>Права.</b> Просмотр — любой пользователь с {@code device:read}; загрузка, повторное
 * чтение и сброс — <b>только {@code ROLE_ADMIN}</b> (операция над политикой всего контура,
 * плюс запись в аудит). Загрузка разрешена даже при блокирующем состоянии лицензии
 * ({@code LicenseOperationPolicy}) — иначе истёкшую лицензию нельзя было бы заменить.
 */
@Slf4j
@RestController
@RequestMapping("/api/license")
@RequiredArgsConstructor
public class LicenseController {

    private final LicenseService licenseService;
    private final LicenseProperties licenseProperties;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public LicenseStatusDto status() {
        return licenseService.getStatus();
    }

    /**
     * Загрузка файла лицензии из панели (multipart).
     *
     * <p>Тело лицензии — недоверенный ввод: размер ограничен, содержимое обязано разобраться
     * как конверт лицензии и пройти проверку подписи/отпечатка (иначе {@code 400}).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public LicenseStatusDto upload(@RequestParam("file") MultipartFile file,
                                   Authentication authentication) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Файл лицензии не передан");
        }
        // Ранняя защита от «залива»: не читаем в память файл больше допустимого предела.
        long max = Math.max(licenseProperties.getMaxUploadBytes(), 1024L);
        if (file.getSize() > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Файл лицензии превышает допустимый размер");
        }
        String raw;
        try {
            raw = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Не удалось прочитать файл лицензии");
        }
        LicenseStatusDto status = licenseService.storeUploadedLicense(raw);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_LICENSE,
                status.getLicenseId(), auditDetails(status, "upload"));
        log.info("License uploaded by {}: state={}, source={}",
                authentication != null ? authentication.getName() : "?", status.getState(),
                status.getLicenseSource());
        return status;
    }

    /** Сброс лицензии, загруженной через панель (возврат к env-источнику: inline → файл). */
    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN')")
    public LicenseStatusDto clear(Authentication authentication) {
        LicenseStatusDto status = licenseService.clearUploadedLicense();
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_LICENSE,
                null, auditDetails(status, "clear"));
        log.info("Panel-managed license cleared by {}: state={}",
                authentication != null ? authentication.getName() : "?", status.getState());
        return status;
    }

    @PostMapping("/reload")
    @PreAuthorize("hasRole('ADMIN')")
    public LicenseStatusDto reload(Authentication authentication) {
        LicenseStatusDto status = licenseService.refresh();
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_LICENSE,
                status.getLicenseId(), auditDetails(status, "reload"));
        log.info("License reloaded by {}: state={}", authentication != null ? authentication.getName() : "?",
                status.getState());
        return status;
    }

    /** Детали аудита без секретов (подпись и содержимое лицензии не пишутся). */
    private static Map<String, Object> auditDetails(LicenseStatusDto status, String action) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("action", action);
        details.put("state", status.getState());
        details.put("customer", status.getCustomer());
        details.put("licenseId", status.getLicenseId());
        details.put("source", status.getLicenseSource());
        return details;
    }
}
