package com.qmdm.controller;

import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupMoveRequest;
import com.qmdm.dto.GroupRequest;
import com.qmdm.dto.QrApnRequest;
import com.qmdm.dto.QrPayloadDto;
import com.qmdm.dto.QrPayloadRequest;
import com.qmdm.dto.hmdm.ApnSettings;
import com.qmdm.mapper.ApnSettingsMapper;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApn;
import com.qmdm.repository.ConfigurationApnRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.service.GroupService;
import com.qmdm.service.provisioning.QrProvisioningService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Группы (компании и проекты) — узлы дерева.
 *
 * <p><b>Разделение прав.</b> Чтение дерева доступно всем ролям панели (VIEWER видит структуру
 * и фильтрует устройства), а <b>структурные и справочные изменения — только ADMIN</b>:
 * перемещение узла меняет области действия геозон и массовых операций, поэтому оператор
 * не должен «на ходу» переставлять компании.
 *
 * <p>Полный список узлов отдаётся одним запросом ({@code GET /api/groups}): панель строит дерево
 * сама, а узлов в системе десятки — отдельные «дерево-эндпоинты» и фильтры по родителю не нужны.
 */
@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
@CrossOrigin
public class GroupController {

    private final GroupService groupService;
    private final com.qmdm.service.AuditService auditService;
    /** Профили узлов дерева (SOTI-подобная модель): наследуются всеми устройствами поддерева. */
    private final com.qmdm.service.profile.DeviceProfileService deviceProfileService;
    /** QR-код развёртывания: общий построитель payload (см. QrProvisioningService). */
    private final QrProvisioningService qrProvisioningService;
    /** Конфигурации — для резолва конфигурации по умолчанию/переопределения в QR-коде. */
    private final ConfigurationRepository configurationRepository;
    /** APN конфигурации — для bootstrap-APN в QR (когда он не задан вручную). */
    private final ConfigurationApnRepository configurationApnRepository;

    @GetMapping
    public List<GroupDTO> list(@RequestParam(required = false) String search) {
        return groupService.findAll(search);
    }

    @GetMapping("/{id}")
    public GroupDTO get(@PathVariable String id) {
        return groupService.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO create(@RequestBody GroupRequest request) {
        GroupDTO dto = groupService.create(request);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        // Человекочитаемость журнала (2026-11-24): пишем имя родителя, а не его UUID.
        details.put("parent", dto.getParentName() != null ? dto.getParentName() : "—");
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, dto.getId(), details);
        return dto;
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO update(@PathVariable String id, @RequestBody GroupRequest request) {
        GroupDTO dto = groupService.update(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id,
                Map.of("name", dto.getName() != null ? dto.getName() : ""));
        return dto;
    }

    /**
     * Перемещение узла (структура дерева). {@code parentId = null} — перенос в корень.
     * В журнал пишем «откуда → куда» именами: по UUID инцидент не разобрать.
     */
    @PostMapping("/{id}/move")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO move(@PathVariable String id, @RequestBody(required = false) GroupMoveRequest request) {
        GroupDTO before = groupService.findById(id);
        GroupDTO dto = groupService.move(id, request == null ? null : request.getParentId());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("from", before.getParentName() != null ? before.getParentName() : "—");
        details.put("to", dto.getParentName() != null ? dto.getParentName() : "—");
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id, details);
        return dto;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: после него объект недостижим, а в журнале нужно
        // человекочитаемое название, а не UUID.
        String name = groupService.findById(id).getName();
        groupService.delete(id);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id,
                Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }

    /**
     * Экспорт дерева. {@code parentId}/{@code parentName} переносятся, поэтому файл
     * восстанавливает структуру; поля {@code null} у корневых узлов — это норма.
     */
    @GetMapping("/export")
    public ResponseEntity<List<GroupRequest>> exportAll() {
        List<GroupRequest> body = groupService.findAll(null).stream().map(g -> {
            GroupRequest r = new GroupRequest();
            r.setName(g.getName());
            r.setDescription(g.getDescription());
            r.setColor(g.getColor());
            r.setParentId(g.getParentId());
            r.setParentName(g.getParentName());
            r.setDefaultConfigurationId(g.getDefaultConfigurationId());
            return r;
        }).toList();

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=groups.json")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body);
    }

    @PostMapping("/import")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> importAll(@RequestBody List<GroupRequest> groups) {
        return groupService.importAll(groups);
    }

    // ==================== QR-код развёртывания для группы ====================

