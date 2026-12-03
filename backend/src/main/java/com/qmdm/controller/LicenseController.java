package com.qmdm.controller;

import com.qmdm.dto.license.LicenseStatusDto;
import com.qmdm.license.LicenseService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Лицензия QMDM (офлайн-модель): просмотр статуса и повторное чтение файла.
 *
 * <p><b>Почему нет загрузки лицензии из панели.</b> Решение владельца — лицензия это
 * подписанный файл на volume; продукт её только читает. Загрузка «блобом» в БД создала бы
 * лишний путь записи, а подпись всё равно защищает целостность. Администратор «кладёт» новый
 * файл средствами развёртывания и нажимает «Перечитать».
 *
 * <p><b>Права.</b> Просмотр — любой пользователь с {@code device:read}; повторное чтение —
 * <b>только {@code ROLE_ADMIN}</b> (это операция над политикой всего контура, плюс запись в аудит).
 */
@Slf4j
@RestController
@RequestMapping("/api/license")
@RequiredArgsConstructor
public class LicenseController {

    private final LicenseService licenseService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public LicenseStatusDto status() {
        return licenseService.getStatus();
    }

    @PostMapping("/reload")
    @PreAuthorize("hasRole('ADMIN')")
    public LicenseStatusDto reload(Authentication authentication) {
        LicenseStatusDto status = licenseService.refresh();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("state", status.getState());
        details.put("customer", status.getCustomer());
        details.put("licenseId", status.getLicenseId());
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_LICENSE,
                status.getLicenseId(), details);
        log.info("License reloaded by {}: state={}", authentication != null ? authentication.getName() : "?",
                status.getState());
        return status;
    }
}
