package com.qmdm.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.DeviceAdminPasswordDto;
import com.qmdm.dto.DeviceDTO;
import com.qmdm.dto.CommandDTO;
import com.qmdm.dto.CommandResult;
import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.dto.ConfigurationApplicationSettingResponse;
import com.qmdm.dto.ApplyReportedSettingRequest;
import com.qmdm.dto.IccidBindingRequest;
import com.qmdm.dto.BulkGroupRequest;
import com.qmdm.dto.DeviceRequest;
import com.qmdm.dto.location.DeviceLocationDto;
import com.qmdm.dto.location.SnappedTrackDto;
import com.qmdm.model.Command;
import com.qmdm.model.Device;
import com.qmdm.model.Group;
import com.qmdm.model.Configuration;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.GroupRepository;
import com.qmdm.service.DeviceService;
import com.qmdm.service.ConfigurationService;
import com.qmdm.service.GroupService;
import com.qmdm.service.LocationService;
import com.qmdm.service.deviceinfo.DeviceAppSettingsService;
import com.qmdm.service.deviceinfo.AppSettingsHistoryService;
import com.qmdm.dto.deviceinfo.AppSettingHistoryDto;
import com.qmdm.service.RemoteSupportService;
import com.qmdm.service.security.AdminPasswordService;
import com.qmdm.event.DomainEventPublisher;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
@Slf4j
public class DeviceController {

    private final DeviceService deviceService;
    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final GroupRepository groupRepository;
    private final ConfigurationService configurationService;
    private final GroupService groupService;
    private final LocationService locationService;
    private final com.qmdm.service.AuditService auditService;
    private final com.qmdm.service.RemoteSupportService remoteSupportService;
    /** Профили устройства (SOTI-подобная модель): назначение и «эффективные настройки». */
    private final com.qmdm.service.profile.DeviceProfileService deviceProfileService;
    /** Применение значения «Настройки приложения», сообщённого устройством, в конфигурацию (№45.2). */
    private final DeviceAppSettingsService deviceAppSettingsService;
    /** Производный пароль администратора клиента (D20): выдача значения для карточки устройства. */
    private final AdminPasswordService adminPasswordService;
    /** История изменений «Настроек приложений» (техдолг №45.3, D18). */
    private final AppSettingsHistoryService appSettingsHistoryService;
    private final ObjectMapper objectMapper;
    /** Per-device ключ подписи /rest/** (ADR-030): ротация из панели. */
    private final com.qmdm.service.DeviceAuthKeyService deviceAuthKeyService;
    /** Событие «устройство изменилось» для живого обновления панели (SSE). */
    private final DomainEventPublisher eventPublisher;
    /** Лицензия: лимит абонентов при создании/импорте устройств. */
    private final com.qmdm.license.LicenseService licenseService;

    // ==================== Плагин геолокации ====================

    /** История точек геолокации устройства (новейшие первыми). */
    @GetMapping("/{deviceId}/locations")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Page<DeviceLocationDto>> getLocations(
            @PathVariable String deviceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return ResponseEntity.ok(locationService.getHistory(deviceId, page, size));
    }

    /** Последняя известная точка устройства (204, если данных нет). */
    @GetMapping("/{deviceId}/locations/latest")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<DeviceLocationDto> getLatestLocation(@PathVariable String deviceId) {
        DeviceLocationDto dto = locationService.getLatest(deviceId);
        return dto == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(dto);
    }