    /**
     * Provisioning-QR для группы: при сканировании «чистое» устройство разворачивается
     * сразу в этот узел дерева.
     *
     * <p><b>Чем отличается от QR устройства</b> ({@code GET /api/devices/{deviceId}/qr-payload}).
     * Здесь в payload кладётся {@code kz.qurity.mdm.GROUP} (путь узла от корня) и, если
     * конфигурация резолвится, {@code kz.qurity.mdm.CONFIG} (её имя), но <b>НЕ</b> кладётся
     * {@code kz.qurity.mdm.DEVICE_ID} — код многоразовый: устройство сообщает свой номер при
     * enrollment, а группа/конфигурация применяются на сервере. Поэтому одно устройство
     * нужно заранее импортировать (авто-создания при enrollment нет), а QR годится для
     * любого их числа.
     *
     * <p><b>Конфигурация.</b> Приоритет: явный {@code configurationId} → конфигурация по
     * умолчанию узла → (если ничего) исторический дефолт сервера. Явно указанную, но
     * несуществующую конфигурацию отвергаем (400), а не отдаём молча «не тот» QR.
     *
     * @param id идентификатор узла дерева
     * @param configurationId необязательное переопределение конфигурации
     */
    @GetMapping("/{id}/qr-payload")
    @PreAuthorize("hasAuthority('device:read')")
    public QrPayloadDto qrPayload(@PathVariable String id,
                                  @RequestParam(required = false) String configurationId) {
        return buildGroupQr(id, configurationId, QrProvisioningService.Overrides.NONE);
    }

    /**
     * «Генератор QR-кода»: тот же payload, но с переопределениями (URL APK, checksum, Wi-Fi,
     * дополнительные записи bundle). Панель использует этот вариант — GET оставлен для
     * совместимости (форма маршрута не удаляется, {@code 03-api-contracts.md} §7.4).
     */
    @PostMapping("/{id}/qr-payload")
    @PreAuthorize("hasAuthority('device:read')")
    public QrPayloadDto qrPayloadWithOptions(@PathVariable String id,
                                             @Valid @RequestBody QrPayloadRequest request) {
        QrPayloadRequest req = request != null ? request : new QrPayloadRequest();
        List<ApnSettings> manualApns = req.getApn() == null
                ? List.of()
                : List.of(toApnSettings(req.getApn()));
        QrProvisioningService.Overrides overrides = new QrProvisioningService.Overrides(
                req.getDownloadLocation(), req.getSignatureChecksum(),
                req.getWifiSsid(), req.getWifiPassword(), req.getWifiSecurity(),
                req.getDeviceIdUse(), req.getExtraBundle(),
                manualApns, manualApns.isEmpty() ? null : "MANUAL", req.getAllowDataRoaming());
        return buildGroupQr(id, req.getConfigurationId(), overrides);
    }

    /**
     * Сборка QR-кода развёртывания для узла дерева.
     *
     * <p><b>Чем отличается от QR устройства</b> ({@code GET /api/devices/{deviceId}/qr-payload}).
     * Здесь в payload кладётся {@code kz.qurity.mdm.GROUP} (путь узла от корня) и, если
     * конфигурация резолвится, {@code kz.qurity.mdm.CONFIG} (её имя), но <b>НЕ</b> кладётся
     * {@code kz.qurity.mdm.DEVICE_ID} — код многоразовый: устройство сообщает свой номер при
     * enrollment, а группа/конфигурация применяются на сервере. Устройство нужно заранее
     * импортировать (авто-создания при enrollment нет).
     *
     * <p><b>Конфигурация.</b> Приоритет: явный {@code configurationId} → конфигурация по
     * умолчанию узла → (если ничего) исторический дефолт сервера. Явно указанную, но
     * несуществующую конфигурацию отвергаем (400), а не отдаём молча «не тот» QR.
     */
    private QrPayloadDto buildGroupQr(String id, String configurationId,
                                     QrProvisioningService.Overrides overrides) {
        GroupDTO group = groupService.findById(id);

        // Путь от корня через «/» — именно это значение уходит устройству (kz.qurity.mdm.GROUP).
        // Клиент делит строку по запятой, поэтому в QR обязан попасть ОДИН путь без запятых.
        String groupPath = (group.getPath() != null && !group.getPath().isEmpty())
                ? String.join("/", group.getPath())
                : group.getName();

        boolean explicitConfig = configurationId != null && !configurationId.isBlank();
        String configId = explicitConfig ? configurationId : group.getDefaultConfigurationId();

        Configuration config = null;
        if (configId != null && !configId.isBlank()) {
            config = configurationRepository.findById(configId).orElse(null);
            if (config == null && explicitConfig) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Конфигурация не найдена");
            }
        }
        String configurationName = config != null ? config.getName() : null;

