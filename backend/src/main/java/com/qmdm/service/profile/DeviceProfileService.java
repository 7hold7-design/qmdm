package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.dto.profile.DeviceProfileDto;
import com.qmdm.dto.profile.DeviceProfileRequest;
import com.qmdm.dto.profile.EffectiveSettingDto;
import com.qmdm.dto.profile.EffectiveSettingsDto;
import com.qmdm.dto.profile.ProfileAssignmentDto;
import com.qmdm.dto.profile.ProfileAssignOrderRequest;
import com.qmdm.dto.profile.ProfileCollectionItemDto;
import com.qmdm.dto.profile.ProfileExportDto;
import com.qmdm.dto.profile.ProfileFieldDto;
import com.qmdm.dto.profile.ProfileImportRequest;
import com.qmdm.dto.profile.ProfileSimulateRequest;
import com.qmdm.dto.profile.ProfileSimulationDto;
import com.qmdm.mapper.ServerConfigMapper;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceProfile;
import com.qmdm.model.DeviceProfileAssignment;
import com.qmdm.model.DeviceProfileAssignment.Scope;
import com.qmdm.model.DeviceProfileSetting;
import com.qmdm.model.Group;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceProfileAssignmentRepository;
import com.qmdm.repository.DeviceProfileRepository;
import com.qmdm.repository.DeviceProfileSettingRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GroupRepository;
import com.qmdm.service.GroupService;
import com.qmdm.service.LocationSettingsService;
import com.qmdm.service.group.GroupTreePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Профили устройств (SOTI-подобная модель): CRUD, назначения на группы/устройства и
 * <b>резолв эффективных настроек</b> (профиль имеет приоритет над конфигурацией).
 *
 * <p><b>Где применяется.</b> Единственная точка врезки в контур устройства —
 * {@code DeviceService.getHmdmConfigForDevice} (в самом конце сборки): профиль перекрывает
 * и значения конфигурации, и глобальные настройки панели. Форма ответа {@code ServerConfig}
 * при этом не меняется — Android-клиент правок не требует.
 *
 * <p><b>Что проверяется на записи.</b> Ключи и значения полей — по белому списку
 * ({@link ProfileFieldRegistry}), поэтому в БД не может попасть «неизвестное поле»; смена
 * профиля сразу рассылает устройствам {@code configUpdated} (иначе панель и устройство
 * разошлись бы до следующего 15-минутного опроса).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeviceProfileService {

    private final DeviceProfileRepository profileRepository;
    private final DeviceProfileSettingRepository settingRepository;
    private final DeviceProfileAssignmentRepository assignmentRepository;
    private final DeviceRepository deviceRepository;
    private final GroupRepository groupRepository;
    private final ConfigurationRepository configurationRepository;
    private final GroupService groupService;
    private final LocationSettingsService locationSettingsService;
    private final DeviceProfileCollectionService collectionService;
    private final MqttPublisher mqttPublisher;

    // ============================ Поля (схема формы) ============================

    /**
     * Белый список полей профиля — панель строит из него редактор (неразрешённое ввести нельзя).
     * Поля устройства и серверные политики объединены ({@code ProfileFieldCatalog}): иначе панель
     * предлагала бы меньше, чем принимает сервер, или наоборот.
     */
    @Transactional(readOnly = true)
    public List<ProfileFieldDto> fields() {
        List<ProfileFieldDto> result = new ArrayList<>();
        for (ProfileFieldSpec field : ProfileFieldCatalog.all()) {
            ProfileFieldDto dto = new ProfileFieldDto();
            dto.setKey(field.key());
            dto.setLabel(field.label());
            dto.setSection(field.section());
            dto.setType(field.type().name());
            dto.setDangerous(field.dangerous());
            dto.setMin(field.min());
            dto.setMax(field.max());
            dto.setMaxLength(field.maxLength());
            dto.setAllowed(field.allowed());
            dto.setHint(field.hint());
            dto.setUrl(field.url());
            result.add(dto);
        }
        return result;
    }

    // ============================ CRUD ============================

    @Transactional(readOnly = true)
    public List<DeviceProfileDto> findAll(String search) {
        List<DeviceProfile> profiles = (search == null || search.isBlank())
                ? profileRepository.findAllByOrderByNameAsc()
                : profileRepository.findByNameContainingIgnoreCaseOrderByNameAsc(search.trim());
        return profiles.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public DeviceProfileDto findById(String id) {
        return toDto(requireProfile(id));
    }

    @Transactional
    public DeviceProfileDto create(DeviceProfileRequest request, String username) {
        return create(request, username, false);
    }

    /**
     * Создание профиля.
     *
     * @param allowDangerous разрешены ли <b>опасные</b> поля (смена сервера, VPN-lockdown,
     *                       {@code restrictions}, TOTP, стирание данных). Требует роли ADMIN
     *                       и явного подтверждения — проверяется контроллером (ADR-022 §2.5)
     */
    @Transactional
    public DeviceProfileDto create(DeviceProfileRequest request, String username, boolean allowDangerous) {
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Имя профиля обязательно");
        }
        if (profileRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Профиль с таким именем уже существует");
        }
        LinkedHashMap<String, String> settings = validateSettings(request.getSettings());
        requireDangerousAllowed(settings, allowDangerous);

        DeviceProfile profile = new DeviceProfile();
        profile.setName(name);
        profile.setDescription(clean(request.getDescription()));
        profile.setEnabled(request.getEnabled() == null || request.getEnabled());
        profile.setCreatedBy(username);
        profileRepository.save(profile);

        applySettings(profile.getId(), settings);
        // Коллекции (Phase 3) — часть профиля: сохраняются в той же транзакции, что и поля.
        collectionService.replace(profile.getId(), request.getCollections(), allowDangerous);
        log.info("Device profile created: id={}, name={}, fields={}, dangerous={}, by={}",
                profile.getId(), profile.getName(), settings.size(),
                ProfileFieldCatalog.containsDangerous(settings.keySet()), username);
        return toDto(profile);
    }

    @Transactional
    public DeviceProfileDto update(String id, DeviceProfileRequest request) {
        return update(id, request, false);
    }

    /**
     * Изменение профиля: описание/включённость/значения полей. Назначения сохраняются — профиль
     * можно править «на ходу» и сразу рассылать результат.
     *
     * @param allowDangerous разрешены ли опасные поля (см. {@link #create})
     */
    @Transactional
    public DeviceProfileDto update(String id, DeviceProfileRequest request, boolean allowDangerous) {
        DeviceProfile profile = requireProfile(id);
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Имя профиля обязательно");
        }
        profileRepository.findByNameIgnoreCase(name).ifPresent(other -> {
            if (!Objects.equals(other.getId(), id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Профиль с таким именем уже существует");
            }
        });
        LinkedHashMap<String, String> settings = validateSettings(request.getSettings());
        requireDangerousAllowed(settings, allowDangerous);
        if (ProfileFieldCatalog.containsDangerous(settings.keySet())) {
            // Опасное поле, добавленное позже, не должно «протечь» на устройства групповых назначений.
            requireNoGroupAssignments(id);
        }

        profile.setName(name);
        profile.setDescription(clean(request.getDescription()));
        if (request.getEnabled() != null) {
            profile.setEnabled(request.getEnabled());
        }
        profileRepository.save(profile);

        applySettings(id, settings);
        // Коллекции: null означает «не трогать» (частичное сохранение из другой формы панели).
        collectionService.replace(id, request.getCollections(), allowDangerous);
        // Устройства, у которых профиль применён, обязаны получить конфигурацию сразу:
        // иначе на устройстве было бы старое значение до следующего (15-минутного) опроса.
        int sent = pushConfigUpdated(affectedDevicesForProfile(id));
        log.info("Device profile updated: id={}, name={}, fields={}, dangerous={}, devices notified={}",
                id, profile.getName(), settings.size(),
                ProfileFieldCatalog.containsDangerous(settings.keySet()), sent);
        return toDto(profile);
    }

    /**
     * Удаление профиля. Устройства, которые его использовали, получают {@code configUpdated} —
     * иначе они жили бы со «снятой» настройкой до следующего 15-минутного опроса.
     */
    @Transactional
    public void delete(String id) {
        DeviceProfile profile = requireProfile(id);
        List<Device> affected = affectedDevicesForProfile(id);
        settingRepository.deleteAllByProfileId(id);
        collectionService.deleteAll(id);
        assignmentRepository.deleteAllByProfileId(id);
        profileRepository.delete(profile);
        int sent = pushConfigUpdated(affected);
        log.info("Device profile deleted: id={}, name={}, devices notified={}", id, profile.getName(), sent);
    }

    // ============================ Назначения ============================

    /** Назначения на цель в порядке применения — для редактора «профили группы/устройства». */
    @Transactional(readOnly = true)
    public List<ProfileAssignmentDto> assignments(Scope scope, String targetId) {
        List<DeviceProfileAssignment> list = assignmentRepository.findByScopeAndTargetId(scope, targetId);
        list.sort(Comparator
                .comparing(DeviceProfileAssignment::getPriority, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(DeviceProfileAssignment::getId, Comparator.nullsLast(Long::compareTo)));
        return toAssignmentDtos(list);
    }

    /**
     * Полная замена набора профилей на цели. Порядок в списке = порядок применения
     * (первый — самый сильный); он сохраняется в поле {@code priority} (0, 1, 2 …).
     *
     * <p>Профили, которых нет в списке, с цели <b>снимаются</b>: панель присылает то состояние,
     * которое администратор видит на экране.
     */
    @Transactional
    public List<ProfileAssignmentDto> setAssignments(Scope scope, String targetId,
                                                     ProfileAssignOrderRequest request) {
        String targetName = validateTarget(scope, targetId);
        List<String> profileIds = distinct(request == null ? null : request.getProfileIds());
        if (!profileIds.isEmpty() && profileRepository.findByIdIn(profileIds).size() != profileIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Профиль не найден");
        }
        // Опасные поля — только уровень отдельного устройства (ADR-022 §2.5): профиль на узле
        // одним действием менял бы весь парк, включая смену сервера (уход устройств из-под управления).
        if (scope == Scope.GROUP && !profileIds.isEmpty()) {
            Map<String, Map<String, String>> dangerousCheck = settingsByProfile(profileIds);
            for (String profileId : profileIds) {
                if (ProfileFieldCatalog.containsDangerous(
                        dangerousCheck.getOrDefault(profileId, Map.of()).keySet())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Профиль с опасными полями нельзя назначить на группу: "
                            + "только на отдельное устройство");
                }
            }
        }

        List<Device> affected = affectedDevices(scope, targetId);
        assignmentRepository.deleteAllByTarget(scope, targetId);
        int priority = 0;
        for (String profileId : profileIds) {
            assignmentRepository.save(new DeviceProfileAssignment(profileId, scope, targetId, priority++));
        }
        int sent = pushConfigUpdated(affected);
        log.info("Profile assignments for {} '{}' replaced: profiles={}, devices notified={}",
                scope, targetName, profileIds.size(), sent);
        return assignments(scope, targetId);
    }

    /**
     * Где используется профиль (все назначения) — для карточки профиля в панели.
     * Порядок: сначала групповые (по узлам), затем устройства; внутри — по priority.
     */
    @Transactional(readOnly = true)
    public List<ProfileAssignmentDto> assignmentsOfProfile(String profileId) {
        requireProfile(profileId);
        List<DeviceProfileAssignment> list = assignmentRepository.findByProfileId(profileId);
        list.sort(Comparator
                .comparing(DeviceProfileAssignment::getScope)
                .thenComparing(DeviceProfileAssignment::getPriority, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(DeviceProfileAssignment::getId, Comparator.nullsLast(Long::compareTo)));
        return toAssignmentDtos(list);
    }

    /**
     * Применимые к устройству профили: назначенные на само устройство и на все узлы его пути
     * в дереве групп (профиль компании наследуется подгруппами).
     *
     * <p>Выключенный профиль не попадает в результат, но назначение сохраняется — включение
     * обратимо и не требует заново собирать список.
     */
    @Transactional(readOnly = true)
    public List<EffectiveSettingsResolver.Applicable> applicableProfiles(Device device) {
        if (device == null || device.getDeviceId() == null) {
            return List.of();
        }
        return applicableProfilesByDevice(List.of(device))
                .getOrDefault(device.getDeviceId(), List.of());
    }

    /**
     * Применимые профили <b>набора</b> устройств — пакетный режим для джобов и серверных политик:
     * по одному запросу на группы, назначения, профили и значения (без N+1 на парке).
     *
     * <p>Правила те же, что в {@link #applicableProfiles(Device)}: профили устройства и всех узлов
     * его пути, выключенные профили пропускаются, глубина узла считается по пути устройства.
     *
     * @return {@code deviceId → профили} (порядок применения задаёт
     *         {@link EffectiveSettingsResolver#ordered})
     */
    @Transactional(readOnly = true)
    public Map<String, List<EffectiveSettingsResolver.Applicable>> applicableProfilesByDevice(
            List<Device> devices) {
        Map<String, List<EffectiveSettingsResolver.Applicable>> result = new HashMap<>();
        if (devices == null || devices.isEmpty()) {
            return result;
        }
        // Все данные — разово: назначений и профилей в системе десятки, устройств — тысячи.
        Map<String, Group> groupsById = GroupTreePolicy.byId(groupRepository.findAll());
        List<DeviceProfileAssignment> assignments = assignmentRepository.findAll();
        if (assignments.isEmpty()) {
            return result;
        }
        List<String> profileIds = assignments.stream()
                .map(DeviceProfileAssignment::getProfileId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, DeviceProfile> profiles = new HashMap<>();
        for (DeviceProfile profile : profileRepository.findByIdIn(profileIds)) {
            profiles.put(profile.getId(), profile);
        }
        Map<String, Map<String, String>> settings = settingsByProfile(profileIds);

        for (Device device : devices) {
            if (device == null || device.getDeviceId() == null) {
                continue;
            }
            List<String> pathIds = device.getGroupId() == null
                    ? List.of()
                    : GroupTreePolicy.pathIds(device.getGroupId(), groupsById);

            List<EffectiveSettingsResolver.Applicable> list = new ArrayList<>();
            for (DeviceProfileAssignment assignment : assignments) {
                boolean onPath = assignment.getScope() == Scope.GROUP
                        && assignment.getTargetId() != null && pathIds.contains(assignment.getTargetId());
                boolean ownDevice = assignment.getScope() == Scope.DEVICE
                        && device.getDeviceId().equals(assignment.getTargetId());
                if (!onPath && !ownDevice) {
                    continue;
                }
                DeviceProfile profile = profiles.get(assignment.getProfileId());
                if (profile == null || !Boolean.TRUE.equals(profile.getEnabled())) {
                    continue;
                }
                int depth = assignment.getScope() == Scope.GROUP
                        ? depthOf(assignment.getTargetId(), pathIds) : 0;
                int priority = assignment.getPriority() == null
                        ? EffectiveSettingsResolver.DEFAULT_PRIORITY
                        : assignment.getPriority();
                list.add(new EffectiveSettingsResolver.Applicable(profile.getId(), profile.getName(),
                        assignment.getScope(), assignment.getTargetId(), priority, depth,
                        settings.getOrDefault(profile.getId(), Map.of())));
            }
            if (!list.isEmpty()) {
                result.put(device.getDeviceId(), list);
            }
        }
        return result;
    }

    /**
     * Наложение профилей на уже собранную конфигурацию устройства — вызывается из
     * {@code DeviceService.getHmdmConfigForDevice} в самом конце сборки.
     */
    public EffectiveSettingsResolver.Result applyProfiles(Device device, ServerConfig target) {
        return applyProfiles(target, applicableProfiles(device), device);
    }

    /**
     * Наложение с <b>уже вычисленным</b> списком применимых профилей: одна выборка профилей на
     * запрос конфигурации — её же использует наложение коллекций (Phase 3), иначе те же данные
     * читались бы дважды.
     */
    public EffectiveSettingsResolver.Result applyProfiles(ServerConfig target,
                                                          List<EffectiveSettingsResolver.Applicable> profiles,
                                                          Device device) {
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(target, profiles);
        String deviceId = device == null ? null : device.getDeviceId();
        if (!result.skippedFields().isEmpty()) {
            // Возможно только при ручной правке БД: на записи значения проверяет реестр.
            log.warn("Device {}: profile fields ignored (unknown or invalid): {}",
                    deviceId, result.skippedFields());
        }
        if (!result.blockedFields().isEmpty()) {
            // Опасные поля из профиля уровня группы не применяются (ADR-022 §2.5): значения
            // не логируем — только ключи.
            log.warn("Device {}: dangerous profile fields ignored at group level: {}",
                    deviceId, result.blockedFields());
        }
        if (result.hasOverrides()) {
            log.debug("Device {}: applied {} profile override(s)", deviceId, result.applied().size());
        }
        return result;
    }

    /** Источник значения: конфигурация устройства. */
    public static final String SOURCE_CONFIG = "CONFIG";
    /** Источник значения: профиль (переопределение). */
    public static final String SOURCE_PROFILE = "PROFILE";

    /**
     * Эффективные настройки устройства: значения всех разрешённых полей и <b>источник</b> каждого
     * (база — конфигурация, либо профиль с его уровнем и именем).
     *
     * <p>Отвечает на вопрос «почему на устройстве именно так» и служит для проверки перед
     * изменением: администратор видит результат до того, как устройство его получит.
     */
    @Transactional(readOnly = true)
    public EffectiveSettingsDto effectiveSettings(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
        Configuration config = device.getConfigurationId() == null
                ? null
                : configurationRepository.findById(device.getConfigurationId()).orElse(null);

        // База собирается так же, как в DeviceService: плоские поля конфигурации + глобальные
        // настройки геолокации (иначе в колонке «было» показывались бы пустые значения).
        ServerConfig base = config == null
                ? new ServerConfig()
                : ServerConfigMapper.INSTANCE.toServerConfig(config);
        locationSettingsService.applyTo(base);

        Map<String, String> beforeProfiles = new LinkedHashMap<>();
        for (ProfileFieldSpec field : ProfileFieldCatalog.all()) {
            beforeProfiles.put(field.key(), baseValue(field, base, config));
        }

        List<EffectiveSettingsResolver.Applicable> applicable = applicableProfiles(device);
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(base, applicable);

        EffectiveSettingsDto dto = new EffectiveSettingsDto();
        dto.setDeviceId(device.getDeviceId());
        dto.setDeviceName(device.getName());
        dto.setConfigurationId(config == null ? null : config.getId());
        dto.setConfigurationName(config == null ? null : config.getName());
        dto.getBlockedFields().addAll(result.blockedFields());

        Map<String, String> groupNames = groupNamesById();
        for (EffectiveSettingsResolver.Applicable profile : EffectiveSettingsResolver.ordered(applicable)) {
            ProfileAssignmentDto row = new ProfileAssignmentDto();
            row.setProfileId(profile.profileId());
            row.setProfileName(profile.profileName());
            row.setScope(profile.scope().name());
            row.setTargetId(profile.targetId());
            row.setTargetName(profile.scope() == Scope.DEVICE
                    ? device.getName()
                    : groupNames.get(profile.targetId()));
            row.setPriority(profile.priority());
            row.setEnabled(Boolean.TRUE);
            row.setSettingsCount(profile.settings().size());
            row.setDangerous(ProfileFieldCatalog.containsDangerous(profile.settings().keySet()));
            dto.getProfiles().add(row);
        }

        dto.getSettings().addAll(settingRows(base, config, beforeProfiles, result));
        return dto;
    }

    /** Строки «эффективных настроек» — общая сборка для карточки устройства и симулятора (PS1). */
    private List<EffectiveSettingDto> settingRows(ServerConfig base, Configuration config,
                                                  Map<String, String> before,
                                                  EffectiveSettingsResolver.Result result) {
        List<EffectiveSettingDto> rows = new ArrayList<>();
        for (ProfileFieldSpec field : ProfileFieldCatalog.all()) {
            String baseValue = before.get(field.key());
            EffectiveSettingsResolver.Applied applied = result.applied().get(field.key());
            // Для полей устройства итог берётся из собранной конфигурации, для серверных политик —
            // из переопределения (в ServerConfig они не пишутся): политику читает только сервер.
            String value = applied != null && PolicyFieldRegistry.find(field.key()).isPresent()
                    ? applied.value()
                    : (field instanceof ProfileFieldRegistry.Field
                            ? ProfileFieldRegistry.currentValue(base, field.key())
                            : baseValue);
            EffectiveSettingDto setting = new EffectiveSettingDto();
            setting.setKey(field.key());
            setting.setLabel(field.label());
            setting.setSection(field.section());
            setting.setType(field.type().name());
            setting.setDangerous(field.dangerous());
            setting.setValue(value);
            setting.setBaseValue(baseValue);
            setting.setSource(applied == null ? SOURCE_CONFIG : SOURCE_PROFILE);
            setting.setOverridden(applied != null && !Objects.equals(value, baseValue));
            setting.setBlocked(result.blockedFields().contains(field.key()));
            if (applied != null) {
                setting.setProfileId(applied.profileId());
                setting.setProfileName(applied.profileName());
                setting.setScope(applied.scope() == null ? null : applied.scope().name());
            }
            rows.add(setting);
        }
        return rows;
    }

    /** Цель симуляции: записи не существует, поэтому в «источнике» подписывается явно. */
    private static final String SIMULATION_TARGET = "simulation";

    /**
     * «Симулятор результата» (PS1): что получат устройства, если назначить указанные профили, —
     * <b>без изменения данных</b>.
     *
     * <p>Используются тот же резолвер и то же слияние коллекций, что и при выдаче конфигурации,
     * поэтому расхождение с реальным результатом исключено конструктивно. Профили считаются
     * профилями уровня <b>устройства</b> (так их и назначит администратор) — значит опасные поля в
     * симуляции применяются и видны как таковые.
     */
    @Transactional(readOnly = true)
    public ProfileSimulationDto simulate(ProfileSimulateRequest request) {
        List<String> ids = distinct(request == null ? null : request.getProfileIds());
        Map<String, DeviceProfile> byId = new HashMap<>();
        if (!ids.isEmpty()) {
            for (DeviceProfile profile : profileRepository.findByIdIn(ids)) {
                byId.put(profile.getId(), profile);
            }
        }
        Map<String, Map<String, String>> settings = settingsByProfile(ids);

        List<EffectiveSettingsResolver.Applicable> applicable = new ArrayList<>();
        int priority = 0;
        for (String id : ids) {
            DeviceProfile profile = byId.get(id);
            if (profile == null || !Boolean.TRUE.equals(profile.getEnabled())) {
                continue;
            }
            applicable.add(new EffectiveSettingsResolver.Applicable(profile.getId(), profile.getName(),
                    Scope.DEVICE, SIMULATION_TARGET, priority++, 0,
                    settings.getOrDefault(profile.getId(), Map.of())));
        }

        Configuration config = request == null || request.getConfigurationId() == null ? null
                : configurationRepository.findById(request.getConfigurationId()).orElse(null);
        ServerConfig base = config == null ? new ServerConfig()
                : ServerConfigMapper.INSTANCE.toServerConfig(config);
        locationSettingsService.applyTo(base);

        Map<String, String> before = new LinkedHashMap<>();
        for (ProfileFieldSpec field : ProfileFieldCatalog.all()) {
            before.put(field.key(), baseValue(field, base, config));
        }
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(base, applicable);

        ProfileSimulationDto dto = new ProfileSimulationDto();
        for (EffectiveSettingsResolver.Applicable profile : EffectiveSettingsResolver.ordered(applicable)) {
            ProfileAssignmentDto row = new ProfileAssignmentDto();
            row.setProfileId(profile.profileId());
            row.setProfileName(profile.profileName());
            row.setScope(Scope.DEVICE.name());
            row.setTargetId(SIMULATION_TARGET);
            row.setTargetName("Симуляция");
            row.setPriority(profile.priority());
            row.setEnabled(Boolean.TRUE);
            row.setSettingsCount(profile.settings().size());
            row.setDangerous(ProfileFieldCatalog.containsDangerous(profile.settings().keySet()));
            dto.getProfiles().add(row);
        }
        dto.getSettings().addAll(settingRows(base, config, before, result));

        Map<String, String> names = new LinkedHashMap<>();
        applicable.forEach(profile -> names.put(profile.profileId(), profile.profileName()));
        Map<String, CollectionMergePolicy.ProfileCollections> collections =
                collectionService.byProfiles(ids, names);
        List<CollectionMergePolicy.ProfileCollections> orderedCollections = new ArrayList<>();
        for (EffectiveSettingsResolver.Applicable profile : EffectiveSettingsResolver.ordered(applicable)) {
            CollectionMergePolicy.ProfileCollections found = collections.get(profile.profileId());
            if (found != null && found.itemsByKind() != null && !found.itemsByKind().isEmpty()) {
                orderedCollections.add(found);
            }
        }
        for (CollectionMergePolicy.Applied applied : CollectionMergePolicy.describe(orderedCollections)) {
            ProfileSimulationDto.Collection row = new ProfileSimulationDto.Collection();
            row.setKind(applied.kind());
            row.setLabel(ProfileCollectionRegistry.find(applied.kind())
                    .map(ProfileCollectionRegistry.Kind::label).orElse(applied.kind()));
            row.setStrategy(applied.strategy());
            row.setCount(applied.count());
            row.setProfileId(applied.profileId());
            row.setProfileName(applied.profileName());
            dto.getCollections().add(row);
        }
        return dto;
    }

    /** Базовое значение поля: для поля устройства — из собранного {@code ServerConfig}, для политики — из конфигурации. */
    private static String baseValue(ProfileFieldSpec field, ServerConfig base, Configuration config) {
        return field instanceof ProfileFieldRegistry.Field
                ? ProfileFieldRegistry.currentValue(base, field.key())
                : PolicyFieldRegistry.read(config, field.key());
    }

    // ============================ Экспорт / импорт / шаблоны ============================

    /** Выгрузка профиля (PE1): поля + коллекции. Идентификаторы не переносятся — см. {@link ProfileExportDto}. */
    @Transactional(readOnly = true)
    public ProfileExportDto export(String id) {
        DeviceProfile profile = requireProfile(id);
        ProfileExportDto dto = new ProfileExportDto();
        dto.setName(profile.getName());
        dto.setDescription(profile.getDescription());
        dto.setEnabled(profile.getEnabled());
        dto.setSettings(settingsByProfile(List.of(id)).getOrDefault(id, new LinkedHashMap<>()));
        dto.setCollections(collectionService.items(id));
        return dto;
    }

    /**
     * Импорт профиля (PI1): создание, а при {@code overwrite=true} — перезапись профиля с тем же
     * именем. Идёт через обычные проверки (белый список полей, опасные поля → ADMIN + подтверждение).
     */
    @Transactional
    public DeviceProfileDto importProfile(ProfileImportRequest request, String username,
                                          boolean allowDangerous) {
        DeviceProfileRequest create = new DeviceProfileRequest();
        create.setName(request.getName() == null ? "" : request.getName().trim());
        create.setDescription(request.getDescription());
        create.setEnabled(request.getEnabled());
        create.setSettings(request.getSettings() == null ? new LinkedHashMap<>() : request.getSettings());
        create.setCollections(request.getCollections());
        create.setConfirmDangerous(request.getConfirmDangerous());

        if (!Boolean.TRUE.equals(request.getOverwrite())) {
            return create(create, username, allowDangerous);
        }
        return profileRepository.findByNameIgnoreCase(create.getName())
                .map(existing -> update(existing.getId(), create, allowDangerous))
                .orElseGet(() -> create(create, username, allowDangerous));
    }

    /** Создание профиля из готового шаблона (PT2). */
    @Transactional
    public DeviceProfileDto fromTemplate(String key, String username, boolean allowDangerous) {
        ProfileTemplates.Template template = ProfileTemplates.find(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Шаблон не найден"));
        DeviceProfileRequest request = new DeviceProfileRequest();
        String name = template.name();
        if (profileRepository.existsByNameIgnoreCase(name)) {
            name = name + " (копия)";   // шаблон можно применить несколько раз
        }
        request.setName(name);
        request.setDescription(template.description());
        request.setSettings(new LinkedHashMap<>(template.settings()));
        log.info("Device profile from template: key={}, dangerous={}, by={}",
                key, template.dangerous(), username);
        return create(request, username, allowDangerous);
    }

    // ============================ Рассылка устройств ============================

    /**
     * Устройства, которых затрагивает изменение на цели: само устройство ({@code DEVICE}) либо
     * все устройства узла и его поддерева ({@code GROUP}).
     */
    @Transactional(readOnly = true)
    public List<Device> affectedDevices(Scope scope, String targetId) {
        if (scope == Scope.DEVICE) {
            return deviceRepository.findByDeviceId(targetId).map(List::of).orElseGet(List::of);
        }
        List<String> groupIds = groupService.subtreeIds(targetId);
        if (groupIds == null || groupIds.isEmpty()) {
            groupIds = List.of(targetId);
        }
        return deviceRepository.findByGroupIdIn(groupIds);
    }

    /** Устройства, затрагиваемые профилем (по всем его назначениям), без дублей. */
    @Transactional(readOnly = true)
    public List<Device> affectedDevicesForProfile(String profileId) {
        Set<String> seen = new LinkedHashSet<>();
        List<Device> result = new ArrayList<>();
        for (DeviceProfileAssignment assignment : assignmentRepository.findByProfileId(profileId)) {
            for (Device device : affectedDevices(assignment.getScope(), assignment.getTargetId())) {
                if (device.getDeviceId() != null && seen.add(device.getDeviceId())) {
                    result.add(device);
                }
            }
        }
        return result;
    }

    /**
     * {@code configUpdated} затронутым устройствам — тем же каналом, что и изменение конфигурации
     * ({@code ConfigurationService}): без него устройство подхватило бы профиль только на
     * следующем 15-минутном опросе, а панель показывала бы одно, устройство — другое.
     */
    public int pushConfigUpdated(List<Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return 0;
        }
        PushMessage push = new PushMessage();
        push.setMessageType(PushMessage.TYPE_CONFIG_UPDATED);
        push.setPayload(null);
        int sent = 0;
        int failed = 0;
        for (Device device : devices) {
            if (mqttPublisher.publishPushMessage(device.getDeviceId(), push)) sent++;
            else failed++;
        }
        log.info("configUpdated push after profile change: sent={}/{} (failed={})",
                sent, devices.size(), failed);
        return sent;
    }

    // ============================ Helpers ============================

    /**
     * Проверка значений профиля по белому списку ({@link ProfileFieldRegistry}).
     * Недоверенный ввод: неизвестный ключ — отказ, а не «тихо сохранить непонятно что».
     */
    private LinkedHashMap<String, String> validateSettings(Map<String, String> raw) {
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        if (raw.size() > ProfileFieldCatalog.all().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Слишком много полей в профиле");
        }
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().trim();
            ProfileFieldSpec field = ProfileFieldCatalog.find(key).orElse(null);
            if (field == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестное поле профиля: " + key);
            }
            String value = entry.getValue();
            if (value == null || value.isBlank()) {
                continue; // пусто = «поле не задано»: переопределение не создаётся
            }
            String problem = ProfileFieldCatalog.validate(field.key(), value);
            if (problem != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
            }
            result.put(field.key(), ProfileFieldCatalog.normalize(field.key(), value));
        }
        return result;
    }

    /**
     * Полная замена значений профиля: bulk delete + insert.
     * Иначе Hibernate может поставить INSERT раньше DELETE и нарушить уникальность
     * {@code (profile_id, field_key)}.
     */
    private void applySettings(String profileId, LinkedHashMap<String, String> settings) {
        settingRepository.deleteAllByProfileId(profileId);
        if (settings.isEmpty()) {
            return;
        }
        List<DeviceProfileSetting> rows = new ArrayList<>();
        settings.forEach((key, value) -> rows.add(new DeviceProfileSetting(profileId, key, value)));
        settingRepository.saveAll(rows);
    }

    /** Значения нескольких профилей одним запросом: {@code profileId → (field_key → value)}. */
    private Map<String, Map<String, String>> settingsByProfile(List<String> profileIds) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (profileIds == null || profileIds.isEmpty()) {
            return result;
        }
        for (DeviceProfileSetting setting : settingRepository.findByProfileIdIn(profileIds)) {
            if (setting.getFieldKey() == null || setting.getValue() == null) {
                continue;
            }
            result.computeIfAbsent(setting.getProfileId(), key -> new LinkedHashMap<>())
                    .put(setting.getFieldKey(), setting.getValue());
        }
        return result;
    }

    private DeviceProfile requireProfile(String id) {
        return profileRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Профиль не найден"));
    }

    /**
     * Опасные поля профиля допустимы только с ролью ADMIN и явным подтверждением
     * (`confirmDangerous`), которое проверяет контроллер. Без подтверждения — {@code 403}:
     * поле, меняющее контур или вызывающее стирание данных, не должно ставиться «мимоходом».
     */
    private void requireDangerousAllowed(Map<String, String> settings, boolean allowDangerous) {
        if (allowDangerous || !ProfileFieldCatalog.containsDangerous(settings.keySet())) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Опасные поля профиля (смена сервера, VPN, ограничения устройства, TOTP, "
                + "стирание данных) требуют прав администратора и явного подтверждения");
    }

    /** Профиль с опасными полями не должен быть назначен на группу (проверка при правке). */
    private void requireNoGroupAssignments(String profileId) {
        if (assignmentRepository.countByProfileIdAndScope(profileId, Scope.GROUP) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Профиль с опасными полями назначен на группу: сначала снимите групповые "
                    + "назначения — опасные поля допустимы только для отдельного устройства");
        }
    }

    /**
     * Проверка цели назначения (недоверенный ввод): устройство или узел дерева обязаны существовать.
     *
     * @return человекочитаемое имя цели (для журнала и сообщений)
     */
    private String validateTarget(Scope scope, String targetId) {
        if (scope == null || targetId == null || targetId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Не указана цель назначения профиля");
        }
        if (scope == Scope.DEVICE) {
            Device device = deviceRepository.findByDeviceId(targetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));
            return device.getName() != null ? device.getName() : device.getDeviceId();
        }
        Group group = groupRepository.findById(targetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));
        return group.getName() != null ? group.getName() : group.getId();
    }

    /** Строки «профили цели» для панели: имя, включённость, число переопределений, имя цели. */
    private List<ProfileAssignmentDto> toAssignmentDtos(List<DeviceProfileAssignment> assignments) {
        if (assignments == null || assignments.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> profileIds = assignments.stream()
                .map(DeviceProfileAssignment::getProfileId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, DeviceProfile> profiles = new HashMap<>();
        for (DeviceProfile profile : profileRepository.findByIdIn(profileIds)) {
            profiles.put(profile.getId(), profile);
        }
        Map<String, Map<String, String>> settings = settingsByProfile(profileIds);
        Map<String, String> groupNames = groupNamesById();

        List<ProfileAssignmentDto> result = new ArrayList<>();
        for (DeviceProfileAssignment assignment : assignments) {
            DeviceProfile profile = profiles.get(assignment.getProfileId());
            ProfileAssignmentDto dto = new ProfileAssignmentDto();
            dto.setProfileId(assignment.getProfileId());
            dto.setProfileName(profile == null ? null : profile.getName());
            dto.setEnabled(profile == null ? null : profile.getEnabled());
            dto.setScope(assignment.getScope() == null ? null : assignment.getScope().name());
            dto.setTargetId(assignment.getTargetId());
            dto.setTargetName(assignment.getScope() == Scope.GROUP
                    ? groupNames.get(assignment.getTargetId())
                    : deviceRepository.findByDeviceId(assignment.getTargetId())
                            .map(Device::getName)
                            .orElse(assignment.getTargetId()));
            dto.setPriority(assignment.getPriority());
            dto.setSettingsCount(settings.getOrDefault(assignment.getProfileId(), Map.of()).size());
            result.add(dto);
        }
        return result;
    }

    /** Индекс «id узла → имя» (человекочитаемые цели в UI и журнале). */
    private Map<String, String> groupNamesById() {
        Map<String, String> names = new HashMap<>();
        for (Group group : groupRepository.findAll()) {
            names.put(group.getId(), group.getName() != null ? group.getName() : group.getId());
        }
        return names;
    }

    /** Профиль панели: настройки + счётчики назначений (сколько узлов и устройств используют). */
    private DeviceProfileDto toDto(DeviceProfile profile) {
        DeviceProfileDto dto = new DeviceProfileDto();
        dto.setId(profile.getId());
        dto.setName(profile.getName());
        dto.setDescription(profile.getDescription());
        dto.setEnabled(profile.getEnabled());
        dto.setCreatedBy(profile.getCreatedBy());
        dto.setCreatedAt(profile.getCreatedAt());
        dto.setUpdatedAt(profile.getUpdatedAt());
        dto.setSettings(settingsByProfile(List.of(profile.getId()))
                .getOrDefault(profile.getId(), new LinkedHashMap<>()));
        dto.setGroupCount(assignmentRepository.countByProfileIdAndScope(profile.getId(), Scope.GROUP));
        dto.setDeviceCount(assignmentRepository.countByProfileIdAndScope(profile.getId(), Scope.DEVICE));
        // Коллекции — часть профиля: форма редактирования иначе не знала бы о них и затёрла бы
        // их при сохранении (полная замена набора).
        List<ProfileCollectionItemDto> collections = collectionService.items(profile.getId());
        dto.setCollections(collections);
        dto.setCollectionCount(collections.size());
        // Опасные поля (и опасные виды коллекций вроде APN) — повод запретить назначение на группу.
        dto.setDangerous(ProfileFieldCatalog.containsDangerous(dto.getSettings().keySet())
                || collections.stream().anyMatch(item -> "APN".equals(item.getKind())));
        return dto;
    }

    /** Уникальные непустые id с сохранением порядка (порядок списка = порядок применения). */
    private static List<String> distinct(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String id : ids) {
            if (id != null && !id.isBlank()) {
                seen.add(id.trim());
            }
        }
        return new ArrayList<>(seen);
    }

    /** Глубина узла в пути устройства (корень = 1); неизвестный узел — 1. */
    private static int depthOf(String groupId, List<String> pathIds) {
        int index = pathIds.indexOf(groupId);
        return index < 0 ? 1 : index + 1;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }







}
