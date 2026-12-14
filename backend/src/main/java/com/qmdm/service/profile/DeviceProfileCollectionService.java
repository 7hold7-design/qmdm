package com.qmdm.service.profile;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.hmdm.Action;
import com.qmdm.dto.hmdm.ApnSettings;
import com.qmdm.dto.hmdm.Application;
import com.qmdm.dto.hmdm.ApplicationSetting;
import com.qmdm.dto.hmdm.RemoteFile;
import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.dto.profile.ProfileCollectionItemDto;
import com.qmdm.model.DeviceProfileCollection;
import com.qmdm.repository.DeviceProfileCollectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Коллекции профиля (Phase 3): хранение элементов, их проверка и <b>наложение на конфигурацию
 * устройства</b>.
 *
 * <p><b>Что здесь, а что — в {@code DeviceProfileService}.</b> Здесь только элементы (валидация,
 * замена набора, чтение) и применение результата к {@link ServerConfig}. Применимые профили
 * вычисляет {@code DeviceProfileService} (у него порядок, назначения и push), поэтому зависимости
 * идут в одну сторону и цикла нет.
 *
 * <p><b>Payload — JSON DTO конфигурации.</b> Элемент хранится и передаётся ровно в том виде, в
 * каком уходит устройству ({@code ServerConfig.Application}, {@code RemoteFile},
 * {@code ApnSettings}, {@code Action}, {@code ApplicationSetting}), поэтому слияние не требует
 * второй модели данных: тип восстанавливается Jackson'ом при наложении.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeviceProfileCollectionService {

    private final DeviceProfileCollectionRepository collectionRepository;
    private final ObjectMapper objectMapper;

    // ============================ Чтение ============================

    /** Элементы профиля для панели (в порядке отображения). */
    @Transactional(readOnly = true)
    public List<ProfileCollectionItemDto> items(String profileId) {
        List<DeviceProfileCollection> rows = collectionRepository
                .findByProfileIdOrderByPositionAscIdAsc(profileId);
        List<ProfileCollectionItemDto> result = new ArrayList<>();
        for (DeviceProfileCollection row : rows) {
            ProfileCollectionItemDto dto = new ProfileCollectionItemDto();
            dto.setKind(row.getKind());
            dto.setStrategy(row.getStrategy());
            dto.setItemKey(row.getItemKey());
            dto.setPayload(row.getPayload());
            dto.setPosition(row.getPosition());
            result.add(dto);
        }
        return result;
    }

    /** Коллекции нескольких профилей одним запросом (сборка конфигурации устройства). */
    @Transactional(readOnly = true)
    public Map<String, CollectionMergePolicy.ProfileCollections> byProfiles(List<String> profileIds,
                                                                            Map<String, String> profileNames) {
        Map<String, CollectionMergePolicy.ProfileCollections> result = new LinkedHashMap<>();
        if (profileIds == null || profileIds.isEmpty()) {
            return result;
        }
        Map<String, Map<String, List<CollectionMergePolicy.Item>>> byProfile = new LinkedHashMap<>();
        for (DeviceProfileCollection row : collectionRepository.findByProfileIdIn(profileIds)) {
            Map<String, List<CollectionMergePolicy.Item>> kinds =
                    byProfile.computeIfAbsent(row.getProfileId(), key -> new LinkedHashMap<>());
            List<CollectionMergePolicy.Item> items =
                    kinds.computeIfAbsent(row.getKind(), key -> new ArrayList<>());
            items.add(new CollectionMergePolicy.Item(row.getKind(), row.getStrategy(),
                    row.getItemKey(), row.getPayload()));
        }
        byProfile.forEach((profileId, kinds) -> result.put(profileId,
                new CollectionMergePolicy.ProfileCollections(profileId,
                        profileNames == null ? null : profileNames.get(profileId), kinds)));
        return result;
    }

    // ============================ Запись ============================

    /**
     * Полная замена коллекций профиля: панель присылает то состояние, которое администратор видит
     * на экране.
     *
     * @param allowDangerous разрешены ли опасные виды (APN несёт учётные данные точки доступа —
     *                       как и {@code apnOverrideEnabled}, это ADMIN + подтверждение)
     */
    @Transactional
    public List<ProfileCollectionItemDto> replace(String profileId, List<ProfileCollectionItemDto> items,
                                                  boolean allowDangerous) {
        if (items == null) {
            return items(profileId);
        }
        if (items.size() > ProfileCollectionRegistry.allKinds().size()
                * ProfileCollectionRegistry.MAX_ITEMS_PER_KIND) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Слишком много элементов коллекций");
        }

        List<DeviceProfileCollection> rows = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Map<String, Integer> counters = new LinkedHashMap<>();
        Map<String, Integer> perKind = new LinkedHashMap<>();

        for (ProfileCollectionItemDto item : items) {
            ProfileCollectionRegistry.Kind kind = ProfileCollectionRegistry.find(item.getKind())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Неизвестный вид коллекции: " + item.getKind()));
            ProfileCollectionRegistry.Strategy strategy =
                    ProfileCollectionRegistry.findStrategy(item.getStrategy())
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                    "Неизвестная стратегия коллекции: " + item.getStrategy()));

            if (ProfileCollectionRegistry.isDangerous(kind) && !allowDangerous) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Коллекция «" + kind.label() + "» содержит учётные данные точки доступа "
                        + "и требует прав администратора и явного подтверждения");
            }

            int count = perKind.merge(kind.name(), 1, Integer::sum);
            if (count > ProfileCollectionRegistry.MAX_ITEMS_PER_KIND) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Вид «" + kind.label() + "»: не более "
                        + ProfileCollectionRegistry.MAX_ITEMS_PER_KIND + " элементов");
            }

            Map<String, Object> payload = item.getPayload();
            String key;
            if (strategy == ProfileCollectionRegistry.Strategy.EXCLUDE) {
                key = item.getItemKey() != null && !item.getItemKey().isBlank()
                        ? item.getItemKey().trim()
                        : ProfileCollectionRegistry.itemKey(kind, payload);
                if (key == null || key.isBlank()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Исключение «" + kind.label() + "»: не указан элемент (ключ)");
                }
            } else {
                String problem = ProfileCollectionRegistry.validatePayload(kind, payload);
                if (problem != null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
                }
                key = ProfileCollectionRegistry.itemKey(kind, payload);
            }

            if (!seen.add(kind.name() + "|" + key)) {
                continue;   // дубликат по ключу в одном виде — не плодим строки
            }
            int position = counters.merge(kind.name(), 0, (old, one) -> old + 1);
            rows.add(new DeviceProfileCollection(profileId, kind.name(), strategy.name(), key,
                    normalizePayload(payload), position));
        }

        collectionRepository.deleteAllByProfileId(profileId);
        if (!rows.isEmpty()) {
            collectionRepository.saveAll(rows);
        }
        log.info("Device profile {}: collections replaced (items={}, byKind={})",
                profileId, rows.size(), perKind);
        return items(profileId);
    }

    // ============================ Наложение на конфигурацию ============================

    /**
     * Наложение коллекций применимых профилей на уже собранную конфигурацию устройства.
     *
     * <p>Порядок: база (списки конфигурации) → профили от сильнейшего к слабейшему. Стратегию
     * задаёт сам профиль ({@link CollectionMergePolicy}), поэтому «профиль компании добавил
     * приложение, профиль киоска исключил его» даёт исключение, а не спор двух наборов.
     *
     * @return описание применённого (вид, стратегия, число элементов, профиль) — для логов и UI
     */
    public List<CollectionMergePolicy.Applied> applyCollections(
            ServerConfig target, List<EffectiveSettingsResolver.Applicable> profiles) {
        if (target == null || profiles == null || profiles.isEmpty()) {
            return List.of();
        }
        List<String> profileIds = profiles.stream()
                .map(EffectiveSettingsResolver.Applicable::profileId)
                .distinct()
                .toList();
        Map<String, String> names = new LinkedHashMap<>();
        profiles.forEach(profile -> names.put(profile.profileId(), profile.profileName()));

        Map<String, CollectionMergePolicy.ProfileCollections> all = byProfiles(profileIds, names);
        List<CollectionMergePolicy.ProfileCollections> ordered = new ArrayList<>();
        for (EffectiveSettingsResolver.Applicable profile : EffectiveSettingsResolver.ordered(profiles)) {
            CollectionMergePolicy.ProfileCollections collections = all.get(profile.profileId());
            if (collections != null && collections.itemsByKind() != null
                    && !collections.itemsByKind().isEmpty()) {
                ordered.add(collections);
            }
        }
        if (ordered.isEmpty()) {
            return List.of();
        }

        List<CollectionMergePolicy.Applied> applied = CollectionMergePolicy.describe(ordered);
        writeBack(target, CollectionMergePolicy.merge(baseOf(target), ordered));
        log.debug("Applied {} profile collection(s) to device configuration", applied.size());
        return applied;
    }

    /** Текущие списки конфигурации устройства в виде {@code kind → (ключ → payload)}. */
    private Map<String, LinkedHashMap<String, Map<String, Object>>> baseOf(ServerConfig target) {
        Map<String, LinkedHashMap<String, Map<String, Object>>> base = new LinkedHashMap<>();
        base.put(ProfileCollectionRegistry.Kind.APPLICATIONS.name(),
                toMap(target.getApplications(), ProfileCollectionRegistry.Kind.APPLICATIONS));
        base.put(ProfileCollectionRegistry.Kind.FILES.name(),
                toMap(target.getFiles(), ProfileCollectionRegistry.Kind.FILES));
        base.put(ProfileCollectionRegistry.Kind.APN.name(),
                toMap(target.getApnSettings(), ProfileCollectionRegistry.Kind.APN));
        base.put(ProfileCollectionRegistry.Kind.ACTIONS.name(),
                toMap(target.getActions(), ProfileCollectionRegistry.Kind.ACTIONS));
        base.put(ProfileCollectionRegistry.Kind.APPLICATION_SETTINGS.name(),
                toMap(target.getApplicationSettings(),
                        ProfileCollectionRegistry.Kind.APPLICATION_SETTINGS));
        return base;
    }

    /** Запись итоговых списков обратно в конфигурацию устройства (типы восстанавливает Jackson). */
    private void writeBack(ServerConfig target,
                           Map<String, LinkedHashMap<String, Map<String, Object>>> merged) {
        target.setApplications(convert(merged.get(ProfileCollectionRegistry.Kind.APPLICATIONS.name()),
                Application.class, target.getApplications()));
        target.setFiles(convert(merged.get(ProfileCollectionRegistry.Kind.FILES.name()),
                RemoteFile.class, target.getFiles()));
        target.setApnSettings(convert(merged.get(ProfileCollectionRegistry.Kind.APN.name()),
                ApnSettings.class, target.getApnSettings()));
        target.setActions(convert(merged.get(ProfileCollectionRegistry.Kind.ACTIONS.name()),
                Action.class, target.getActions()));
        target.setApplicationSettings(
                convert(merged.get(ProfileCollectionRegistry.Kind.APPLICATION_SETTINGS.name()),
                        ApplicationSetting.class, target.getApplicationSettings()));
    }

    /** DTO → (ключ → payload). Элементы без ключа пропускаются: сопоставлять их не с чем. */
    private <T> LinkedHashMap<String, Map<String, Object>> toMap(List<T> items,
                                                                 ProfileCollectionRegistry.Kind kind) {
        LinkedHashMap<String, Map<String, Object>> result = new LinkedHashMap<>();
        if (items == null) {
            return result;
        }
        for (T item : items) {
            Map<String, Object> payload = toPayload(item);
            String key = ProfileCollectionRegistry.itemKey(kind, payload);
            if (payload != null && key != null) {
                result.put(key, payload);
            }
        }
        return result;
    }

    private <T> List<T> convert(LinkedHashMap<String, Map<String, Object>> items, Class<T> type,
                                List<T> previous) {
        if (items == null) {
            return previous == null ? new ArrayList<>() : previous;
        }
        List<T> result = new ArrayList<>();
        for (Map<String, Object> payload : items.values()) {
            try {
                result.add(objectMapper.convertValue(payload, type));
            } catch (IllegalArgumentException e) {
                // Битый payload возможен только при ручной правке БД: элемент пропускается, иначе
                // устройство получило бы конфигурацию, которую невозможно разобрать.
                log.warn("Profile collection item ignored (cannot read as {}): {}",
                        type.getSimpleName(), e.getMessage());
            }
        }
        return result;
    }

    /** DTO → payload (JSON-совместимая карта; null-поля сохраняются — контракт клиента не меняем). */
    private Map<String, Object> toPayload(Object value) {
        try {
            return objectMapper.convertValue(value, new TypeReference<Map<String, Object>>() {
            });
        } catch (IllegalArgumentException e) {
            log.warn("Profile collection item could not be serialized: {}", e.getMessage());
            return null;
        }
    }

    /** Нормализация payload перед записью: обрезка строк, отбрасывание {@code null}-значений. */
    private static Map<String, Object> normalizePayload(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        payload.forEach((key, value) -> {
            if (key == null || value == null) {
                return;
            }
            result.put(key, value instanceof String text ? text.trim() : value);
        });
        return result.isEmpty() ? null : result;
    }

    /** Удаление коллекций профиля (каскад в БД есть, но явный вызов не зависит от его настройки). */
    @Transactional
    public void deleteAll(String profileId) {
        collectionRepository.deleteAllByProfileId(profileId);
    }
}