    /**
     * Трек устройства за период (точки по возрастанию {@code ts}) — для карты панели.
     * Диапазон по умолчанию — сутки; см. {@code 03-api-contracts.md} §4.2 (D16).
     */
    @GetMapping("/{deviceId}/locations/track")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<DeviceLocationDto>> getLocationTrack(
            @PathVariable String deviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = "1000") int maxPoints) {
        return ResponseEntity.ok(locationService.getTrack(deviceId, from, to, maxPoints));
    }

    /**
     * Трек с привязкой к дорогам (map matching) — представление, а не источник истины.
     *
     * <p>Всегда отвечает {@code 200}: если движок выключен или недоступен, в теле будет
     * {@code source = RAW} и причина. Отдавать 5xx нельзя — панель обязана показать
     * исходный трек, а не «ошибку» (см. {@code 03-api-contracts.md} D16a).
     *
     * <p>{@code profile} — недоверенный ввод: значение нормализуется на сервере
     * (неизвестное трактуется как {@code driving}), а не подставляется в запрос к движку
     * как есть.
     */
    @GetMapping("/{deviceId}/locations/track/snapped")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<SnappedTrackDto> getSnappedLocationTrack(
            @PathVariable String deviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) String profile) {
        return ResponseEntity.ok(locationService.getSnappedTrack(deviceId, from, to, profile));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<DeviceDTO>> getAllDevices(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String configurationId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String compliance,
            @RequestParam(defaultValue = "false") boolean includeDescendants) {

        // «Включая подгруппы»: id поддерева считает дерево групп (GroupTreePolicy внутри сервиса).
        // По умолчанию false — поведение прежних версий: фильтр по КОНКРЕТНОМУ узлу.
        final List<String> subtreeIds = (includeDescendants && groupId != null && !groupId.isBlank()
                && !"__none__".equals(groupId))
                ? groupService.subtreeIds(groupId)
                : null;

        Specification<Device> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();

            if ("__none__".equals(groupId)) {
                ps.add(cb.isNull(root.get("groupId")));
            } else if (subtreeIds != null) {
                ps.add(root.get("groupId").in(subtreeIds));
            } else if (groupId != null && !groupId.isBlank()) {
                ps.add(cb.equal(root.get("groupId"), groupId));
            }

            if ("__none__".equals(configurationId)) {
                ps.add(cb.isNull(root.get("configurationId")));
            } else if (configurationId != null && !configurationId.isBlank()) {
                ps.add(cb.equal(root.get("configurationId"), configurationId));
            }

            if (search != null && !search.isBlank()) {
                String like = "%" + search.trim().toLowerCase() + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("deviceId")), like),
                        cb.like(cb.lower(root.get("model")), like),
                        cb.like(cb.lower(root.get("manufacturer")), like)
                ));
            }

            // Фильтр соответствия политике (B1.1): OK | VIOLATION | UNKNOWN.
            // Значение приходит из панели (недоверенный ввод) — сравниваем со статусом
            // как строковый литерал через параметр запроса, экранирование обеспечивает JPA.
            if (compliance != null && !compliance.isBlank()) {
                ps.add(cb.equal(root.get("complianceStatus"), compliance.trim()));
            }

            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };

        List<Device> devices = deviceRepository.findAll(spec);
        List<DeviceDTO> result = devices.stream().map(DeviceDTO::fromEntity).toList();

        log.info("getAllDevices(groupId={}, includeDescendants={}, configurationId={}, search={}, compliance={}) -> {} items",
                groupId, includeDescendants, configurationId, search, compliance, result.size());
        return ResponseEntity.ok(result);
    }

    // ============================================================
    // Команды
    // ============================================================
    @PostMapping("/{deviceId}/commands")
    @PreAuthorize("hasAuthority('command:send')")
    public ResponseEntity<Void> sendCommand(
            @PathVariable String deviceId,
            @RequestBody CommandDTO command) {
        // Лицензия: при блокирующем состоянии разрешён ТОЛЬКО factory reset. Проверяем в самом
        // начале, чтобы до отказа не сработали боковые эффекты (напр. создание записи артефакта
        // удалённой поддержки). Та же проверка дублируется в DeviceService на общем пути.
        if (licenseService.isBlocking() && command.getType() != Command.CommandType.WIPE_DEVICE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Лицензия недействительна или истекла: доступен только сброс устройства "
                            + "к заводским настройкам.");
        }
        // Аудит опасных (необратимых/блокирующих) операций: кто, какое устройство, какая команда.
        // ВАЖНО: сами значения секретов/паролей в лог не попадают — только тип и признак причины.
        if (isDangerousCommand(command.getType())) {
            boolean allowed = isDeviceOwnerAdmin(deviceId);
            if (!allowed) {
                log.warn("Denied dangerous command {} for device {}: ADMIN role required",
                        command.getType(), deviceId);
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Операция необратима и доступна только администратору");
            }
            log.warn("AUDIT: dangerous command {} requested for device {} by {}",
                    command.getType(), deviceId, currentUserName());
        }

        // Удалённая поддержка (B3.2): снимок экрана и работа с файлами.
        // Проверки (версия Android, политика disableScreenshots, белый список каталогов)
        // выполняются ДО отправки и здесь, а не только в UI: панель — не единственный
        // клиент API, а политику конфигурации нельзя обойти прямым запросом.
        if (RemoteSupportService.isRemoteSupportCommand(command.getType())) {
            handleRemoteSupportCommand(deviceId, command);
        }

        log.info("Sending command to device {}: {}", deviceId, command.getType());
        deviceService.sendCommand(deviceId, command);

        // Аудит: фиксируем отправку команды (тип + deviceId; секреты не пишем).
        // Для удалённой поддержки пишем отдельное действие: команда как таковая
        // фиксируется SEND_COMMAND, но факт «администратор посмотрел экран устройства»
        // должен читаться в журнале однозначно (см. ENTITY_ARTIFACT).
        if (RemoteSupportService.isRemoteSupportCommand(command.getType())) {
            auditService.record(com.qmdm.service.AuditService.ACTION_REMOTE_SUPPORT,
                    com.qmdm.service.AuditService.ENTITY_ARTIFACT, deviceId,
                    java.util.Map.of(
                            "type", command.getType().name(),
                            "by", currentUserName()
                    ));
            return ResponseEntity.accepted().build();
        }

        auditService.record(com.qmdm.service.AuditService.ACTION_SEND_COMMAND,
                com.qmdm.service.AuditService.ENTITY_COMMAND, deviceId,
                java.util.Map.of(
                        "type", command.getType() != null ? command.getType().name() : "",
                        "dangerous", isDangerousCommand(command.getType())
                ));
        return ResponseEntity.accepted().build();
    }

    /**
     * Готовит команду удалённой поддержки: проверяет допустимость и создаёт запись артефакта.
     *
     * <p>Параметры команды формирует <b>сервер</b>: в них попадает идентификатор созданной
     * записи артефакта и уже проверенный путь. Значения из тела запроса не переносятся
     * как есть — иначе клиент мог бы подсунуть путь в обход белого списка.
     */
    private void handleRemoteSupportCommand(String deviceId, CommandDTO command) {
        // Снимок экрана — это доступ к содержимому рабочего места. Роли «только чтение»
        // его не выдаём: VIEWER не должен видеть экраны устройств, даже если ему выдали
        // право отправки команд (04-security-mdm.md §6.3, принцип наименьших привилегий).
        if (command.getType() == Command.CommandType.REQUEST_SCREENSHOT && !isViewerExcluded()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Снимок экрана недоступен роли «только чтение»");
        }

        Object rawPath = command.getParameters() != null
                ? command.getParameters().get("path") : null;
        String path = rawPath == null ? null : String.valueOf(rawPath);

        Long artifactId = remoteSupportService.prepareRequest(
                deviceId, command.getType(), path, currentUserName());
        command.setParameters(remoteSupportService.buildParameters(
                artifactId, command.getType(), path));
    }

    /**
     * Может ли текущий пользователь видеть содержимое экрана устройства: роль VIEWER исключена.
     * Если ролей нет вовсе (нестандартный контекст) — не разрешаем.
     */
    private static boolean isViewerExcluded() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return false;
            return auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())
                            || "ROLE_OPERATOR".equals(a.getAuthority()));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Опасные (необратимые/блокирующие) команды: полный сброс, сброс пароля, блокировка.
     * Для них требуется роль ADMIN и пишется аудит-запись в лог.
     */
    private static boolean isDangerousCommand(Command.CommandType type) {
        if (type == null) return false;
        return type == Command.CommandType.WIPE_DEVICE
                || type == Command.CommandType.RESET_PASSWORD
                || type == Command.CommandType.LOCK_DEVICE
                || type == Command.CommandType.CLEAR_APP_DATA;
    }

    /** Текущий пользователь (для аудит-лога). Никогда не бросает исключений. */
    private static String currentUserName() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return auth != null ? auth.getName() : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }

    /** Есть ли у текущего пользователя роль ADMIN (для опасных операций). */
    private static boolean isDeviceOwnerAdmin(String deviceId) {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return false;
            return auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        } catch (Exception e) {
            return false;
        }
    }

    @GetMapping("/{deviceId}/commands")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<CommandDTO>> getDeviceCommands(@PathVariable String deviceId) {
        return ResponseEntity.ok(deviceService.getAllCommands(deviceId));
    }

    @GetMapping("/{deviceId}/commands/pending")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<CommandDTO>> getPendingCommands(@PathVariable String deviceId) {
        return ResponseEntity.ok(deviceService.getPendingCommands(deviceId));
    }

    @PostMapping("/{deviceId}/commands/{commandId}/ack")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> acknowledgeCommand(
            @PathVariable String deviceId,
            @PathVariable String commandId,
            @RequestBody CommandResult result) {
        deviceService.acknowledgeCommand(commandId, result);
        return ResponseEntity.ok().build();
    }

    // ============================================================
    // Конфигурация устройства
    // ============================================================
    @GetMapping("/{deviceId}/configuration")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ConfigurationResponse> getDeviceConfiguration(@PathVariable String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));
        String configId = device.getConfigurationId();
        if (configId == null) throw new RuntimeException("Device has no configuration assigned");
        return ResponseEntity.ok(configurationService.getConfigurationById(configId));
    }

    @PatchMapping("/{deviceId}/configuration")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> assignConfiguration(
            @PathVariable String deviceId,
            @RequestParam String configurationId) {
        // Вся логика — в сервисе (§02 §1): там же сохраняется конфигурация, переоценивается
        // compliance и публикуется push `configUpdated`, чтобы устройство применяло назначение
        // сразу, а не ждало 6-часового таймера (дефект RF8NA0A7SPB, 2026-12-28).
        deviceService.assignConfiguration(deviceId, configurationId);
        return ResponseEntity.ok().build();
    }

    /**
     * Применяет значение «Настройки приложения», сообщённое устройством, в конфигурацию устройства
     * (техдолг №45.2, вариант C: только явное действие администратора, значение — из снимка `devices.info`).
     *
     * <p>Предупреждение для UI: значение попадает в общую конфигурацию, то есть затронет **все** её устройства.
     */
    @PostMapping("/{deviceId}/app-settings/apply")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ConfigurationApplicationSettingResponse> applyReportedAppSetting(
            @PathVariable String deviceId,
            @Valid @RequestBody ApplyReportedSettingRequest request) {
        ConfigurationApplicationSettingResponse response = deviceAppSettingsService
                .applyReportedValue(deviceId, request.getPackageId(), request.getName());
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_CONFIGURATION, deviceId,
                Map.of("packageId", request.getPackageId(),
                        "name", request.getName(),
                        "appliedFrom", "device"));
        return ResponseEntity.ok(response);
    }

    /**
     * Привязка устройства к ICCID — per-device SIM-блокировка (D19, миграция V55).
     *
     * <p>Устройство работает только с «своей» SIM: при несовпадении текущего ICCID(slot 0/1) с
     * привязанным значением клиент блокирует экран (`ServerConfig.allowedIccid`). Совпадение —
     * «равно или начинается с» (полный ICCID либо префикс), несколько значений через запятую.
     * Пустое значение = политика выключена. Полный ICCID в аудит не пишется.
     */
    @PostMapping("/{deviceId}/sim-binding")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceDTO> bindSimToReported(@PathVariable String deviceId) {
        DeviceDTO dto = deviceService.bindSimToReported(deviceId);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("simBinding", "bound_to_reported"));
        return ResponseEntity.ok(dto);
    }

    /** Привязка устройства к ICCID/префиксу вручную (D19). Недопустимое значение → {@code 400}. */
    @PutMapping("/{deviceId}/sim-binding")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceDTO> bindSim(@PathVariable String deviceId,
                                             @Valid @RequestBody IccidBindingRequest request) {
        DeviceDTO dto = deviceService.bindSim(deviceId, request.getIccid());
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("simBinding", "bound_manual"));
        return ResponseEntity.ok(dto);
    }

    /** Снятие привязки устройства к ICCID (D19): SIM-блокировка выключается. */
    @DeleteMapping("/{deviceId}/sim-binding")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceDTO> unbindSim(@PathVariable String deviceId) {
        DeviceDTO dto = deviceService.unbindSim(deviceId);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("simBinding", "cleared"));
        return ResponseEntity.ok(dto);
    }

    /**
     * Производный пароль администратора клиента (D20): значение, которым устройство пускает в
     * админ-панель, когда в конфигурации не задан онлайн-пароль (клиентский
     * {@code AdminPasswordManager.deriveDefault}: serial → IMEI → deviceId, последние 6 цифр).
     *
     * <p><b>Права и аудит.</b> Значение — доступ к админ-панели устройства, поэтому выдача ограничена
     * правом {@code device:write} (ADMIN/OPERATOR; VIEWER — нет) и фиксируется в аудите. Само значение
     * в аудит и логи <b>не пишется</b> (`.clinerules/04-security-mdm.md` §1.2, §6, §7).
     * Честная граница: серийный номер устройства виден и роли VIEWER, поэтому значение вычислимо —
     * гейт здесь гигиена и явность, а не криптографическая защита (`memory-bank/adr-025`).
     */
    @GetMapping("/{deviceId}/admin-password")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceAdminPasswordDto> describeAdminPassword(@PathVariable String deviceId) {
        DeviceAdminPasswordDto dto = adminPasswordService.describe(deviceId);
        auditService.record(com.qmdm.service.AuditService.ACTION_EXPORT,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("purpose", "admin-password"));
        return ResponseEntity.ok(dto);
    }

    /**
     * Ротация per-device ключа подписи контура {@code /rest/**} (ADR-030).
     *
     * <p>Путь восстановления при подозрении на компрометацию ключа устройства: сервер генерирует
     * новый ключ, устройство получит его при следующем enrollment (ключ возвращается только в ответе
     * enrollment, не отсюда — секрет не выдаётся через контур панели). Старый ключ немедленно
     * перестаёт приниматься.
     *
     * <p>Значение ключа в аудит <b>не пишется</b> ({@code 04-security-mdm.md} §1.2) — только факт.
     */
    @PostMapping("/{deviceId}/auth-key/rotate")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Map<String, Object>> rotateDeviceAuthKey(@PathVariable String deviceId) {
        String issued = deviceAuthKeyService.rotate(deviceId);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("action", "auth-key-rotate"));
        // Ключ наружу не отдаём: устройство заберёт его следующим enrollment.
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("rotated", issued != null);
        return ResponseEntity.ok(body);
    }

    // ==================== Режим «Потеряно» (анти-кража, V66) ====================

    /**
     * Состояние режима «Потеряно» (LM1). Чтение — право {@code device:read}.
     */
    @GetMapping("/{deviceId}/lost-mode")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<com.qmdm.dto.lost.LostModeDto> getLostMode(@PathVariable String deviceId) {
        return ResponseEntity.ok(deviceService.getLostMode(deviceId));
    }

    /**
     * Включить режим «Потеряно» (LM2): блокировка устройства + контакты возврата + форсированное
     * слежение. <b>Опасная операция</b> — только {@code ROLE_ADMIN} + аудит ({@code 04-security-mdm.md}
     * §3.1). Текст и контакты — недоверенный ввод (санитизация в сервисе); в аудит и логи значения
     * <b>не</b> пишутся.
     */
    @PostMapping("/{deviceId}/lost-mode")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<com.qmdm.dto.lost.LostModeDto> activateLostMode(
            @PathVariable String deviceId,
            @Valid @RequestBody com.qmdm.dto.lost.LostModeRequest request) {
        com.qmdm.dto.lost.LostModeDto dto =
                deviceService.activateLostMode(deviceId, request, currentUsername());
        auditService.record(com.qmdm.service.AuditService.ACTION_LOST_MODE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("enabled", true,
                        "hasPhone", dto.getContactPhone() != null,
                        "hasEmail", dto.getContactEmail() != null));
        return ResponseEntity.ok(dto);
    }

    /**
     * Снять режим «Потеряно» (LM3, идемпотентно). <b>Опасная операция</b> — только {@code ROLE_ADMIN}
     * + аудит.
     */
    @DeleteMapping("/{deviceId}/lost-mode")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<com.qmdm.dto.lost.LostModeDto> deactivateLostMode(@PathVariable String deviceId) {
        com.qmdm.dto.lost.LostModeDto dto =
                deviceService.deactivateLostMode(deviceId, currentUsername());
        auditService.record(com.qmdm.service.AuditService.ACTION_LOST_MODE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, deviceId,
                Map.of("enabled", false));
        return ResponseEntity.ok(dto);
    }

    /** Логин текущего пользователя (для аудита); {@code null}, если контекст недоступен. */
    private String currentUsername() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return auth != null ? auth.getName() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * История изменений «Настроек приложений» устройства (техдолг №45.3, D18).
     *
     * <p><b>Append-only журнал:</b> записи появляются только при изменении значения на устройстве
     * (см. {@code DeviceService.processDeviceInfo}). Фильтры {@code packageId}+{@code name} сужают
     * выборку до таймлайна одной настройки. Значения — недоверенные данные устройства, рендерятся
     * в панели как текст.
     */
    @GetMapping("/{deviceId}/app-settings/history")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Page<AppSettingHistoryDto>> getAppSettingsHistory(
            @PathVariable String deviceId,
            @RequestParam(required = false) String packageId,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (deviceRepository.findByDeviceId(deviceId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено");
        }
        return ResponseEntity.ok(appSettingsHistoryService.page(deviceId, packageId, name, page, size));
    }

    // ============================================================
    // Профили устройства (SOTI-подобная модель): профиль приоритетнее конфигурации
    // ============================================================

    /**
     * Применимые к устройству профили в порядке применения (сильнейший — первым).
     * Список включает и групповые профили (по дереву), поэтому администратор видит полную картину.
     */
    @GetMapping("/{deviceId}/profiles")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<com.qmdm.dto.profile.ProfileAssignmentDto>> getDeviceProfiles(
            @PathVariable String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        List<com.qmdm.dto.profile.ProfileAssignmentDto> rows = new ArrayList<>();
        for (com.qmdm.service.profile.EffectiveSettingsResolver.Applicable profile
                : com.qmdm.service.profile.EffectiveSettingsResolver.ordered(
                        deviceProfileService.applicableProfiles(device))) {
            com.qmdm.dto.profile.ProfileAssignmentDto row = new com.qmdm.dto.profile.ProfileAssignmentDto();
            row.setProfileId(profile.profileId());
            row.setProfileName(profile.profileName());
            row.setScope(profile.scope() == null ? null : profile.scope().name());
            row.setTargetId(profile.targetId());
            row.setTargetName(profile.scope() == com.qmdm.model.DeviceProfileAssignment.Scope.DEVICE
                    ? device.getName() : null);
            row.setPriority(profile.priority());
            row.setEnabled(Boolean.TRUE);
            row.setSettingsCount(profile.settings().size());
            rows.add(row);
        }
        return ResponseEntity.ok(rows);
    }

    /**
     * Назначение профилей <b>на само устройство</b> (порядок = порядок применения).
     * Групповые профили здесь не меняются — они принадлежат узлу дерева.
     */
    @PutMapping("/{deviceId}/profiles")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<List<com.qmdm.dto.profile.ProfileAssignmentDto>> setDeviceProfiles(
            @PathVariable String deviceId,
            @RequestBody com.qmdm.dto.profile.ProfileAssignOrderRequest request) {
        List<com.qmdm.dto.profile.ProfileAssignmentDto> rows = deviceProfileService.setAssignments(
                com.qmdm.model.DeviceProfileAssignment.Scope.DEVICE, deviceId, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_PROFILE, deviceId,
                Map.of("scope", "DEVICE",
                        "profiles", request != null && request.getProfileIds() != null
                                ? request.getProfileIds().size() : 0));
        eventPublisher.deviceUpdated(deviceId);
        return ResponseEntity.ok(rows);
    }

    /**
     * «Эффективные настройки»: что именно уедет на устройство и <b>откуда</b> взято каждое значение
     * (конфигурация либо конкретный профиль). Это и есть прозрачность модели «профиль выше конфигурации».
     */
    @GetMapping("/{deviceId}/effective-settings")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<com.qmdm.dto.profile.EffectiveSettingsDto> getEffectiveSettings(
            @PathVariable String deviceId) {
        return ResponseEntity.ok(deviceProfileService.effectiveSettings(deviceId));
    }

    // ============================================================
    // Одна карточка
    // ============================================================
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<DeviceDTO> getDeviceById(@PathVariable String id) {
        Device device = deviceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Device not found: " + id));
        return ResponseEntity.ok(DeviceDTO.fromEntity(device));
    }

    // ============================================================
    // Создание
    // ============================================================
    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceDTO> createDevice(@RequestBody DeviceRequest req) {
        if (req.getDeviceId() == null || req.getDeviceId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceId обязателен");
        }
        if (deviceRepository.existsByDeviceId(req.getDeviceId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Устройство с таким deviceId уже существует");
        }
        resolveNamesToIds(req);

        // Лицензия: новые абоненты сверх лимита не создаются (в режиме hard).
        licenseService.assertCanAddSubscriber(1);

        Device d = new Device();
        d.setDeviceId(req.getDeviceId().trim());
        applyRequestToDevice(d, req, true);
        d.setStatus(Device.DeviceStatus.PENDING);
        d.setEnrolledAt(LocalDateTime.now());
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        DeviceDTO saved = DeviceDTO.fromEntity(deviceRepository.save(d));
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, saved.getDeviceId(),
                java.util.Map.of("name", saved.getName() != null ? saved.getName() : ""));
        return ResponseEntity.ok(saved);
    }

    // ============================================================
    // Обновление
    // ============================================================
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceDTO> updateDevice(@PathVariable String id,
                                                  @RequestBody DeviceRequest req) {
        Device d = deviceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        resolveNamesToIds(req);
        applyRequestToDevice(d, req, false);
        d.setUpdatedAt(LocalDateTime.now());
        DeviceDTO saved = DeviceDTO.fromEntity(deviceRepository.save(d));
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, saved.getDeviceId(),
                java.util.Map.of("name", saved.getName() != null ? saved.getName() : ""));
        return ResponseEntity.ok(saved);
    }

    // ============================================================
    // Импорт (upsert по deviceId, имена → ID)
    // ============================================================
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('device:write')")
    @Transactional
    public Map<String, Object> importDevices(@RequestBody List<DeviceRequest> items) {
        int created = 0, updated = 0, skipped = 0;
        List<String> errors = new ArrayList<>();

        if (items == null) {
            return Map.of("created", 0, "updated", 0, "skipped", 0, "errors", errors);
        }

        for (int i = 0; i < items.size(); i++) {
            DeviceRequest req = items.get(i);
            if (req == null || req.getDeviceId() == null || req.getDeviceId().isBlank()) {
                skipped++;
                errors.add("Строка " + (i + 1) + ": пустой deviceId");
                continue;
            }
            try {
                resolveNamesToIds(req);

                String deviceId = req.getDeviceId().trim();
                Optional<Device> existing = deviceRepository.findByDeviceId(deviceId);
                Device d;
                boolean isNew;
                if (existing.isPresent()) {
                    d = existing.get();
                    isNew = false;
                    updated++;
                } else {
                    d = new Device();
                    d.setDeviceId(deviceId);
                    d.setStatus(Device.DeviceStatus.PENDING);
                    d.setEnrolledAt(LocalDateTime.now());
                    d.setCreatedAt(LocalDateTime.now());
                    isNew = true;
                    // Лицензия: не создаём нового абонента сверх лимита (строка будет пропущена).
                    licenseService.assertCanAddSubscriber(1);
                    created++;
                }
                applyRequestToDevice(d, req, isNew);
                d.setUpdatedAt(LocalDateTime.now());
                deviceRepository.save(d);
            } catch (Exception e) {
                skipped++;
                errors.add("Строка " + (i + 1) + " (" + req.getDeviceId() + "): " + e.getMessage());
            }
        }
        java.util.Map<String, Object> result =
                Map.of("created", created, "updated", updated, "skipped", skipped, "errors", errors);
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, null,
                Map.of("import", true, "created", created, "updated", updated, "skipped", skipped));
        return result;
    }

    // ============================================================
    // Удаление
    // ============================================================
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:delete')")
    public ResponseEntity<Void> deleteDevice(@PathVariable String id) {
        Device d = deviceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        deviceRepository.delete(d);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, d.getDeviceId(),
                java.util.Map.of("name", d.getName() != null ? d.getName() : ""));
        log.info("Device deleted: id={} deviceId={}", d.getId(), d.getDeviceId());
        return ResponseEntity.noContent().build();
    }

    // ============================================================
    // Группа устройства (одна штука)
    // ============================================================
    @PatchMapping("/{id}/group")
    @PreAuthorize("hasAuthority('device:write')")
    public DeviceDTO assignGroup(
            @PathVariable String id,
            @RequestParam(required = false) String groupId) {
        // Логика — в сервисе и в транзакции: без транзакции сущность выходит отсоединённой,
        // save() уходит в merge, и Hibernate падает на пустом @Version
        // («detached entity … uninitialized version value 'null'», дефект 2026-11-29).
        DeviceDTO saved = deviceService.assignGroup(id, groupId);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, saved.getDeviceId(),
                Map.of("groupId", groupId != null ? groupId : "__none__"));
        eventPublisher.deviceUpdated(saved.getDeviceId());
        return saved;
    }

    // ============================================================
    // Массовая привязка к группе
    // ============================================================
    @PatchMapping("/bulk/group")
    @Transactional
    @PreAuthorize("hasAuthority('device:write')")
    public Map<String, Object> bulkAssignGroup(@RequestBody BulkGroupRequest req) {
        if (req.getDeviceIds() == null || req.getDeviceIds().isEmpty()) {
            return Map.of("updated", 0);
        }
        int updated = deviceRepository.bulkAssignGroup(req.getGroupId(), req.getDeviceIds());
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_DEVICE, null,
                Map.of("bulkGroup", true, "groupId", req.getGroupId() != null ? req.getGroupId() : "__none__",
                       "count", updated));
        // Пачка устройств изменена одним запросом: один общий сигнал (deviceId=null →
        // фронт инвалидирует список ['devices'] целиком).
        if (updated > 0) {
            eventPublisher.deviceUpdated(null);
        }
        return Map.of("updated", updated);
    }

    // ============================================================
    // Вспомогательные
    // ============================================================

    /**
     * Резолвит groupName/configurationName → соответствующие ID.
     * Семантика:
     *   - если *Id уже задан напрямую — приоритет у ID
     *   - если *Name == "__none__" — снимаем (пустая строка)
     *   - если *Name пустой — не трогаем
     *   - если *Name не найден — 400 Bad Request
     */
    private void resolveNamesToIds(DeviceRequest req) {
        if (req.getGroupId() == null && req.getGroupName() != null) {
            String raw = req.getGroupName().trim();
            if (raw.isEmpty()) {
                // не трогаем
            } else if ("__none__".equalsIgnoreCase(raw)) {
                req.setGroupId("");
            } else {
                Group g = groupRepository.findByName(raw)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.BAD_REQUEST, "Группа не найдена: " + raw));
                req.setGroupId(g.getId());
            }
        }
        if (req.getConfigurationId() == null && req.getConfigurationName() != null) {
            String raw = req.getConfigurationName().trim();
            if (raw.isEmpty()) {
                // не трогаем
            } else if ("__none__".equalsIgnoreCase(raw)) {
                req.setConfigurationId("");
            } else {
                Configuration c = configurationRepository.findFirstByName(raw)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.BAD_REQUEST, "Конфигурация не найдена: " + raw));
                req.setConfigurationId(c.getId());
            }
        }
    }

    /**
     * Маппинг полей. Меняет group/config ТОЛЬКО если они явно переданы (не null).
     * При отсутствии imei/serial/phone в запросе — пытается взять их из device.info.
     */
    private void applyRequestToDevice(Device d, DeviceRequest req, boolean applyDefaults) {
    if (req.getName() != null) {
        d.setName(req.getName());
    }

    // --- MODEL ---
    if (req.getModel() != null && !req.getModel().isBlank() && !"Unknown".equals(req.getModel())) {
        d.setModel(req.getModel());
    } else {
        String fromInfo = readFromInfo(d, "model");
        if (fromInfo != null) {
            d.setModel(fromInfo);
        } else if (d.getModel() == null || d.getModel().isBlank()) {
            d.setModel("Unknown");
        }
    }

    // --- MANUFACTURER ---
    if (req.getManufacturer() != null && !req.getManufacturer().isBlank() && !"Unknown".equals(req.getManufacturer())) {
        d.setManufacturer(req.getManufacturer());
    } else {
        String fromInfo = readFromInfo(d, "manufacturer");
        if (fromInfo != null) {
            d.setManufacturer(fromInfo);
        } else if (d.getManufacturer() == null || d.getManufacturer().isBlank()) {
            d.setManufacturer("Unknown");
        }
    }

    if (req.getGroupId() != null) {
        d.setGroupId(emptyToNull(req.getGroupId()));
    }
    if (req.getConfigurationId() != null) {
        d.setConfigurationId(emptyToNull(req.getConfigurationId()));
    }

    Map<String, String> props = d.getProperties() != null
            ? new HashMap<>(d.getProperties())
            : new HashMap<>();

    // --- IMEI ---
    if (req.getImei() != null) {
        if (req.getImei().isBlank()) props.remove("imei");
        else props.put("imei", req.getImei().trim());
    } else if (!props.containsKey("imei")) {
        String fromInfo = readFromInfo(d, "imei");
        if (fromInfo != null) props.put("imei", fromInfo);
    }

    // --- Serial ---
    if (req.getSerial() != null) {
        if (req.getSerial().isBlank()) props.remove("serial");
        else props.put("serial", req.getSerial().trim());
    } else if (!props.containsKey("serial")) {
        String fromInfo = readFromInfo(d, "serial");
        if (fromInfo != null) props.put("serial", fromInfo);
    }

    // --- Phone ---
    if (req.getPhone() != null) {
        if (req.getPhone().isBlank()) props.remove("phone");
        else props.put("phone", req.getPhone().trim());
    } else if (!props.containsKey("phone")) {
        String fromInfo = readFromInfo(d, "phone");
        if (fromInfo != null) props.put("phone", fromInfo);
    }

    d.setProperties(props);
}

    /** Безопасно читает строковое поле из JSONB device.info. */
    private String readFromInfo(Device d, String key) {
        String raw = d.getInfo();
        if (raw == null || raw.isBlank()) return null;
        try {
            JsonNode node = objectMapper.readTree(raw);
            JsonNode v = node.get(key);
            if (v == null || v.isNull()) return null;
            String s = v.asText();
            return (s == null || s.isBlank()) ? null : s.trim();
        } catch (Exception e) {
            log.warn("Cannot read '{}' from device.info for deviceId={}: {}",
                    key, d.getDeviceId(), e.getMessage());
            return null;
        }
    }

    /** null/blank → null, иначе trimmed. */
    private String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
