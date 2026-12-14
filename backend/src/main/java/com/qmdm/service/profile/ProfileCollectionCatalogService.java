package com.qmdm.service.profile;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.profile.ProfileCollectionCatalogItemDto;
import com.qmdm.mapper.ActionMapper;
import com.qmdm.mapper.ApnSettingsMapper;
import com.qmdm.mapper.ApplicationSettingMapper;
import com.qmdm.mapper.RemoteFileMapper;
import com.qmdm.model.Configuration;
import com.qmdm.repository.ConfigurationActionRepository;
import com.qmdm.repository.ConfigurationApnRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationApplicationSettingRepository;
import com.qmdm.repository.ConfigurationFileRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.service.DeviceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Кандидаты для редактора коллекций профиля (PC3): элементы <b>уже существующей конфигурации</b>
 * в том виде, в каком они уходят устройству.
 *
 * <p><b>Почему так, а не «свои формы» в профиле.</b> Загрузка APK, каталог приложений, файлы и
 * точки доступа уже реализованы в своих разделах панели. Дублировать их в редакторе профиля
 * означало бы второй путь заведения данных — с расхождением версий, контрольных сумм и прав.
 * Профиль выбирает из готового (тот же приём, что «импорт приложений из инвентаря», §4.8c).
 *
 * <p>Приложения строятся <b>тем же</b> методом, что и конфигурация устройства
 * ({@code DeviceService.buildApplicationsForConfig}): профиль, добавленный «по имени», установил бы
 * APK без url и контрольной суммы.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProfileCollectionCatalogService {

    private final ConfigurationRepository configurationRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationFileRepository configurationFileRepository;
    private final ConfigurationActionRepository configurationActionRepository;
    private final ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    private final ConfigurationApnRepository configurationApnRepository;
    private final DeviceService deviceService;
    private final ObjectMapper objectMapper;

    /** Элементы конфигурации, доступные для выбора в профиль. */
    @Transactional(readOnly = true)
    public List<ProfileCollectionCatalogItemDto> catalog(String configurationId, String kindRaw) {
        ProfileCollectionRegistry.Kind kind = ProfileCollectionRegistry.find(kindRaw)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Неизвестный вид коллекции: " + kindRaw));
        Configuration config = configurationRepository.findById(configurationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Конфигурация не найдена"));

        List<Object> items = switch (kind) {
            case APPLICATIONS -> new ArrayList<>(deviceService.buildApplicationsForConfig(
                    configurationApplicationRepository.findByConfigurationId(config.getId()), null));
            case FILES -> configurationFileRepository.findByConfigurationId(config.getId()).stream()
                    .map(RemoteFileMapper.INSTANCE::toDto).map(Object.class::cast).toList();
            case ACTIONS -> configurationActionRepository.findByConfigurationId(config.getId()).stream()
                    .map(ActionMapper.INSTANCE::toDto).map(Object.class::cast).toList();
            case APPLICATION_SETTINGS -> configurationApplicationSettingRepository
                    .findByConfigurationId(config.getId()).stream()
                    .map(ApplicationSettingMapper.INSTANCE::toDto).map(Object.class::cast).toList();
            case APN -> configurationApnRepository.findByConfigurationId(config.getId()).stream()
                    .map(ApnSettingsMapper.INSTANCE::toDto).map(Object.class::cast).toList();
        };

        List<ProfileCollectionCatalogItemDto> result = new ArrayList<>();
        for (Object item : items) {
            Map<String, Object> payload = toPayload(item);
            String key = ProfileCollectionRegistry.itemKey(kind, payload);
            if (payload == null || key == null) {
                continue;
            }
            ProfileCollectionCatalogItemDto dto = new ProfileCollectionCatalogItemDto();
            dto.setKind(kind.name());
            dto.setItemKey(key);
            dto.setLabel(label(kind, payload));
            dto.setPayload(payload);
            result.add(dto);
        }
        return result;
    }

    /** Понятное название строки выбора: администратор выбирает «Сканер», путь, а не JSON. */
    static String label(ProfileCollectionRegistry.Kind kind, Map<String, Object> payload) {
        String name = ProfileCollectionRegistry.text(payload, "name");
        String pkg = ProfileCollectionRegistry.text(payload, "pkg");
        return switch (kind) {
            case APPLICATIONS -> (name != null ? name : pkg) + " (" + pkg + ")";
            case FILES -> ProfileCollectionRegistry.text(payload, "path");
            case APN -> ProfileCollectionRegistry.text(payload, "entryName");
            case ACTIONS -> {
                String action = ProfileCollectionRegistry.text(payload, "action");
                String actionPkg = ProfileCollectionRegistry.text(payload, "packageId");
                yield actionPkg == null ? action : action + " · " + actionPkg;
            }
            case APPLICATION_SETTINGS -> ProfileCollectionRegistry.text(payload, "packageId")
                    + "." + ProfileCollectionRegistry.text(payload, "name");
        };
    }

    private Map<String, Object> toPayload(Object value) {
        try {
            return objectMapper.convertValue(value, new TypeReference<Map<String, Object>>() {
            });
        } catch (IllegalArgumentException e) {
            log.warn("Catalog item could not be serialized: {}", e.getMessage());
            return null;
        }
    }
}
