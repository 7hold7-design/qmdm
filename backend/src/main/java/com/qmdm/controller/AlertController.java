package com.qmdm.controller;

import com.qmdm.dto.alert.AlertDto;
import com.qmdm.dto.alert.AlertFilter;
import com.qmdm.service.AlertService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Оповещения MDM (B2): журнал, счётчик неподтверждённых, подтверждение.
 *
 * <p><b>Права.</b> Чтение — все роли (оповещения — часть мониторинга парка);
 * подтверждение — {@code device:write}: факт «оповещение разобрано» относится к
 * обработке инцидента, а не к просмотру.
 *
 * <p><b>Секретов нет:</b> {@code details} оповещения — координаты, имя зоны,
 * идентификатор устройства ({@code 04-security-mdm.md} §7). Подтверждение не удаляет
 * запись — история должна оставаться восстановимой.
 */
@Slf4j
@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class AlertController {

    private final AlertService alertService;
    /** Аудит массовых операций журнала: факт «журнал инцидентов разобран разом» должен быть восстановим. */
    private final AuditService auditService;

    /** Журнал оповещений с фильтрами и пагинацией. */
    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public Page<AlertDto> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String geofenceId,
            @RequestParam(required = false) Boolean acknowledged,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        AlertFilter filter = new AlertFilter();
        filter.setType(type);
        filter.setSeverity(severity);
        filter.setDeviceId(deviceId);
        filter.setGeofenceId(geofenceId);
        filter.setAcknowledged(acknowledged);
        filter.setFrom(from);
        filter.setTo(to);
        filter.setPage(page);
        filter.setSize(size);
        return alertService.search(filter);
    }

    /** Число неподтверждённых оповещений — бейдж в навигации панели. */
    @GetMapping("/unacknowledged/count")
    @PreAuthorize("hasAuthority('device:read')")
    public Map<String, Long> unacknowledgedCount() {
        return Map.of("count", alertService.countUnacknowledged());
    }

    /** Подтверждение оповещения (идемпотентно). */
    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasAuthority('device:write')")
    public AlertDto acknowledge(@PathVariable Long id) {
        return alertService.acknowledge(id, currentUsername());
    }

    /**
     * Подтверждение ВСЕХ неподтверждённых оповещений («подтвердить все» в журнале).
     *
     * <p>Путь с фиксированным сегментом ({@code /acknowledge-all}), а не {@code {id}} — форма
     * существующих маршрутов не меняется, снимок API растёт только добавлением
     * ({@code 03-api-contracts.md} §7.4).
     *
     * <p>Подтверждается <b>весь журнал</b>, не только текущая страница и не текущая выборка
     * фильтра: подпись кнопки и диалог подтверждения это проговаривают, иначе «подтвердить все»
     * молча означало бы разное в зависимости от фильтра. Записи не удаляются — подтверждение
     * лишь фиксирует разбор инцидента, история сохраняется ({@code 04-security-mdm.md} §7).
     *
     * <p>Массовое изменение журнала пишется в аудит (как массовое удаление телеметрии в
     * {@code /api/device-logs/purge}); секретов в {@code details} нет.
     */
    @PostMapping("/acknowledge-all")
    @PreAuthorize("hasAuthority('device:write')")
    public Map<String, Integer> acknowledgeAll() {
        int acknowledged = alertService.acknowledgeAllUnacknowledged(currentUsername());
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_ALERT, null,
                Map.of("scope", "bulk", "acknowledged", acknowledged));
        return Map.of("acknowledged", acknowledged);
    }

    /** Логин администратора из контекста безопасности (пароль/токен не сохраняются). */
    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
