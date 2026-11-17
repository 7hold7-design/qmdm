package com.qmdm.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.*;
import com.qmdm.dto.hmdm.*;
import com.qmdm.model.*;
import com.qmdm.model.Configuration;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.mapper.ActionMapper;
import com.qmdm.mapper.ApplicationSettingMapper;
import com.qmdm.mapper.CommandRequestMapper;
import com.qmdm.mapper.RemoteFileMapper;
import com.qmdm.mapper.ServerConfigMapper;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class DeviceService {

    private final DeviceRepository deviceRepository;
    private final CommandRepository commandRepository;
    private final MqttPublisher mqttPublisher;
    private final ConfigurationRepository configurationRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    private final ConfigurationFileRepository configurationFileRepository;
    private final ConfigurationActionRepository configurationActionRepository;
    private final DeviceDetailedInfoRepository deviceDetailedInfoRepository;
    private final LoggingRuleRepository loggingRuleRepository;
    private final ApplicationVersionService applicationVersionService;
    /** Оценка соответствия политике (B1.1) — переоценка при поступлении данных. */
    private final ComplianceService complianceService;
    /** Публикация событий для real-time панели (SSE), см. {@code event/}. */
    private final DomainEventPublisher eventPublisher;

    // ==================== Registration / reports ====================

    public Map<String, Object> registerDevice(DeviceRegistrationRequest request) {
        Device device = deviceRepository.findByDeviceId(request.getDeviceId())
                .orElse(new Device());

        device.setDeviceId(request.getDeviceId());
        device.setModel(request.getModel());
        device.setManufacturer(request.getManufacturer());
        device.setAndroidVersion(request.getAndroidVersion());
        device.setApiLevel(request.getApiLevel());
        device.setLastSeen(LocalDateTime.now());

        if (device.getId() == null) {
            device.setStatus(Device.DeviceStatus.ACTIVE);
            device.setEnrolledAt(LocalDateTime.now());
            device.setEnrollmentToken(UUID.randomUUID().toString());
        }
        deviceRepository.save(device);

        return Map.of(
                "status", "success",
                "deviceId", device.getDeviceId(),
                "enrollmentToken", device.getEnrollmentToken(),
                "serverTime", System.currentTimeMillis()
        );
    }

    public DetailedInfoConfig getDetailedInfoConfigForDevice(String deviceNumber) {
        Device device = deviceRepository.findByDeviceId(deviceNumber)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceNumber));

        Configuration config = configurationRepository.findById(device.getConfigurationId())
                .orElseThrow(() -> new RuntimeException("Configuration not found"));

        DetailedInfoConfig dto = new DetailedInfoConfig();
        dto.setSendData(Boolean.TRUE.equals(config.getDetailedInfoEnabled()));
        dto.setIntervalMins(config.getDetailedInfoIntervalMins() != null
                ? config.getDetailedInfoIntervalMins() : 15);
        return dto;
    }

    public void processDeviceReport(String deviceId, Map<String, Object> report) {
        deviceRepository.findByDeviceId(deviceId).ifPresent(device -> {
            device.setLastSeen(LocalDateTime.now());
            Object props = report.get("properties");
            if (props instanceof Map<?, ?> rawMap) {
                for (Map.Entry<?, ?> e : rawMap.entrySet()) {
                    if (e.getKey() == null) continue;
                    String key = String.valueOf(e.getKey());
                    Object value = e.getValue();
                    device.getProperties().put(key, value == null ? null : String.valueOf(value));
                }
            }
            deviceRepository.save(device);
        });
    }

    // ==================== Commands ====================

    public List<CommandDTO> getPendingCommands(String deviceId) {
        return commandRepository.findByDeviceIdAndStatus(deviceId, Command.CommandStatus.PENDING)
                .stream().map(CommandDTO::fromEntity).collect(Collectors.toList());
    }

    public void updateCommandStatus(String commandId, Map<String, Object> result) {
        commandRepository.findById(commandId).ifPresent(command -> {
            command.setStatus(Command.CommandStatus.COMPLETED);
            command.setResult(result);
            command.setCompletedAt(LocalDateTime.now());
            commandRepository.save(command);
        });
    }

    public void sendCommandToDevice(String deviceId, Command.CommandType type,
                                    Map<String, Object> parameters) {
        Command command = new Command();
        command.setDeviceId(deviceId);
        command.setType(type);
        command.setParameters(parameters);
        command.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        command = commandRepository.save(command);
        mqttPublisher.publishCommand(deviceId, command);
    }

    public List<DeviceDTO> getAllDevices() {
        return deviceRepository.findAll().stream().map(DeviceDTO::fromEntity)
                .collect(Collectors.toList());
    }

    public DeviceDTO getDevice(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));
        return DeviceDTO.fromEntity(device);
    }

    public void sendCommand(String deviceId, CommandDTO commandDTO) {
        Command command = new Command();
        command.setDeviceId(deviceId);
        command.setType(commandDTO.getType());
        command.setParameters(commandDTO.getParameters());
        command.setStatus(Command.CommandStatus.PENDING);
        command.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        command = commandRepository.save(command);
        eventPublisher.commandStatus(deviceId, command.getId());

        if (commandDTO.getType() == Command.CommandType.LOCK_DEVICE) {
            setDeviceLocked(deviceId, true, extractLockMessage(commandDTO.getParameters()));
        } else if (commandDTO.getType() == Command.CommandType.UNLOCK_DEVICE) {
            setDeviceLocked(deviceId, false, null);
        }

        PushMessage push = toPushMessage(command);
        if (push != null) {
            boolean published = mqttPublisher.publishPushMessage(deviceId, push);
            if (published) {
                command.setStatus(Command.CommandStatus.SENT);
                command.setSentAt(LocalDateTime.now());
                commandRepository.save(command);
                eventPublisher.commandStatus(deviceId, command.getId());
            } else {
                // MQTT недоступен: команда остаётся PENDING и будет отдана устройству
                // при следующем GET /rest/notifications/device/{number} (short-polling).
                // Важно для lock/unlock — причина блокировки дойдёт с небольшой задержкой.
                log.warn("Push not published for command {} ({}), device {}: left PENDING for polling",
                        command.getId(), command.getType(), deviceId);
            }
        }
    }

    @Transactional
    protected void setDeviceLocked(String deviceId, boolean locked) {
        setDeviceLocked(deviceId, locked, null);
    }

    /**
     * Блокирует/разблокирует устройство.
     *
     * @param deviceId    идентификатор устройства
     * @param locked      true — заблокировать, false — разблокировать
     * @param lockMessage причина блокировки (только для блокировки; при разблокировке очищается).
     *                    Значение валидируется: обрезается и ограничивается по длине
     *                    (защита от недоверенного ввода из панели).
     */
    @Transactional
    protected void setDeviceLocked(String deviceId, boolean locked, String lockMessage) {
        deviceRepository.findByDeviceId(deviceId).ifPresent(d -> {
            d.setLocked(locked);
            d.setLockMessage(locked ? sanitizeLockMessage(lockMessage) : null);
            deviceRepository.save(d);
            log.info("Device {} locked={}, lockMessage={}", deviceId, locked,
                    (d.getLockMessage() != null ? "set" : "none"));
            // Флаг блокировки — часть карточки устройства (и «Быстрых действий» в панели).
            eventPublisher.deviceUpdated(deviceId);
        });
    }

    /** Максимальная длина причины блокировки (совпадает с ограничением колонки devices.lock_message). */
    private static final int MAX_LOCK_MESSAGE_LENGTH = 512;

    /**
     * Нормализует причину блокировки, пришедшую из панели.
     * Данные считаются недоверенными: обрезаем пробелы, отбрасываем пустое, ограничиваем длину.
     */
    private String sanitizeLockMessage(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.length() > MAX_LOCK_MESSAGE_LENGTH) {
            trimmed = trimmed.substring(0, MAX_LOCK_MESSAGE_LENGTH);
        }
        return trimmed;
    }

    /**
     * Извлекает причину блокировки из параметров команды.
     * Ожидаемый ключ — {@code lockMessage} (совпадает с именем поля DTO).
     */
    private String extractLockMessage(Map<String, Object> parameters) {
        if (parameters == null) return null;
        Object value = parameters.get("lockMessage");
        return value != null ? String.valueOf(value) : null;
    }

    public void acknowledgeCommand(String commandId, CommandResult result) {
        commandRepository.findById(commandId).ifPresent(command -> {
            if ("SUCCESS".equals(result.getStatus())) {
                command.setStatus(Command.CommandStatus.COMPLETED);
                command.setResult(result.getResult());
            } else {
                command.setStatus(Command.CommandStatus.FAILED);
                command.setErrorMessage(result.getErrorMessage());
            }
            command.setCompletedAt(LocalDateTime.now());
            commandRepository.save(command);
            eventPublisher.commandStatus(command.getDeviceId(), command.getId());
        });
    }

    public List<CommandRequest> getHmdmPendingCommands(String deviceId) {
        return commandRepository.findByDeviceIdAndStatus(deviceId, Command.CommandStatus.PENDING)
                .stream().map(this::convertToHmdmCommandRequest).collect(Collectors.toList());
    }

    public List<CommandDTO> getAllCommands(String deviceId) {
        return commandRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(CommandDTO::fromEntity).collect(Collectors.toList());
    }

    // ==================== HMDM config ====================

    public ServerConfigResponse getHmdmConfigForDevice(String deviceNumber,
                                                       DeviceEnrollOptions options) {
        return getHmdmConfigForDevice(deviceNumber, options, null);
    }

    public ServerConfigResponse getHmdmConfigForDevice(String deviceNumber,
                                                       DeviceEnrollOptions options,
                                                       String cpuArch) {
        // 1. Безопасно извлекаем IMEI из пришедших данных (через Jackson, чтобы не зависеть от полей DTO)
        String imei = null;
        if (options != null) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                Map<String, Object> map = mapper.convertValue(options, Map.class);
                Object imeiObj = map.get("imei");
                if (imeiObj != null) imei = imeiObj.toString();
            } catch (Exception e) {
                log.warn("Failed to extract IMEI from DeviceEnrollOptions", e);
            }
        }

        // 2. Строгая проверка: ищем устройство по deviceNumber или по IMEI
        Device device = deviceRepository.findByDeviceId(deviceNumber).orElse(null);
        if (device == null && imei != null && !imei.isBlank()) {
            device = deviceRepository.findByImeiOrDeviceId(imei).orElse(null);
        }

        // 3. Если устройство не найдено — запрещаем регистрацию (отдаем 403)
        if (device == null) {
            log.warn("Enrollment rejected: deviceNumber={}, imei={} not found in imported DB", deviceNumber, imei);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Устройство с IMEI " + (imei != null ? imei : deviceNumber) + " не найдено в базе. Обратитесь к администратору.");
        }

        // 4. Если у импортированного устройства нет конфигурации — назначаем дефолтную
        if (device.getConfigurationId() == null) {
            device.setConfigurationId("00000000-0000-0000-0000-000000000001");
            deviceRepository.save(device);
        }

        Configuration config = configurationRepository.findById(device.getConfigurationId())
                .orElseThrow(() -> new RuntimeException("Configuration not found for device " + deviceNumber));

        List<ConfigurationApplication> configApps =
                configurationApplicationRepository.findByConfigurationId(config.getId());
        List<ConfigurationApplicationSetting> appSettings =
                configurationApplicationSettingRepository.findByConfigurationId(config.getId());
        List<ConfigurationFile> files =
                configurationFileRepository.findByConfigurationId(config.getId());
        List<ConfigurationAction> actions =
                configurationActionRepository.findByConfigurationId(config.getId());

        // Плоские поля конфигурации — MapStruct (ServerConfigMapper);
        // lock/lockMessage/коллекции заполняются ниже (нужны устройство, репозитории, резолв версий).
        ServerConfig serverConfig = ServerConfigMapper.INSTANCE.toServerConfig(config);

        boolean lockByConfig = config.getLock() != null && config.getLock();
        boolean lockByDevice = Boolean.TRUE.equals(device.getLocked());
        serverConfig.setLock(lockByConfig || lockByDevice);

        // Причина блокировки: приоритет у индивидуального текста устройства,
        // иначе — общий текст конфигурации (обратная совместимость).
        String deviceLockMessage = device.getLockMessage();
        serverConfig.setLockMessage(
                (deviceLockMessage != null && !deviceLockMessage.isBlank())
                        ? deviceLockMessage
                        : config.getLockMessage());

        // ---------- Приложения с резолвом версии по архитектуре ----------
        List<com.qmdm.dto.hmdm.Application> appsForResponse = new ArrayList<>();

        for (ConfigurationApplication ca : configApps) {
            com.qmdm.model.Application appEntity = ca.getApplication();
            if (appEntity == null) {
                log.warn("ConfigurationApplication {} has no application — skip", ca.getId());
                continue;
            }

            Long pinnedVersionId = ca.getApplicationVersion() != null
                    ? ca.getApplicationVersion().getId() : null;

            ApplicationVersion chosen = applicationVersionService
                    .resolve(appEntity.getId(), cpuArch, pinnedVersionId)
                    .orElse(null);

            com.qmdm.dto.hmdm.Application dto = new com.qmdm.dto.hmdm.Application();
            dto.setId(appEntity.getId());
            dto.setPkg(appEntity.getPkg());
            dto.setName(appEntity.getName());
            dto.setSystem(appEntity.getSystemApp());
            dto.setRunAfterInstall(appEntity.getRunAfterInstall());
            dto.setRunAtBoot(appEntity.getRunAtBoot() != null ? appEntity.getRunAtBoot() : false);
            dto.setShowIcon(ca.getShowIcon());
            dto.setRemove(ca.getRemove());
            dto.setType("app");
            dto.setUseKiosk(false);
            dto.setIcon(null);
            dto.setSkipVersion(false);
            dto.setIconText(null);
            dto.setScreenOrder(ca.getSortOrder() != null ? ca.getSortOrder() : 0);
            dto.setKeyCode(ca.getKeycode());
            dto.setIntent(null);
            dto.setLongTap(ca.getLongtap() != null ? ca.getLongtap() : false);
            dto.setBottom(ca.getBottom() != null ? ca.getBottom() : false);

            if (chosen != null) {
                dto.setUrl(chosen.getUrl());
                dto.setVersion(chosen.getVersion());
                dto.setVersionName(chosen.getVersion());
                dto.setCode(chosen.getVersionCode() != null ? chosen.getVersionCode() : 0);
                dto.setArchType(chosen.getArchType());
                dto.setChecksum(chosen.getChecksum());
                dto.setSize(chosen.getFileSize());
            } else if (Boolean.TRUE.equals(appEntity.getSystemApp())) {
                dto.setUrl(appEntity.getApkUrl());
                dto.setVersion(appEntity.getVersion());
                dto.setVersionName(appEntity.getVersion());
                dto.setCode(appEntity.getVersionCode() != null ? appEntity.getVersionCode() : 0);
                dto.setArchType(appEntity.getArchType());
            } else {
                log.warn("No installable version for pkg={} arch={} pinned={} — skipping",
                        appEntity.getPkg(), cpuArch, pinnedVersionId);
                continue;
            }

            appsForResponse.add(dto);
        }
        serverConfig.setApplications(appsForResponse);

        // Настройки приложений
        List<ApplicationSetting> settingsForResponse = appSettings.stream()
                .map(ApplicationSettingMapper.INSTANCE::toDto)
                .collect(Collectors.toList());
        serverConfig.setApplicationSettings(settingsForResponse);

        // Файлы
        List<RemoteFile> filesForResponse = files.stream()
                .map(RemoteFileMapper.INSTANCE::toDto)
                .collect(Collectors.toList());
        serverConfig.setFiles(filesForResponse);

        // Actions
        List<Action> actionsForResponse = actions.stream()
                .map(ActionMapper.INSTANCE::toDto)
                .collect(Collectors.toList());
        serverConfig.setActions(actionsForResponse);

        ServerConfigResponse response = new ServerConfigResponse();
        response.setStatus("OK");
        response.setData(serverConfig);
        return response;
    }

    // ==================== Info / config ====================

    public void processDeviceInfo(DeviceInfo deviceInfo) {
        log.info("Processing device info for deviceId: {}", deviceInfo.getDeviceId());

        Device device = deviceRepository.findByDeviceId(deviceInfo.getDeviceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Device not registered"));

        if (deviceInfo.getModel() != null && !deviceInfo.getModel().isEmpty()) {
            device.setModel(deviceInfo.getModel());
        } else if (device.getModel() == null) {
            device.setModel("Unknown");
        }

        if (deviceInfo.getManufacturer() != null && !deviceInfo.getManufacturer().isEmpty()) {
            device.setManufacturer(deviceInfo.getManufacturer());
        } else if (device.getManufacturer() == null) {
            device.setManufacturer("Unknown");
        }

        if (deviceInfo.getAndroidVersion() != null && !deviceInfo.getAndroidVersion().isEmpty()) {
            device.setAndroidVersion(deviceInfo.getAndroidVersion());
        }
        if (deviceInfo.getApiLevel() != null && deviceInfo.getApiLevel() > 0) {
            device.setApiLevel(deviceInfo.getApiLevel());
        }

        if (device.getName() == null || device.getName().isEmpty()
                || device.getName().equals(deviceInfo.getDeviceId())) {
            device.setName(deviceInfo.getModel() != null
                    ? deviceInfo.getModel()
                    : deviceInfo.getDeviceId());
        }

        device.setStatus(Device.DeviceStatus.ACTIVE);
        device.setLastSeen(LocalDateTime.now());

        try {
            ObjectMapper mapper = new ObjectMapper();
            device.setInfo(mapper.writeValueAsString(deviceInfo));
            deviceRepository.save(device);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize DeviceInfo", e);
            throw new RuntimeException("Failed to save device info", e);
        }
        eventPublisher.deviceUpdated(deviceInfo.getDeviceId());
    }

    public void assignConfiguration(String deviceId, String configurationId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));
        if (!configurationRepository.existsById(configurationId)) {
            throw new RuntimeException("Configuration not found: " + configurationId);
        }
        device.setConfigurationId(configurationId);
        deviceRepository.save(device);
        // Смена конфигурации = смена политики соответствия: переоцениваем сразу (B1.1).
        complianceService.evaluateAndSave(device);
        eventPublisher.deviceUpdated(deviceId);
    }

    @Transactional
    public void saveDetailedInfo(String deviceNumber, List<DetailedInfo> infoItems) {
        Device device = deviceRepository.findByDeviceId(deviceNumber)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceNumber));

        try {
            ObjectMapper mapper = new ObjectMapper();
            device.setDetailedInfo(mapper.writeValueAsString(infoItems));
            device.setLastSeen(LocalDateTime.now());
            deviceRepository.save(device);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize DetailedInfo for device {}", deviceNumber, e);
            throw new RuntimeException("Failed to save detailed info", e);
        }

        List<DeviceDetailedInfo> entities = infoItems.stream()
                .map(item -> toDetailedInfoEntity(deviceNumber, item))
                .collect(Collectors.toList());
        if (!entities.isEmpty()) {
            deviceDetailedInfoRepository.saveAll(entities);
        }
        log.info("Saved {} detailed info items for device {}", entities.size(), deviceNumber);
        // Появились свежие данные — пересчитываем соответствие политике (B1.1).
        // null-политика/отключённая оценка не даёт эффекта (сервис сам это учитывает).
        complianceService.evaluateAndSave(device);
        eventPublisher.deviceUpdated(deviceNumber);
    }

    public RemoteLogConfigResponse buildRemoteLogConfigForDevice(String number) {
        RemoteLogConfigResponse response = new RemoteLogConfigResponse();
        response.setStatus("OK");

        var deviceOpt = deviceRepository.findByDeviceId(number);
        if (deviceOpt.isEmpty() || deviceOpt.get().getConfigurationId() == null) {
            return response;
        }
        String configId = deviceOpt.get().getConfigurationId();

        var rules = loggingRuleRepository.findByConfigurationIdAndActiveTrue(configId).stream()
                .map(r -> {
                    RemoteLogRule rr = new RemoteLogRule();
                    rr.setName(r.getName());
                    rr.setEnabled(Boolean.TRUE.equals(r.getActive()));
                    rr.setPackageId(r.getPackageId());
                    rr.setLogLevel(r.getLogLevel() != null ? r.getLogLevel() : 3);
                    rr.setFilter(r.getFilter());
                    return rr;
                })
                .toList();
        response.setData(rules);
        return response;
    }

    // ==================== Push ====================

    @Transactional
    public List<com.qmdm.dto.hmdm.PushMessage> getPendingPushMessages(String deviceNumber) {
        List<Command> commands = commandRepository.findByDeviceIdAndStatus(
                deviceNumber, Command.CommandStatus.PENDING);

        List<com.qmdm.dto.hmdm.PushMessage> pushes = new ArrayList<>();
        for (Command cmd : commands) {
            com.qmdm.dto.hmdm.PushMessage push = toPushMessage(cmd);
            if (push != null) {
                pushes.add(push);
                cmd.setStatus(Command.CommandStatus.SENT);
                cmd.setSentAt(LocalDateTime.now());
                commandRepository.save(cmd);
            }
        }
        // Устройство забрало команды (short/long-polling) — статус в панели стал «SENT».
        if (!pushes.isEmpty()) {
            eventPublisher.commandStatus(deviceNumber, null);
        }
        return pushes;
    }

    // ==================== Internal ====================

    private CommandRequest convertToCommandRequest(Command command) {
        // MapStruct (CommandRequestMapper): type→String (null-safe), expiresAt→epoch seconds.
        return CommandRequestMapper.INSTANCE.toRequest(command);
    }

    private CommandRequest convertToHmdmCommandRequest(Command command) {
        return convertToCommandRequest(command);
    }

    private DeviceDetailedInfo toDetailedInfoEntity(String deviceId, DetailedInfo info) {
        DeviceDetailedInfo e = new DeviceDetailedInfo();
        e.setDeviceId(deviceId);
        e.setTs(info.getTs() > 0
                ? OffsetDateTime.ofInstant(Instant.ofEpochMilli(info.getTs()), ZoneOffset.UTC)
                : OffsetDateTime.now(ZoneOffset.UTC));

        DetailedInfo.Device d = info.getDevice();
        if (d != null) {
            e.setBatteryLevel(d.getBatteryLevel());
            e.setBatteryCharging(d.getBatteryCharging());
            e.setWifiEnabled(d.getWifi());
            e.setGpsEnabled(d.getGps());
            e.setIp(d.getIp());
            e.setKeyguard(d.getKeyguard());
            e.setRingVolume(d.getRingVolume());
            e.setMobileData(d.getMobileData());
            e.setBluetooth(d.getBluetooth());
            e.setUsbStorage(d.getUsbStorage());
            e.setMemoryTotal(d.getMemoryTotal());
            e.setMemoryAvailable(d.getMemoryAvailable());
        }

        DetailedInfo.Wifi w = info.getWifi();
        if (w != null) {
            e.setWifiRssi(w.getRssi());
            e.setWifiSsid(w.getSsid());
            e.setWifiSecurity(w.getSecurity());
            e.setWifiState(w.getState());
            e.setWifiIp(w.getIp());
            e.setWifiTx(w.getTx());
            e.setWifiRx(w.getRx());
        }

        DetailedInfo.Gps g = info.getGps();
        if (g != null) {
            e.setGpsState(g.getState());
            e.setGpsProvider(g.getProvider());
            e.setGpsLat(g.getLat());
            e.setGpsLon(g.getLon());
            e.setGpsAlt(g.getAlt());
            e.setGpsSpeed(g.getSpeed());
            e.setGpsCourse(g.getCourse());
        }

        DetailedInfo.Mobile m = info.getMobile();
        if (m != null) {
            e.setMobileRssi(m.getRssi());
            e.setMobileCarrier(m.getCarrier());
            e.setMobileNumber(m.getNumber());
            e.setMobileImsi(m.getImsi());
            e.setMobileDataFlag(m.getData());
            e.setMobileIp(m.getIp());
            e.setMobileState(m.getState());
            e.setMobileSimState(m.getSimState());
            e.setMobileTx(m.getTx());
            e.setMobileRx(m.getRx());
        }

        DetailedInfo.Mobile m2 = info.getMobile2();
        if (m2 != null) {
            e.setMobile2Rssi(m2.getRssi());
            e.setMobile2Carrier(m2.getCarrier());
            e.setMobile2Number(m2.getNumber());
            e.setMobile2Imsi(m2.getImsi());
            e.setMobile2DataFlag(m2.getData());
            e.setMobile2Ip(m2.getIp());
            e.setMobile2State(m2.getState());
            e.setMobile2SimState(m2.getSimState());
            e.setMobile2Tx(m2.getTx());
            e.setMobile2Rx(m2.getRx());
        }

        try {
            e.setRawPayload(new ObjectMapper().writeValueAsString(info));
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize raw DetailedInfo for device {}", deviceId, ex);
        }
        return e;
    }

    private com.qmdm.dto.hmdm.PushMessage toPushMessage(Command cmd) {
        if (cmd == null || cmd.getType() == null) return null;

        com.qmdm.dto.hmdm.PushMessage push = new com.qmdm.dto.hmdm.PushMessage();
        Map<String, Object> params = cmd.getParameters();

        switch (cmd.getType()) {
            case LOCK_DEVICE:
            case UNLOCK_DEVICE:
            case UPDATE_CONFIGURATION:
            case INSTALL_APP:
            case UPDATE_APP:
            case GET_DEVICE_INFO:
                push.setMessageType("configUpdated");
                push.setPayload(null);
                return push;

            case REBOOT:
                push.setMessageType("reboot");
                push.setPayload(null);
                return push;

            case RESET_PASSWORD:
                // Сброс PIN/пароля экрана блокировки через reset-token.
                // Пароль не передаётся в payload: устройство снимает его полностью
                // (resetPasswordWithToken с null-паролем). Секреты не храним.
                push.setMessageType("passwordReset");
                push.setPayload(null);
                return push;

            case UNINSTALL_APP: {
                String pkg = params != null ? String.valueOf(params.get("pkg")) : null;
                if (pkg == null || pkg.isBlank() || "null".equals(pkg)) return null;
                push.setMessageType("uninstallApp");
                push.setPayload("{\"pkg\":\"" + pkg.replace("\"", "\\\"") + "\"}");
                return push;
            }

            case WIPE_DEVICE:
                // Полный сброс к заводским настройкам.
                // ВАЖНО: ранее использовался runCommand + `am broadcast MASTER_CLEAR`, что под
                // Device Owner не работает (нет прав на защищённый broadcast). Теперь тип
                // адресный — клиент вызывает DevicePolicyManager.wipeData(0) (работает в Direct Boot).
                push.setMessageType("wipeData");
                push.setPayload(null);
                return push;

            // ==================== Удалённая поддержка (B3.2) ====================
            //
            // Команды не меняют устройство, а запускают возврат данных. Ответ придёт не
            // пушем, а артефактом (declare → upload), поэтому здесь нужен только
            // {@code artifactId}: по нему сервер связывает выгрузку с запросом и знает,
            // кому она принадлежит. Payload — JSON-строка (как в uninstallApp).
            case REQUEST_SCREENSHOT:
            case PULL_FILE: {
                push.setMessageType(cmd.getType() == Command.CommandType.REQUEST_SCREENSHOT
                        ? "requestScreenshot" : "pullFile");
                push.setPayload(buildArtifactPayload(params, cmd.getType()));
                return push;
            }

            case LIST_FILES: {
                push.setMessageType("listFiles");
                push.setPayload(buildArtifactPayload(params, cmd.getType()));
                return push;
            }

            default:
                log.warn("No HMDM push mapping for {}", cmd.getType());
                return null;
        }
    }

    /**
     * Payload для команд удалённой поддержки.
     *
     * <p>Содержит {@code artifactId} (число) и, для файловых команд, {@code path} —
     * путь <b>на устройстве</b>. Имя файла и путь санитизируются: они уходят обратно
     * устройству и попадают в UI долговременной поддержки, поэтому кавычки и переводы
     * строк экранируются (недоверенный ввод обходил панель, но данные всё равно чужие).
     */
    private String buildArtifactPayload(Map<String, Object> params, Command.CommandType type) {
        if (params == null) return null;
        Object artifactId = params.get("artifactId");
        StringBuilder json = new StringBuilder("{");
        if (artifactId != null) {
            // Число вставляем как есть: значение формирует сервер, а не пользователь.
            json.append("\"artifactId\":").append(String.valueOf(artifactId));
        }
        Object path = params.get("path");
        if (type != Command.CommandType.REQUEST_SCREENSHOT && path != null) {
            String safePath = String.valueOf(path).replace("\\", "\\\\").replace("\"", "\\\"");
            if (json.length() > 1) json.append(",");
            json.append("\"path\":\"").append(safePath).append("\"");
        }
        json.append("}");
        return json.length() > 2 ? json.toString() : null;
    }
}
