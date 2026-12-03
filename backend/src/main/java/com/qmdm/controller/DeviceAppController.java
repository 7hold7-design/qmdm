package com.qmdm.controller;

import com.qmdm.dto.CommandDTO;
import com.qmdm.dto.app.DeviceAppInventoryDto;
import com.qmdm.dto.app.ImportAppsRequest;
import com.qmdm.dto.app.ImportAppsResult;
import com.qmdm.model.Command;
import com.qmdm.service.ApplicationService;
import com.qmdm.service.AuditService;
import com.qmdm.service.DeviceAppService;
import com.qmdm.service.DeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Инвентарь приложений устройства (V41) для панели.
 *
 * <p><b>Зачем.</b> Чтобы добавить системное приложение в конфигурацию, администратору нужно
 * сперва увидеть, что установлено на устройстве. Клиент присылал только приложения из
 * конфигурации, поэтому «просканировать телефон» было нельзя.
 *
 * <p><b>Права.</b> Чтение ({@code device:read}) — инвентарь относится к карточке устройства.
 * Скан и импорт меняют состояние (команда устройству / каталог приложений и конфигурация),
 * поэтому требуют {@code device:write}. Импорт пишет аудит: создание записей каталога и
 * изменение конфигурации ({@code 04-security-mdm.md} §7).
 */
@Slf4j
@RestController
@RequestMapping("/api/devices/{deviceId}/apps")
@RequiredArgsConstructor
public class DeviceAppController {

    private final DeviceAppService deviceAppService;
    private final ApplicationService applicationService;
    private final DeviceService deviceService;
    private final AuditService auditService;

    /** Снимки инвентаря приложений устройства (новейшие первыми). */
    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public List<DeviceAppInventoryDto> list(@PathVariable String deviceId) {
        return deviceAppService.listByDevice(deviceId);
    }

    /**
     * Запускает сканирование приложений на устройстве: создаёт команду {@code SCAN_APPS}.
     *
     * <p>Ответ приходит не синхронно: устройство вышлет снимок на
     * {@code PUT /rest/plugins/deviceapps/list/{number}}, после чего панель увидит его в
     * {@link #list}. Проверка лицензии выполняется внутри {@code DeviceService.sendCommand}.
     */
    @PostMapping("/scan")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> scan(@PathVariable String deviceId) {
        CommandDTO command = new CommandDTO();
        command.setType(Command.CommandType.SCAN_APPS);
        command.setParameters(Map.of());
        deviceService.sendCommand(deviceId, command);

        auditService.record(AuditService.ACTION_SEND_COMMAND, AuditService.ENTITY_COMMAND, deviceId,
                Map.of("type", Command.CommandType.SCAN_APPS.name()));
        log.info("App scan requested for device {}", deviceId);
        return ResponseEntity.accepted().build();
    }

    /**
     * Импортирует выбранные приложения в конфигурацию.
     *
     * <p>Для каждого пакета создаётся (при отсутствии) запись каталога и привязывается к
     * конфигурации. Операция идемпотентна: повторный импорт ничего не дублирует. Значения
     * из тела запроса считаются недоверенными и валидируются на сервере.
     */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('device:write')")
    public ImportAppsResult importApps(@PathVariable String deviceId,
                                       @Valid @RequestBody ImportAppsRequest request) {
        ImportAppsResult result = applicationService.importApps(
                request.getConfigurationId(), request.getPackages());

        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_APPLICATION, null,
                Map.of("source", "device-scan",
                        "deviceId", deviceId,
                        "created", result.getCreated(),
                        "attached", result.getAttached()));
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_CONFIGURATION,
                request.getConfigurationId(),
                Map.of("name", result.getConfigurationName() != null ? result.getConfigurationName() : "",
                        "appsImported", result.getAttached()));

        log.info("Device apps imported: deviceId={} configurationId={} created={} attached={} skipped={}",
                deviceId, request.getConfigurationId(),
                result.getCreated(), result.getAttached(), result.getSkipped());
        return result;
    }
}
