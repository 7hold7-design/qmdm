package com.qmdm.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.*;
import com.qmdm.dto.hmdm.*;
import com.qmdm.model.*;
import com.qmdm.model.Configuration;
import com.qmdm.config.MdmMetrics;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.mapper.ActionMapper;
import com.qmdm.mapper.ApnSettingsMapper;
import com.qmdm.mapper.ApplicationSettingMapper;
import com.qmdm.mapper.RemoteFileMapper;
import com.qmdm.mapper.ServerConfigMapper;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.*;
import com.qmdm.service.deviceinfo.AppSettingsHistoryService;
import com.qmdm.service.deviceinfo.DeviceReportedSettingsPolicy;
import com.qmdm.service.group.GroupTreePolicy;
import com.qmdm.service.profile.DeviceProfileCollectionService;
import com.qmdm.service.profile.DeviceProfileService;
import com.qmdm.service.profile.EffectiveSettingsResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
    /** История изменений «Настроек приложений» (техдолг №45.3): запись переходов при отчёте R3. */
    private final AppSettingsHistoryService appSettingsHistoryService;
    private final CommandRepository commandRepository;
    private final MqttPublisher mqttPublisher;
    /** Лицензия (офлайн-модель): лимит абонентов и блокировка при недействительной/истёкшей лицензии. */
    private final com.qmdm.license.LicenseService licenseService;
    private final ConfigurationRepository configurationRepository;
    /** Дерево групп: разбор пути из enrollment («My Company/Sales Devices»). */
    private final GroupRepository groupRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    private final ConfigurationFileRepository configurationFileRepository;
    private final ConfigurationActionRepository configurationActionRepository;
    /** Точки доступа (APN) конфигурации — контур устройств (V39). */
    private final ConfigurationApnRepository configurationApnRepository;
    private final DeviceDetailedInfoRepository deviceDetailedInfoRepository;
    private final LoggingRuleRepository loggingRuleRepository;
    private final ApplicationVersionService applicationVersionService;

    /**
     * Профили устройств (SOTI-подобная модель): наборы настроек-переопределений на группы и
     * устройства. Применяются в конце сборки конфигурации — профиль приоритетнее конфигурации.
     */
    private final DeviceProfileService deviceProfileService;
    /** Коллекции профилей (Phase 3) — накладываются вместе с полями, в самом конце сборки. */
    private final DeviceProfileCollectionService profileCollectionService;

    /** Публичные CA-сертификаты (G9) — раздаются устройству вместе с конфигурацией. */
    private final CertificateService certificateService;

    /** Бизнес-метрики (G7): enrollment/команды/push — для дашборда Grafana. */
    private final MdmMetrics metrics;
    /** Настройки геолокации/трека: порог точности фикса для устройства. */
    private final LocationSettingsService locationSettingsService;
    /** Оценка соответствия политике (B1.1) — переоценка при поступлении данных. */
    private final ComplianceService complianceService;
    /** Публикация событий для real-time панели (SSE), см. {@code event/}. */
    private final DomainEventPublisher eventPublisher;
    /** Per-device ключ подписи контура /rest/** (ADR-030): выдача при enrollment. */
    private final DeviceAuthKeyService deviceAuthKeyService;

    /**
     * Отметить активность устройства: {@code lastSeen} обновляется при <b>любом</b> обращении к
     * серверу (локации, логи, опрос команд, отчёты, артефакты — см. {@code DeviceActivityInterceptor}),
     * а не только при device/detailed info. Тогда «последняя активность» в панели отражает реальные
     * обращения устройства (локации идут ~1/мин), и порог «Онлайн» работает корректно.
     *
     * @param deviceId идентификатор устройства из пути ({@code number}); {@code null}/пустой — no-op
     * @return число обновлённых записей (0 — устройство неизвестно; это не ошибка)
     */
    @Transactional
    public int touchLastSeen(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return 0;
        }
        return deviceRepository.touchLastSeen(deviceId, LocalDateTime.now());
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

    // ==================== Commands ====================

    public List<CommandDTO> getPendingCommands(String deviceId) {
        return commandRepository.findByDeviceIdAndStatus(deviceId, Command.CommandStatus.PENDING)
                .stream().map(CommandDTO::fromEntity).collect(Collectors.toList());
    }

    /**
     * Отправляет устройству команду «проснуться» (G10: старт/стоп удалённого управления).
     *
     * <p><b>Почему именно push, а не {@code publishCommand}.</b> Устройство подписано на
     * топик <b>равный своему {@code deviceId}</b> и разбирает сообщения как
     * {@code {"messageType":…, "payload":…}} (см. {@code PushNotificationMqttWrapper.subscribe}
     * и {@code publishPushMessage}). Публикация в {@code qmdm/commands/<id>} уходила в топик,
     * который клиент не слушает, — команда молча терялась, а сессия оставалась в {@code PENDING}.
     * Это и подтвердил прогон на устройстве.
     *
     * <p><b>Токен здесь не передаётся.</b> Push только «будит» устройство; одноразовый
     * токен выдаётся отдельным HMAC-подписанным вызовом {@code POST /rest/remote/claim/{number}}
     * ({@code 04-security-mdm.md} §7: секретам не место в брокере).
     */
    public void sendCommandToDevice(String deviceId, Command.CommandType type,
                                    Map<String, Object> parameters) {
        sendCommandToDevice(deviceId, type, parameters, DEFAULT_COMMAND_TTL_MINUTES);
    }

    /** TTL панельных команд: устройство должно забрать их в пределах сессии администратора. */
    public static final int DEFAULT_COMMAND_TTL_MINUTES = 5;

    /**
     * Доставка команды устройству <b>через правильный push-тип</b>
     * ({@code DeviceService.toPushMessage}) с настраиваемым TTL.
     *
     * <p><b>Зачем возвращаемый результат.</b> Вызывающему (в т.ч. действиям геозон) важно
     * отличать «push ушёл» от «тип вообще не поддержан клиентом»: без этого аудит писал бы
     * «применено» для команды, которую устройство не умеет исполнять (дефект геозон: действие
     * всегда слало {@code configUpdated}, поэтому {@code reboot}/{@code wipeData}/{@code passwordReset}
     * до устройства не доходили, а в журнале значились выполненными).
     *
     * @param ttlMinutes срок жизни команды (offline-устройство забирает её при выходе на связь)
     * @return {@link Delivery#PUBLISHED} — push отправлен; {@link Delivery#QUEUED_FOR_POLLING} —
     *         тип поддержан, но MQTT недоступен (устройство заберёт polling-ом);
     *         {@link Delivery#UNSUPPORTED} — у команды нет push-маппинга (клиент её не исполняет)
     */
    @Transactional
    public Delivery sendCommandToDevice(String deviceId, Command.CommandType type,
                                        Map<String, Object> parameters, int ttlMinutes) {
        PreparedCommand prepared = prepareCommandToDevice(deviceId, type, parameters, ttlMinutes);
        return publishPrepared(deviceId, type, prepared);
    }

    /**
     * Подготовленная (но ещё не отправленная) команда: запись в БД уже сделана.
     *
     * @param id   {@code commands.id}
     * @param push готовое push-сообщение; {@code null} — у типа команды нет push-маппинга,
     *             то есть клиент её не исполнит
     */
    public record PreparedCommand(String id, com.qmdm.dto.hmdm.PushMessage push) {

        /** Поддержан ли тип команды клиентом (есть push-маппинг). */
        public boolean pushSupported() {
            return push != null;
        }
    }

    /**
     * Записывает команду (статус {@code PENDING}) и возвращает готовый push, <b>ничего не публикуя</b>.
     *
     * <p><b>Зачем запись отделена от отправки.</b> Запись обязана попасть в транзакцию
     * <i>вызывающего</i>. Вызов из {@code TransactionSynchronization.afterCommit} присоединяется
     * к уже закоммиченной транзакции, и такой «вложенный по REQUIRED» вызов молча не коммитится:
     * команда и флаги устройства исчезали (дефект: действие геозоны показывало {@code applied},
     * а на устройстве ничего не происходило). Поэтому записи делает фаза планирования, а
     * после коммита выполняются только побочные эффекты — публикация и отметка статуса
     * в отдельной транзакции ({@link #markCommandSent}).
     *
     * <p><b>Побочный эффект на стороне сервера</b> (флаг {@code locked} для LOCK/UNLOCK)
     * выполняется здесь же: клиент блокирует экран по флагу, приходящему в конфигурации,
     * а не по самому push-сообщению.
     */
    @Transactional
    public PreparedCommand prepareCommandToDevice(String deviceId, Command.CommandType type,
                                                  Map<String, Object> parameters, int ttlMinutes) {
        enforceCommandLicense(type);
        Command command = new Command();
        command.setDeviceId(deviceId);
        command.setType(type);
        command.setParameters(parameters);
        command.setStatus(Command.CommandStatus.PENDING);
        command.setExpiresAt(LocalDateTime.now().plusMinutes(ttlMinutes));
        command = commandRepository.save(command);

        // Флаг блокировки — часть карточки устройства и источник поля `lock` в конфигурации.
        if (type == Command.CommandType.LOCK_DEVICE) {
            setDeviceLocked(deviceId, true, extractLockMessage(parameters));
        } else if (type == Command.CommandType.UNLOCK_DEVICE) {
            setDeviceLocked(deviceId, false, null);
        }

        com.qmdm.dto.hmdm.PushMessage push = toPushMessage(command);
        if (push == null) {
            log.warn("No push mapping for command {} ({}), device {}: unsupported by client",
                    command.getId(), type, deviceId);
        }
        return new PreparedCommand(command.getId(), push);
    }

    /**
     * Публикует подготовленную команду и отмечает её отправленной. Выполняется в
     * <b>собственной</b> транзакции ({@link Propagation#REQUIRES_NEW}).
     *
     * <p><b>Зачем отдельная транзакция.</b> Метод вызывается <i>после коммита</i> основной
     * транзакции (действия геозон, G5). В этот момент ресурс транзакции ещё привязан к потоку,
     * поэтому обычный {@code REQUIRED}-вызов присоединился бы к уже закоммиченной транзакции —
     * и отметка {@code SENT} молча не сохранилась бы (та же ловушка, что описана в
     * {@link #prepareCommandToDevice}).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Delivery publishPreparedCommand(String deviceId, Command.CommandType type, PreparedCommand prepared) {
        return publishPrepared(deviceId, type, prepared);
    }

    /** Публикует подготовленную команду и сообщает её судьбу вызывающему. */
    private Delivery publishPrepared(String deviceId, Command.CommandType type, PreparedCommand prepared) {
        if (!prepared.pushSupported()) {
            return Delivery.UNSUPPORTED;
        }
        boolean published = mqttPublisher.publishPushMessage(deviceId, prepared.push());
        if (published) {
            if (awaitsDeviceConfirmation(type)) {
                // Сообщение администратора: «брокер принял» ≠ «устройство получило». Оставляем
                // PENDING, чтобы опрос (≤15 минут) доставил его офлайн-устройству или устройству
                // с истёкшей сессией брокера; терминальный статус поставит подтверждение устройства
                // (DELIVERED/COMPLETED), а срок закроет CommandExpiryJob.
                log.info("Message push published for command {}, device {}: stays PENDING until device ack",
                        prepared.id(), deviceId);
            } else {
                commandRepository.findById(prepared.id()).ifPresent(command -> {
                    command.setStatus(Command.CommandStatus.SENT);
                    command.setSentAt(LocalDateTime.now());
                    commandRepository.save(command);
                });
                eventPublisher.commandStatus(deviceId, prepared.id());
                log.info("Command published to device {}: {}", deviceId, type);
            }
        } else {
            // MQTT недоступен: устройство заберёт команду polling-ом (не теряется).
            log.warn("Push not published for command {} ({}), device {}: left PENDING for polling",
                    prepared.id(), type, deviceId);
        }
        // G7: метрика отправки команды (по типу) — общий счётчик панельных и геозонных команд.
        metrics.commandSent(type == null ? null : type.name());
        return published ? Delivery.PUBLISHED : Delivery.QUEUED_FOR_POLLING;
    }

    /**
     * Типы команд, для которых подтверждение устройства важнее факта публикации: {@code SHOW_MESSAGE}.
     *
     * <p>Брокер принимает публикацию и для офлайн-устройства (persistent-сессия клиента хранит
     * QoS-1 очередь), но очередь истекает ({@code persistent_client_expiration 1d}) и теряется при
     * сбросе сессии. Поэтому для сообщения «опубликовано» ≠ «доставлено»: статус ставит устройство
     * своим подтверждением ({@code MessageService.acknowledge}).
     */
    private static boolean awaitsDeviceConfirmation(Command.CommandType type) {
        return type == Command.CommandType.SHOW_MESSAGE;
    }

    /** Результат доставки команды устройству (см. {@link #sendCommandToDevice}). */
    public enum Delivery {
        /** Push опубликован в брокер. */
        PUBLISHED,
        /** Тип поддержан, но MQTT недоступен — команда ждёт polling-а (доставится). */
        QUEUED_FOR_POLLING,
        /** У команды нет push-маппинга: клиент такой тип не исполняет. */
        UNSUPPORTED
    }

    /** TTL команды авто-удаления приложения: устройство может быть offline — заберёт при появлении связи. */
    public static final int APP_UNINSTALL_TTL_MINUTES = 30;

    /** Устройство + подготовленная (ещё не опубликованная) команда — для публикации после коммита. */
    public record AppUninstallTask(String deviceId, PreparedCommand command) {}

    /**
     * Ставит команду {@code UNINSTALL_APP} каждому устройству конфигурации — по одной на пакет.
     * Используется при удалении приложения из конфигурации (ADR-023): клиент исполняет команду
     * штатным каналом {@code uninstallApp} (Device Owner, {@code PackageInstaller.uninstall}).
     *
     * <p><b>Записи — в транзакции вызывающего</b> (см. {@link #prepareCommandToDevice}).
     * Публикация выполняется вызывающим <b>после коммита</b> через
     * {@link #publishPreparedCommand} — иначе откат сохранения конфигурации оставил бы команды.
     *
     * <p>Лицензия в блокирующем состоянии запрещает команды (кроме factory reset): такая задача
     * пропускается с {@code WARN}, чтобы сохранение конфигурации не падало.
     *
     * @return задачи для публикации после коммита (пусто — устройств/пакетов нет или команды пропущены)
     */
    @Transactional
    public List<AppUninstallTask> scheduleAppUninstallsForConfig(String configId, Collection<String> packages) {
        if (configId == null || packages == null || packages.isEmpty()) {
            return List.of();
        }
        List<Device> devices = deviceRepository.findByConfigurationId(configId);
        if (devices.isEmpty()) {
            return List.of();
        }
        List<AppUninstallTask> tasks = new ArrayList<>();
        for (Device device : devices) {
            for (String pkg : new LinkedHashSet<>(packages)) {
                if (pkg == null || pkg.isBlank()) {
                    continue;
                }
                try {
                    PreparedCommand prepared = prepareCommandToDevice(
                            device.getDeviceId(), Command.CommandType.UNINSTALL_APP,
                            Map.of("pkg", pkg), APP_UNINSTALL_TTL_MINUTES);
                    if (prepared.pushSupported()) {
                        tasks.add(new AppUninstallTask(device.getDeviceId(), prepared));
                    }
                } catch (ResponseStatusException e) {
                    log.warn("App uninstall command for {} skipped (device {}): {}",
                            pkg, device.getDeviceId(), e.getReason());
                }
            }
        }
        return tasks;
    }

    public DeviceDTO getDevice(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));
        return DeviceDTO.fromEntity(device);
    }

    /**
     * Применяет лицензионную политику к команде: при блокирующем состоянии лицензии
     * разрешён только сброс к заводским настройкам (factory reset). Остальные команды
     * недоступны — управление приостановлено (решение владельца; {@code 04-security-mdm.md} §3).
     */
    private void enforceCommandLicense(Command.CommandType type) {
        if (licenseService.isBlocking() && type != Command.CommandType.WIPE_DEVICE) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Лицензия недействительна или истекла: доступен только сброс устройства "
                            + "к заводским настройкам.");
        }
    }

    public void sendCommand(String deviceId, CommandDTO commandDTO) {
        enforceCommandLicense(commandDTO.getType());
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
        // G7: метрика отправки команды (по типу) — общий путь панельных команд.
        metrics.commandSent(commandDTO.getType() == null ? null : commandDTO.getType().name());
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

    public List<CommandDTO> getAllCommands(String deviceId) {
        return commandRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(CommandDTO::fromEntity).collect(Collectors.toList());
    }

    /**
     * Привязка устройства к группе (компании/проекту); {@code groupId} пустой/{@code null} — отвязать.
     *
     * <p><b>Почему это в сервисе и в транзакции.</b> Раньше контроллер делал
     * {@code findById(...)} + {@code repository.save(...)} <b>без транзакции</b>: сущность
     * возвращалась уже отсоединённой, {@code save} уходил в {@code em.merge}, а Hibernate
     * отказывается сливать сущность с пустым {@code @Version} —
     * «detached entity … has an uninitialized version value 'null'». В транзакции сущность
     * управляемая, и изменение пишется обычной проверкой «грязных» полей (дефект найден
     * прогоном на стенде 2026-11-29).
     *
     * @throws ResponseStatusException 404 — устройство не найдено, 400 — группа не найдена
     */
    public DeviceDTO assignGroup(String deviceUuid, String groupId) {
        Device device = deviceRepository.findById(deviceUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));

        String target = (groupId == null || groupId.isBlank()) ? null : groupId;
        if (target != null && !groupRepository.existsById(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Группа не найдена");
        }
        device.setGroupId(target);
        log.info("Device {} group set to {}", device.getDeviceId(), target);
        return DeviceDTO.fromEntity(device);
    }

    // ==================== HMDM config ====================

    public ServerConfigResponse getHmdmConfigForDevice(String deviceNumber,
                                                       DeviceEnrollOptions options) {
        return getHmdmConfigForDevice(deviceNumber, options, null);
    }

    public ServerConfigResponse getHmdmConfigForDevice(String deviceNumber,
                                                       DeviceEnrollOptions options,
                                                       String cpuArch) {
        // Лицензия: при недействительной/истёкшей — enrollment запрещён (403).
        licenseService.assertEnrollmentAllowed();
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

        // 4. Компания/проект из enrollment: groups = ["My Company/Sales Devices"].
        //    Группа ставится только «на входе» (когда она ещё не назначена): иначе повторный sync
        //    затирал бы решение администратора, принятое в панели после развёртывания.
        if (device.getGroupId() == null && options != null && options.getGroups() != null) {
            String groupPath = options.getGroups().stream()
                    .filter(g -> g != null && !g.isBlank())
                    .findFirst().orElse(null);
            if (groupPath != null) {
                List<Group> allGroups = groupRepository.findAll();
                GroupTreePolicy.ResolveResult resolved = GroupTreePolicy.resolveByPath(groupPath, allGroups);
                if (resolved.found()) {
                    device.setGroupId(resolved.group().getId());
                    log.info("Enrollment: device {} assigned to group '{}' (path: {})",
                            device.getDeviceId(), resolved.group().getName(),
                            String.join("/", GroupTreePolicy.pathNames(resolved.group().getId(),
                                    GroupTreePolicy.byId(allGroups))));
                } else {
                    // Enrollment не ломаем: устройство подключится без группы, причина — в логе.
                    log.warn("Enrollment group '{}' not applied for device {}: {}",
                            groupPath, device.getDeviceId(), resolved.problem());
                }
            }
        }

        // 4a. Конфигурация: явная из enrollment → «по умолчанию» у компании/проекта → исторический дефолт.
        //     Как и группа — только если конфигурация ещё не назначена (панель приоритетнее повторного sync).
        if (device.getConfigurationId() == null) {
            String chosen = null;
            if (options != null && options.getConfiguration() != null && !options.getConfiguration().isBlank()) {
                String raw = options.getConfiguration().trim();
                chosen = configurationRepository.findById(raw).map(Configuration::getId)
                        .or(() -> configurationRepository.findFirstByName(raw).map(Configuration::getId))
                        .orElse(null);
                if (chosen == null) {
                    log.warn("Enrollment configuration '{}' not found for device {}", raw, device.getDeviceId());
                }
            }
            if (chosen == null && device.getGroupId() != null) {
                String groupDefault = groupRepository.findById(device.getGroupId())
                        .map(Group::getDefaultConfigurationId).orElse(null);
                if (groupDefault != null && configurationRepository.existsById(groupDefault)) {
                    chosen = groupDefault;
                    log.info("Enrollment: device {} took default configuration of its group ({})",
                            device.getDeviceId(), groupDefault);
                } else if (groupDefault != null) {
                    log.warn("Group default configuration {} not found for device {}", groupDefault, device.getDeviceId());
                }
            }
            device.setConfigurationId(chosen != null ? chosen : "00000000-0000-0000-0000-000000000001");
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
        List<ConfigurationApn> apns =
                configurationApnRepository.findByConfigurationId(config.getId());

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

        // Привязка устройства к ICCID (V55, per-device): SIM-блокировка при «чужой» карте.
        // Значение device-специфично, поэтому профилями не переопределяется (см. ServerConfigMapper).
        serverConfig.setAllowedIccid(device.getBoundIccid());

        // Режим «Потеряно» (V66, per-device): клиент блокирует экран, показывает контакты для
        // возврата и форсирует слежение. Durable: приходит в каждой конфигурации, поэтому
        // переживает ребут и офлайн (push lostModeChanged лишь ускоряет доставку).
        if (Boolean.TRUE.equals(device.getLostMode())) {
            ServerConfig.LostModeConfig lostConfig = new ServerConfig.LostModeConfig();
            lostConfig.setEnabled(true);
            lostConfig.setMessage(device.getLostMessage());
            lostConfig.setContactPhone(device.getLostContactPhone());
            lostConfig.setContactEmail(device.getLostContactEmail());
            serverConfig.setLostMode(lostConfig);
        } else {
            serverConfig.setLostMode(null);
        }


        serverConfig.setApplications(buildApplicationsForConfig(configApps, cpuArch));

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

        // CA-сертификаты (G9): публичные CA, привязанные к конфигурации. Устройство
        // скачивает их, сверяет sha256 и устанавливает через installCaCert.
        serverConfig.setCaCertificates(certificateService.findByConfiguration(config.getId()));

        // APN (V39): точки доступа конфигурации. Устройство применяет их как override APN
        // (Device Owner, API 28+) только если apnOverrideEnabled = true. Пароль APN —
        // учётные данные: передаётся по подписанному каналу и не логируется.
        List<ApnSettings> apnsForResponse = apns.stream()
                .map(ApnSettingsMapper.INSTANCE::toDto)
                .collect(Collectors.toList());
        serverConfig.setApnSettings(apnsForResponse);

        // Порог точности фикса и сэмплинг геолокации (панель «Настройки → Геолокация и трек»):
        // единая точка — LocationSettingsService.applyTo, чтобы предпросмотр профилей
        // («Эффективные настройки») видел ровно тот же набор значений.
        locationSettingsService.applyTo(serverConfig);

        // ПРОФИЛИ УСТРОЙСТВА (SOTI-подобная модель): накладываются в САМОМ КОНЦЕ сборки, поэтому
        // перекрывают и значения конфигурации, и глобальные настройки панели. Приоритет:
        // устройство > более глубокая группа > priority внутри уровня > конфигурация (см.
        // EffectiveSettingsResolver). Без назначенных профилей результат не меняется.
        // Профили вычисляются один раз: их используют и поля, и коллекции (Phase 3).
        List<EffectiveSettingsResolver.Applicable> applicableProfiles =
                deviceProfileService.applicableProfiles(device);
        deviceProfileService.applyProfiles(serverConfig, applicableProfiles, device);
        // Коллекции (Phase 3): приложения, файлы, APN, действия, настройки приложений —
        // стратегии ADD / EXCLUDE / REPLACE (CollectionMergePolicy).
        profileCollectionService.applyCollections(serverConfig, applicableProfiles);

        // G7: метрика enrollment — устройство, известное серверу, получило конфигурацию.
        metrics.enrollment();

        ServerConfigResponse response = new ServerConfigResponse();
        response.setStatus("OK");
        response.setData(serverConfig);

        // Per-device ключ подписи /rest/** (ADR-030): выдаём один раз — при первом enrollment.
        // Ключ возвращается только когда он реально выдан (повторный sync — null). Секрет в лог
        // не пишем (04 §1.2). Устройство импортирует его в Keystore и подписывает только им.
        String issuedKey = deviceAuthKeyService.issueIfMissing(device);
        if (issuedKey != null) {
            deviceRepository.save(device);
            response.setAuthKey(issuedKey);
            log.info("Per-device auth key issued for device {} (v{})",
                    device.getDeviceId(), device.getAuthKeyVersion());
        }
        return response;
    }

    // ==================== Привязка к ICCID (per-device SIM-блокировка, V55) ====================

    /** Токен ICCID/префикса: только цифры, длина 4..32. */
    private static final java.util.regex.Pattern ICCID_TOKEN =
            java.util.regex.Pattern.compile("[0-9]{4,32}");
    /** Максимум значений в привязке (полный ICCID/префикс на слот + запас). */
    private static final int MAX_ICCID_VALUES = 20;

    /**
     * Привязывает устройство к ICCID, <b>сообщённому устройством</b> (снимок {@code devices.info}).
     *
     * <p>Источник — то, что реально прислало устройство, а не значение из браузера: подсунуть
     * произвольную строку администратором нельзя (`.clinerules/04-security-mdm.md` §2).
     * Если ICCID ещё не сообщён — {@code 400}.
     */
    public DeviceDTO bindSimToReported(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        String reported = reportedIccids(device.getInfo());
        if (reported == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Устройство ещё не сообщало ICCID — привязка к текущей SIM невозможна");
        }
        device.setBoundIccid(reported);
        deviceRepository.save(device);
        return DeviceDTO.fromEntity(device);
    }

    /**
     * Привязывает устройство к указанному ICCID/префиксу (ручной ввод панели). Недопустимое
     * значение → {@code 400}. Несколько значений — через запятую.
     */
    public DeviceDTO bindSim(String deviceId, String iccid) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        String normalized = normalizeIccidList(iccid);
        if (normalized == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Некорректный ICCID: ожидаются цифры (4..32), несколько значений — через запятую");
        }
        device.setBoundIccid(normalized);
        deviceRepository.save(device);
        return DeviceDTO.fromEntity(device);
    }

    /** Снимает привязку к ICCID (политика SIM-блокировки выключается). */
    public DeviceDTO unbindSim(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        device.setBoundIccid(null);
        deviceRepository.save(device);
        return DeviceDTO.fromEntity(device);
    }

    // ==================== Режим «Потеряно» (анти-кража, V66) ====================
    //
    // Per-device состояние + durable доставка через ServerConfig (клиент применяет при синхронизации)
    // и push lostModeChanged для онлайн-устройства. Разбор решений -- adr-035-lost-mode.md.

    /**
     * Текущее состояние режима «Потеряно» устройства.
     *
     * @throws ResponseStatusException 404 — устройство не найдено
     */
    @Transactional(readOnly = true)
    public com.qmdm.dto.lost.LostModeDto getLostMode(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        return toLostModeDto(device);
    }

    /**
     * Включает режим «Потеряно». Текст и контакты — недоверенный ввод: нормализуются
     * {@link com.qmdm.service.lost.LostModePolicy}. Обязателен хотя бы один контакт.
     *
     * <p>Запись — в текущей транзакции; push {@code lostModeChanged} публикуется <b>после коммита</b>
     * (побочный эффект, {@code 02-server-backend.md} §6a.4). Дополнительно устройство применяет режим
     * при следующей синхронизации (durable-поле {@code ServerConfig.lostMode}).
     *
     * @param actor логин администратора (для аудита; не секрет)
     */
    @Transactional
    public com.qmdm.dto.lost.LostModeDto activateLostMode(String deviceId,
                                                          com.qmdm.dto.lost.LostModeRequest request,
                                                          String actor) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));

        String message = com.qmdm.service.lost.LostModePolicy.sanitizeText(
                request.getMessage(), com.qmdm.service.lost.LostModePolicy.MAX_MESSAGE_LENGTH);
        String phone = com.qmdm.service.lost.LostModePolicy.sanitizeContact(
                request.getContactPhone(), com.qmdm.service.lost.LostModePolicy.MAX_PHONE_LENGTH);
        String email = com.qmdm.service.lost.LostModePolicy.sanitizeContact(
                request.getContactEmail(), com.qmdm.service.lost.LostModePolicy.MAX_EMAIL_LENGTH);
        if (!com.qmdm.service.lost.LostModePolicy.hasContact(phone, email)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Укажите хотя бы один контакт для возврата (телефон или e-mail)");
        }

        device.setLostMode(true);
        device.setLostMessage(message);
        device.setLostContactPhone(phone);
        device.setLostContactEmail(email);
        device.setLostActivatedAt(LocalDateTime.now());
        device.setLostActivatedBy(actor);
        deviceRepository.save(device);

        log.info("Lost mode activated for device {}: {}", deviceId,
                com.qmdm.service.lost.LostModePolicy.describeForLog(true, message, phone, email));
        eventPublisher.deviceUpdated(deviceId);
        // push после коммита: онлайн-устройство перечитывает конфигурацию сразу, офлайн — по опросу.
        publishLostModeChangedAfterCommit(deviceId);
        return toLostModeDto(device);
    }

    /**
     * Снимает режим «Потеряно» (идемпотентно). Устройство закрывает экран потери при следующей
     * синхронизации (и сразу — по push {@code lostModeChanged}).
     *
     * @throws ResponseStatusException 404 — устройство не найдено
     */
    @Transactional
    public com.qmdm.dto.lost.LostModeDto deactivateLostMode(String deviceId, String actor) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));

        boolean wasActive = Boolean.TRUE.equals(device.getLostMode());
        device.setLostMode(false);
        device.setLostMessage(null);
        device.setLostContactPhone(null);
        device.setLostContactEmail(null);
        device.setLostActivatedAt(null);
        device.setLostActivatedBy(null);
        deviceRepository.save(device);

        if (wasActive) {
            log.info("Lost mode deactivated for device {} by {}", deviceId,
                    (actor != null ? actor : "-"));
            eventPublisher.deviceUpdated(deviceId);
            publishLostModeChangedAfterCommit(deviceId);
        }
        return toLostModeDto(device);
    }

    /** {@code lostModeChanged} устройству через MQTT — после коммита (см. {@link #publishConfigUpdatedAfterCommit}). */
    private void publishLostModeChangedAfterCommit(String deviceId) {
        runAfterCommit(() -> {
            try {
                com.qmdm.dto.hmdm.PushMessage push = new com.qmdm.dto.hmdm.PushMessage();
                push.setMessageType("lostModeChanged");
                push.setPayload(null);
                boolean ok = mqttPublisher.publishPushMessage(deviceId, push);
                log.info("lostModeChanged push for device {}: sent={}", deviceId, ok);
            } catch (Exception e) {
                log.warn("Failed to publish lostModeChanged push for device {}: {}", deviceId, e.getMessage());
            }
        });
    }

    private com.qmdm.dto.lost.LostModeDto toLostModeDto(Device device) {
        com.qmdm.dto.lost.LostModeDto dto = new com.qmdm.dto.lost.LostModeDto();
        dto.setDeviceId(device.getDeviceId());
        dto.setEnabled(Boolean.TRUE.equals(device.getLostMode()));
        dto.setMessage(device.getLostMessage());
        dto.setContactPhone(device.getLostContactPhone());
        dto.setContactEmail(device.getLostContactEmail());
        dto.setActivatedAt(device.getLostActivatedAt());
        dto.setActivatedBy(device.getLostActivatedBy());
        return dto;
    }

    /** ICCID(slot 0/1) из снимка device info — нормализованный CSV или {@code null}. */
    private static String reportedIccids(String infoJson) {
        if (infoJson == null || infoJson.isBlank()) {
            return null;
        }
        try {
            ObjectMapper mapper = new ObjectMapper().configure(
                    com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            DeviceInfo info = mapper.readValue(infoJson, DeviceInfo.class);
            List<String> values = new ArrayList<>();
            if (info.getIccid() != null) {
                values.add(info.getIccid());
            }
            if (info.getIccid2() != null) {
                values.add(info.getIccid2());
            }
            return normalizeIccidList(String.join(",", values));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Нормализует список ICCID/префиксов (недоверенный ввод устройства и ручной ввод панели):
     * trim, только цифры длиной 4..32, дедупликация с сохранением порядка, лимит числа значений.
     * Пустой/непригодный результат → {@code null}.
     */
    private static String normalizeIccidList(String raw) {
        if (raw == null) {
            return null;
        }
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String token = part.trim();
            if (!token.isEmpty() && ICCID_TOKEN.matcher(token).matches()) {
                out.add(token);
                if (out.size() >= MAX_ICCID_VALUES) {
                    break;
                }
            }
        }
        return out.isEmpty() ? null : String.join(",", out);
    }

    /**
     * Приложения конфигурации в том виде, в каком они уходят устройству: резолв версии по
     * архитектуре, «запуск после установки/при загрузке» с fallback на каталог (ADR-020),
     * данные APK (url/checksum/размер) — или данные системного приложения.
     *
     * <p>Вынесено из сборки конфигурации, чтобы <b>редактор коллекций профиля</b> (Phase 3)
     * выбирал элементы ровно теми же значениями: профиль, добавленный «на глаз», установил бы
     * приложение без url/контрольной суммы.
     *
     * @param configApps связи приложения с конфигурацией
     * @param cpuArch    архитектура устройства ({@code null} — универсальная версия)
     */
    public List<com.qmdm.dto.hmdm.Application> buildApplicationsForConfig(
            List<ConfigurationApplication> configApps, String cpuArch) {
        List<com.qmdm.dto.hmdm.Application> appsForResponse = new ArrayList<>();
        if (configApps == null) {
            return appsForResponse;
        }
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
            // «Запуск после установки/при загрузке» — per-config с fallback на каталог (ADR-020):
            // null в связи означает «не задано» (так выглядят уже сохранённые конфигурации),
            // поэтому поведение развёрнутых устройств не меняется.
            dto.setRunAfterInstall(ca.getRunAfterInstall() != null
                    ? ca.getRunAfterInstall()
                    : (appEntity.getRunAfterInstall() != null ? appEntity.getRunAfterInstall() : false));
            dto.setRunAtBoot(ca.getRunAtBoot() != null
                    ? ca.getRunAtBoot()
                    : (appEntity.getRunAtBoot() != null ? appEntity.getRunAtBoot() : false));
            dto.setShowIcon(ca.getShowIcon());
            dto.setRemove(ca.getRemove());
            // Скрытие приложения (V57): true — устройство вызовет setApplicationHidden.
            dto.setHidden(ca.getHidden());
            dto.setType("app");
            dto.setUseKiosk(false);
            // Свой ярлык (per-config): название подписи и картинка. null = системные значения
            // приложения — значения каталога здесь намеренно НЕ подставляются (ADR-020),
            // иначе у уже развёрнутых устройств молча изменился бы вид ярлыков.
            dto.setIcon(ca.getIconUrl());
            dto.setSkipVersion(false);
            dto.setIconText(ca.getIconText());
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
        return appsForResponse;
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

        // Значения «Настроек приложений» от устройства — недоверенный ввод: нормализуем и
        // ограничиваем до сериализации (снимок попадает в devices.info, затем — в панель).
        deviceInfo.setApplicationSettings(DeviceReportedSettingsPolicy.sanitize(
                deviceInfo.getApplicationSettings(), System.currentTimeMillis()));

        // Провенанс сборки клиента — тоже недоверенный ввод: принимаем только короткий hex
        // (git-commit) или маркер «unknown», иначе null (чужую строку в UI не рисуем).
        deviceInfo.setGitCommit(sanitizeGitCommit(deviceInfo.getGitCommit()));

        // История «Настроек приложений» (техдолг №45.3): сравнить со СТАРЫМ снимком (devices.info) и
        // записать изменения — строго ДО перезаписи снимка. Класс @Transactional ⇒ снимок и журнал
        // коммитятся вместе. Значения уже санитизированы выше (недоверенный ввод).
        appSettingsHistoryService.recordTransitions(
                device.getInfo(), device, deviceInfo.getApplicationSettings());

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

    /**
     * Нормализует git-commit из device info (недоверенный ввод): hex 7..64 символов
     * (возможен суффикс {@code -dirty} — сборка из изменённого дерева) либо литерал
     * {@code unknown}; всё прочее → {@code null} (значение показывается в панели).
     */
    private static String sanitizeGitCommit(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if ("unknown".equals(v)) {
            return v;
        }
        return v.matches("^[0-9a-f]{7,64}(-dirty)?$") ? v : null;
    }

    public void assignConfiguration(String deviceId, String configurationId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));
        Configuration targetConfig = configurationRepository.findById(configurationId)
                .orElseThrow(() -> new RuntimeException("Configuration not found: " + configurationId));
        String previousConfigId = device.getConfigurationId();
        // V65: если у НОВОЙ конфигурации включено «удалять приложения вне списка», вычисляем
        // приложения СТАРОЙ конфигурации, которых нет в новой (кроме системных) — им будет
        // поставлена команда UNINSTALL_APP. Записи делаются В ТЕКУЩЕЙ транзакции (откат
        // назначения откатит и команды); публикация — после коммита, см. ниже.
        List<AppUninstallTask> uninstallTasks = collectStaleAppUninstalls(
                deviceId, previousConfigId, configurationId,
                Boolean.TRUE.equals(targetConfig.getUninstallUnlistedApps()));
        device.setConfigurationId(configurationId);
        deviceRepository.save(device);
        // Смена конфигурации = смена политики соответствия: переоцениваем сразу (B1.1).
        complianceService.evaluateAndSave(device);
        eventPublisher.deviceUpdated(deviceId);
        // Устройство должно узнать о НОВОЙ конфигурации сразу, а не «когда-нибудь».
        // Без push оно подхватило бы назначение только на 6-часовом таймере
        // (PushNotificationWorker.CONFIG_UPDATE_INTERVAL): периодический 15-минутный опрос
        // забирает лишь очередь команд (PENDING), а конфигурацию не перечитывает.
        // Было: назначение в панели сохранялось на сервере, а на устройстве не применялось
        // (дефект RF8NA0A7SPB, 2026-12-28). Пуш шлём после коммита транзакции
        // (@Transactional на классе), тем же каналом, что и ConfigurationService.
        publishConfigUpdatedAfterCommit(deviceId);
        // Команды удаления старых приложений — только после коммита назначения (ADR-007, §6a.4).
        if (!uninstallTasks.isEmpty()) {
            runAfterCommit(() -> {
                for (AppUninstallTask task : uninstallTasks) {
                    publishPreparedCommand(task.deviceId(), Command.CommandType.UNINSTALL_APP, task.command());
                }
            });
        }
    }

    /**
     * Вычисляет приложения, которые нужно удалить с устройства при смене конфигурации (V65).
     *
     * <p>Берёт приложения <b>старой</b> конфигурации, которых <b>нет в новой</b>, исключает
     * системные (их удалять нельзя) и ставит по каждому команду {@code UNINSTALL_APP} (одну на
     * пакет) — но <b>только</b> когда у новой конфигурации включён флаг
     * {@code uninstallUnlistedApps}. Это исполнение требования «при назначении новой конфигурации
     * приложения старой должны удаляться».
     *
     * <p>Записи идут в транзакции вызывающего; публикация — вызывающим после коммита.
     */
    private List<AppUninstallTask> collectStaleAppUninstalls(String deviceId, String previousConfigId,
                                                             String targetConfigId, boolean enabled) {
        if (!enabled || previousConfigId == null || previousConfigId.equals(targetConfigId)) {
            return List.of();
        }
        Set<String> newPackages = new HashSet<>();
        for (ConfigurationApplication ca : configurationApplicationRepository.findByConfigurationId(targetConfigId)) {
            com.qmdm.model.Application app = ca.getApplication();
            if (app != null && app.getPkg() != null && !app.getPkg().isBlank()) {
                newPackages.add(app.getPkg());
            }
        }
        List<AppUninstallTask> tasks = new ArrayList<>();
        for (ConfigurationApplication ca : configurationApplicationRepository.findByConfigurationId(previousConfigId)) {
            com.qmdm.model.Application app = ca.getApplication();
            if (app == null || Boolean.TRUE.equals(app.getSystemApp())) {
                // Системные приложения не удаляем (как и при удалении из конфигурации, ADR-023).
                continue;
            }
            String pkg = app.getPkg();
            if (pkg == null || pkg.isBlank() || newPackages.contains(pkg)) {
                continue;
            }
            try {
                PreparedCommand prepared = prepareCommandToDevice(
                        deviceId, Command.CommandType.UNINSTALL_APP,
                        Map.of("pkg", pkg), APP_UNINSTALL_TTL_MINUTES);
                if (prepared.pushSupported()) {
                    tasks.add(new AppUninstallTask(deviceId, prepared));
                }
            } catch (ResponseStatusException e) {
                log.warn("App uninstall on config reassignment for {} skipped (device {}): {}",
                        pkg, deviceId, e.getReason());
            }
        }
        if (!tasks.isEmpty()) {
            log.info("Configuration reassignment: {} stale app(s) -> UNINSTALL_APP for device {}",
                    tasks.size(), deviceId);
        }
        return tasks;
    }

    /**
     * {@code configUpdated} устройству через MQTT — после коммита текущей транзакции.
     * Если транзакции нет (вызов вне Spring-прокси), push публикуется сразу. Ошибка MQTT
     * не роняет операцию: команда/конфигурация уже сохранена, а доставку обеспечит
     * штатный опрос либо повторная синхронизация.
     */
    private void publishConfigUpdatedAfterCommit(String deviceId) {
        runAfterCommit(() -> {
            try {
                PushMessage push = new PushMessage();
                push.setMessageType(PushMessage.TYPE_CONFIG_UPDATED);
                push.setPayload(null);
                boolean ok = mqttPublisher.publishPushMessage(deviceId, push);
                log.info("configUpdated push after configuration assignment: device={}, sent={}",
                        deviceId, ok);
            } catch (Exception e) {
                log.warn("Failed to publish configUpdated push for device {}: {}", deviceId, e.getMessage());
            }
        });
    }

    /**
     * Выполняет действие <b>после коммита</b> текущей транзакции (побочные эффекты: MQTT/SSE,
     * но не запись в БД — см. {@code 02-server-backend.md} §6a.4). Если транзакции нет (вызов вне
     * Spring-прокси), действие выполняется сразу.
     */
    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    @Transactional
    public void saveDetailedInfo(String deviceNumber, List<DetailedInfo> infoItems) {
        Device device = deviceRepository.findByDeviceId(deviceNumber)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceNumber));

        // G7: метрика принятой телеметрии (подробная информация) — для дашборда.
        if (infoItems != null && !infoItems.isEmpty()) {
            metrics.detailedInfoIngested(infoItems.size());
        }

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
        // Просроченные команды не выдаём: срок жизни — часть смысла команды (сообщение
        // «сегодня до 18:00» не должно приехать через неделю). Закрытие записей — CommandExpiryJob.
        List<Command> commands = commandRepository.findPendingForDelivery(
                deviceNumber, LocalDateTime.now());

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

            // Инвентарь приложений (V41): путь/артефакт не нужны — устройство сканирует
            // PackageManager и высылает снимок на /rest/plugins/deviceapps/list/{number}.
            case SCAN_APPS: {
                push.setMessageType("scanApps");
                push.setPayload(null);
                return push;
            }

            // ==================== Удалённое управление (G10) ====================
            //
            // Push здесь — только «разбудить» устройство: ни токен, ни параметры соединения
            // в payload не попадают (токен выдаётся отдельным HMAC-подписанным вызовом
            // POST /rest/remote/claim/{number}). Payload несёт только sessionId — по нему
            // устройство понимает, к какой сессии относится команда.
            case START_REMOTE_CONTROL: {
                push.setMessageType("startRemoteControl");
                push.setPayload(buildSessionPayload(params));
                return push;
            }

            case STOP_REMOTE_CONTROL: {
                push.setMessageType("stopRemoteControl");
                push.setPayload(buildSessionPayload(params));
                return push;
            }

            // ==================== Киоск (действия геозон) ====================
            //
            // Клиент переключает киоск по команде: входит в COSU-режим / выходит из lock task.
            // Конфигурация при этом не меняется — состояние действует, пока администратор
            // (или противоположное действие зоны) его не снимет. Без этих веток действия
            // ENABLE_KIOSK/DISABLE_KIOSK вообще не доходили до устройства (не было маппинга).
            case ENABLE_KIOSK_MODE:
                push.setMessageType("enableKiosk");
                push.setPayload(null);
                return push;

            case DISABLE_KIOSK_MODE:
                push.setMessageType("disableKiosk");
                push.setPayload(null);
                return push;

            // ==================== Сообщения администратора (Этап 1) ====================
            //
            // Единственная команда, показывающая пользователю произвольный текст. Payload
            // собирается Jackson-ом (текст может содержать кавычки/переводы строк), а статус
            // меняется по подтверждению устройства, не по факту публикации (см. publishPrepared).
            case SHOW_MESSAGE: {
                String messagePayload = buildMessagePayload(params, cmd);
                if (messagePayload == null) {
                    // Без payload показывать нечего — команду не отдаём вовсе.
                    return null;
                }
                push.setMessageType("message");
                push.setPayload(messagePayload);
                return push;
            }

            // ==================== Режим «Потеряно» (анти-кража, V66) ====================
            //
            // Сирена — как обычные команды (payload — только длительность). Снятие режима
            // транслируется как lostModeChanged: устройство перечитывает конфигурацию, в которой
            // lostMode уже выключен, и закрывает экран потери (см. adr-035-lost-mode.md).
            case PLAY_SIREN: {
                push.setMessageType("playSiren");
                push.setPayload(buildSirenPayload(params));
                return push;
            }

            case STOP_SIREN:
                push.setMessageType("stopSiren");
                push.setPayload(null);
                return push;

            case CLEAR_LOST_MODE:
                push.setMessageType("lostModeChanged");
                push.setPayload(null);
                return push;

            default:
                log.warn("No HMDM push mapping for {}", cmd.getType());
                return null;
        }
    }

    /**
     * Payload для команд удалённого управления (G10).
     *
     * <p>Содержит только {@code sessionId}. Ни токен сессии, ни параметры кадров в push не
     * кладутся: push идёт через брокер и может быть доставлен по MQTT или polling, поэтому
     * он не место для секретов ({@code 04-security-mdm.md} §7). Значение формирует сервер,
     * поэтому вставляется как число, без экранирования.
     */
    private String buildSessionPayload(Map<String, Object> params) {
        if (params == null) {
            return null;
        }
        Object sessionId = params.get("sessionId");
        if (sessionId == null) {
            return null;
        }
        return "{\"sessionId\":" + sessionId + "}";
    }

    /**
     * Payload сирены: только длительность в секундах (значение формирует сервер — целое число,
     * экранирование не требуется). Секретов нет ({@code 04-security-mdm.md} §7).
     */
    private String buildSirenPayload(Map<String, Object> params) {
        int durationSec = 60;
        if (params != null && params.get("durationSec") != null) {
            try {
                durationSec = Integer.parseInt(String.valueOf(params.get("durationSec")).trim());
            } catch (NumberFormatException ignored) {
                // нечисловое значение — используем дефолт
            }
        }
        if (durationSec < 5 || durationSec > 600) {
            durationSec = 60;
        }
        return "{\"durationSec\":" + durationSec + "}";
    }

    /**
     * Payload сообщения администратора.
     *
     * <p><b>Почему Jackson, а не склейка строк.</b> Текст произвольный (кавычки, переводы строк,
     * эмодзи) — ручная сборка JSON, как в {@link #buildArtifactPayload}, сломалась бы на первом же
     * сообщении с кавычкой. Значения формирует сервер, но текст — данные администратора.
     *
     * <p>{@code commandId} нужен устройству, чтобы подтвердить показ именно этой команды;
     * {@code messageId} — чтобы отсечь повторную доставку (MQTT + опрос); {@code expiresAt} —
     * чтобы залежавшееся в очереди сообщение не показывалось после истечения срока.
     * Секретов в payload нет ({@code 04-security-mdm.md} §7).
     */
    private String buildMessagePayload(Map<String, Object> params, Command cmd) {
        if (params == null) {
            return null;
        }
        String text = params.get("text") == null ? null : String.valueOf(params.get("text"));
        if (text == null || text.isBlank()) {
            return null;
        }
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("commandId", cmd.getId());
        payload.put("messageId", params.get("messageId"));
        payload.put("from", params.get("from"));
        payload.put("title", params.get("title"));
        payload.put("text", text);
        payload.put("severity", params.get("severity") == null
                ? "INFO" : String.valueOf(params.get("severity")));
        payload.put("requireAck", Boolean.TRUE.equals(params.get("requireAck")));
        payload.put("expiresAt", cmd.getExpiresAt() == null ? null
                : cmd.getExpiresAt().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        try {
            return new ObjectMapper().writeValueAsString(payload);
        } catch (Exception e) {
            // Без payload устройство не покажет сообщение — команду лучше не отдавать вовсе.
            log.warn("Failed to build message payload for command {}", cmd.getId());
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
