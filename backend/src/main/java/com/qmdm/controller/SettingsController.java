package com.qmdm.controller;

import com.qmdm.dto.settings.AlertSettingsDto;
import com.qmdm.dto.settings.MapSettingsDto;
import com.qmdm.service.AlertSettingsService;
import com.qmdm.service.AppSettingsService;
import com.qmdm.service.ArtifactSettingsService;
import com.qmdm.service.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Несекретные настройки панели (раздел «Настройки»).
 *
 * <p>Чтение карты доступно всем аутентифицированным ролям (карта есть в карточке
 * устройства — VIEWER тоже её видит). Изменение — <b>только {@code ROLE_ADMIN}</b>:
 * это конфигурация контура, и правка пишется в журнал аудита
 * ({@code 04-security-mdm.md} §6.5, §7).
 *
 * <p>Путь {@code /api/settings} намеренно <b>не</b> под {@code /api/admin/**}:
 * чтение нужно всем ролям, поэтому доступ разведён через {@code @PreAuthorize} по методу.
 */
@Slf4j
@RestController
@RequestMapping("/api/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final AppSettingsService settingsService;
    private final AlertSettingsService alertSettingsService;
    private final ArtifactSettingsService artifactSettingsService;
    private final AuditService auditService;

    /** Настройки карты геолокации (шаблон тайлов, зум, атрибуция). */
    @GetMapping("/map")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public MapSettingsDto getMapSettings() {
        return settingsService.getMapSettings();
    }

    /** Изменение настроек карты — только администратор, с записью в аудит. */
    @PutMapping("/map")
    @PreAuthorize("hasRole('ADMIN')")
    public MapSettingsDto updateMapSettings(@Valid @RequestBody MapSettingsDto request) {
        MapSettingsDto saved = settingsService.updateMapSettings(request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_SETTING, null,
                settingsService.describeMapSettings(saved));
        return saved;
    }

    /**
     * Настройки оповещений (B2): флаги каналов, получатели e-mail, срок хранения.
     *
     * <p>Чтение — все роли: раздел виден вместе с журналом оповещений. Адрес webhook и
     * SMTP-доступы здесь <b>не</b> отдаются — только признаки их наличия
     * ({@code webhookConfigured}/{@code emailConfigured}), см. {@code AlertSettingsDto}.
     */
    @GetMapping("/alerts")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public AlertSettingsDto getAlertSettings() {
        return alertSettingsService.getSettings();
    }

    /** Изменение настроек оповещений — только администратор, с записью в аудит (без секретов). */
    @PutMapping("/alerts")
    @PreAuthorize("hasRole('ADMIN')")
    public AlertSettingsDto updateAlertSettings(@Valid @RequestBody AlertSettingsDto request) {
        AlertSettingsDto saved = alertSettingsService.update(request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_SETTING, null,
                alertSettingsService.describe(saved));
        return saved;
    }

    /**
     * Настройки артефактов удалённой поддержки (B3): срок хранения и лимит размера.
     *
     * <p>Значения несекретные и меняются без пересборки образа. Каталог хранения настраивается
     * окружением — это конфигурация контура, а не пользовательский параметр.
     */
    @GetMapping("/artifacts")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public com.qmdm.dto.settings.ArtifactSettingsDto getArtifactSettings() {
        return artifactSettingsService.getSettings();
    }

    /** Изменение настроек артефактов — только администратор, с записью в аудит. */
    @PutMapping("/artifacts")
    @PreAuthorize("hasRole('ADMIN')")
    public com.qmdm.dto.settings.ArtifactSettingsDto updateArtifactSettings(
            @Valid @RequestBody com.qmdm.dto.settings.ArtifactSettingsDto request) {
        com.qmdm.dto.settings.ArtifactSettingsDto saved = artifactSettingsService.update(request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_SETTING, null,
                artifactSettingsService.describe(saved));
        return saved;
    }
}