        // ----- APN для QR (bootstrap) -----
        // Приоритет: ручной из генератора → APN конфигурации (только если override у неё ВКЛЮЧЁН).
        // Выключенный тумблер означает «конфигурация APN не управляет» — брать её точки в QR нельзя,
        // иначе после первой синхронизации они были бы сняты (§3.3 плана plan-qr-apn.md).
        List<ApnSettings> qrApns = overrides.apns();
        String apnSource = overrides.apnSource();
        if ((qrApns == null || qrApns.isEmpty()) && config != null
                && Boolean.TRUE.equals(config.getApnOverrideEnabled())) {
            List<ConfigurationApn> configApns =
                    configurationApnRepository.findByConfigurationId(config.getId());
            if (!configApns.isEmpty()) {
                qrApns = configApns.stream().map(ApnSettingsMapper.INSTANCE::toDto).toList();
                apnSource = "CONFIG";
            }
        }
        boolean hasApn = qrApns != null && !qrApns.isEmpty();
        // Роуминг для QR: явный выбор в генераторе → флаг выбранной конфигурации → нет.
        // Он обязан попасть в QR (а не только в конфигурацию): при закрытой APN мобильные данные
        // доступны лишь в роуминге, а конфигурация приедет только по связи.
        Boolean roaming = overrides.allowDataRoaming() != null
                ? overrides.allowDataRoaming()
                : (config != null && Boolean.TRUE.equals(config.getAllowDataRoaming())
                        ? Boolean.TRUE : null);
        QrProvisioningService.Overrides effective = new QrProvisioningService.Overrides(
                overrides.apkUrl(), overrides.signatureChecksum(),
                overrides.wifiSsid(), overrides.wifiPassword(), overrides.wifiSecurity(),
                overrides.deviceIdUse(), overrides.extras(),
                hasApn ? qrApns : List.of(), hasApn ? apnSource : "NONE", roaming);

        QrProvisioningService.BuiltPayload built = qrProvisioningService.buildGroupQr(
                groupPath, configurationName, config, effective);

        QrPayloadDto dto = new QrPayloadDto();
        dto.setPayload(built.payload());
        dto.setTarget("GROUP");
        dto.setGroupId(group.getId());
        dto.setGroupName(group.getName());
        dto.setGroupPath(groupPath);
        dto.setConfigurationId(config != null ? config.getId() : null);
        dto.setConfigurationName(configurationName);
        dto.setServerUrl(qrProvisioningService.getServerUrl());
        dto.setDownloadLocation(built.downloadLocation());
        dto.setSignatureChecksum(built.signatureChecksum());
        dto.setWifiSsid(built.wifiSsid());
        dto.setWifiSecurity(built.wifiSecurity());
        dto.setDeviceIdUse(built.deviceIdUse());
        dto.setExtraKeys(built.extraKeys());
        dto.setIgnoredExtraKeys(built.ignoredExtraKeys());
        dto.setApnNames(built.apnNames());
        dto.setApnSource(built.apnSource());
        dto.setAllowDataRoaming(built.allowDataRoaming());
        return dto;
    }

    /**
     * Ручной APN из генератора → DTO контура устройства ({@code ApnSettings}): тот же формат
     * уходит и в конфигурации, поэтому клиент разбирает его одним кодом.
     */
    private static ApnSettings toApnSettings(QrApnRequest req) {
        ApnSettings apn = new ApnSettings();
        apn.setEntryName(trimToNull(req.getEntryName()));
        apn.setApn(trimToNull(req.getApn()));
        apn.setUser(trimToNull(req.getUser()));
        // Пароль — значение, а не текст: пробелы не обрезаем.
        apn.setPassword(req.getPassword() == null || req.getPassword().isEmpty() ? null : req.getPassword());
        apn.setMcc(trimToNull(req.getMcc()));
        apn.setMnc(trimToNull(req.getMnc()));
        apn.setAuthType(req.getAuthType());
        // Пустая маска = «default (данные)» — как в конфигурации (ConfigurationService.apnTypesOrDefault).
        apn.setApnTypes(req.getApnTypes() == null || req.getApnTypes() <= 0 ? 1 : req.getApnTypes());
        apn.setProtocol(req.getProtocol());
        apn.setRoamingProtocol(req.getRoamingProtocol());
        apn.setCarrierEnabled(req.getCarrierEnabled());
        apn.setLastUpdate(System.currentTimeMillis());
        return apn;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    // ==================== Профили узла (SOTI-подобная модель) ====================
    //
    // Профиль, назначенный на узел, применяется ко ВСЕМ устройствам узла и его поддерева,
    // перекрывая конфигурацию. Это политика парка, поэтому изменение — ADMIN/OPERATOR,
    // чтение — все роли (иначе нельзя понять, откуда на устройстве настройка).

    /** Профили, назначенные на узел (порядок = порядок применения: первый — сильнейший). */
    @GetMapping("/{id}/profiles")
    public List<com.qmdm.dto.profile.ProfileAssignmentDto> profiles(@PathVariable String id) {
        // Узел обязан существовать: иначе панель «работала бы» с опечаткой в id.
        groupService.findById(id);
        return deviceProfileService.assignments(com.qmdm.model.DeviceProfileAssignment.Scope.GROUP, id);
    }

    /** Полная замена набора профилей на узле (порядок приходит из панели). */
    @PutMapping("/{id}/profiles")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    public List<com.qmdm.dto.profile.ProfileAssignmentDto> setProfiles(
            @PathVariable String id,
            @RequestBody com.qmdm.dto.profile.ProfileAssignOrderRequest request) {
        List<com.qmdm.dto.profile.ProfileAssignmentDto> rows = deviceProfileService.setAssignments(
                com.qmdm.model.DeviceProfileAssignment.Scope.GROUP, id, request);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", "GROUP");
        details.put("groupId", id);
        details.put("profiles", request != null && request.getProfileIds() != null
                ? request.getProfileIds().size() : 0);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_PROFILE, id, details);
        return rows;
    }
}
