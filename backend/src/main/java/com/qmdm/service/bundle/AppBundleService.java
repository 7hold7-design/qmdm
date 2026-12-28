package com.qmdm.service.bundle;

import com.qmdm.dto.bundle.AppBundleDto;
import com.qmdm.dto.bundle.AppBundleFromConfigurationRequest;
import com.qmdm.dto.bundle.AppBundleItemDto;
import com.qmdm.dto.bundle.AppBundleItemRequest;
import com.qmdm.dto.bundle.AppBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleResult;
import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.model.AppBundle;
import com.qmdm.model.AppBundleItem;
import com.qmdm.model.Application;
import com.qmdm.model.ApplicationVersion;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
import com.qmdm.model.Device;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.AppBundleRepository;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Пакеты приложений (Application Bundles).
 *
 * <p><b>Что это.</b> Пакет — именованный набор приложений каталога, применяемый к конфигурациям
 * одним действием. Применение разворачивает состав в строки {@link ConfigurationApplication},
 * то есть контур устройства ({@code /rest/**}) не меняется: клиент получает приложения как раньше.
 *
 * <p><b>Права.</b> Мутации требуют {@code device:write}; удаление — {@code device:delete}
 * (см. {@code SecurityConfig} и {@code AppBundleController}). Значения из тела считаются
 * недоверенными: приложения обязаны существовать в каталоге, версия — принадлежать приложению.
 *
 * <p><b>Доставка.</b> Как при обычном сохранении конфигурации: {@code updatedAt} затронутых
 * конфигураций обновляется в текущей транзакции, push {@code configUpdated} их устройствам —
 * после коммита (ADR-007). Без этого панель и устройства не видят правку без F5/пересинхронизации.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AppBundleService {

    private final AppBundleRepository bundleRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationVersionRepository applicationVersionRepository;
    private final ConfigurationRepository configurationRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final DeviceRepository deviceRepository;
    private final MqttPublisher mqttPublisher;

    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_DESCRIPTION_LENGTH = 1000;
    private static final int MAX_ICON_TEXT_LENGTH = 255;
    private static final int MAX_ICON_URL_LENGTH = 1024;

    // ==================== Чтение ====================

    @Transactional(readOnly = true)
    public List<AppBundleDto> list(String search) {
        return bundleRepository.search(normalizeSearch(search)).stream()
                .map(b -> toDto(b, false))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AppBundleDto get(String id) {
        return toDto(requireBundle(id), true);
    }

    // ==================== Мутации ====================

    @Transactional
    public AppBundleDto create(AppBundleRequest request) {
        String name = sanitizeName(request.getName());
        bundleRepository.findByNameIgnoreCase(name).ifPresent(existing -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Пакет с таким именем уже существует: " + existing.getName());
        });

        AppBundle bundle = new AppBundle();
        bundle.setId(UUID.randomUUID().toString());
        bundle.setName(name);
        bundle.setDescription(sanitizeDescription(request.getDescription()));
        bundle.setCreatedBy(currentUsername());

        List<AppBundleItem> items = buildItems(bundle, request.getItems());
        bundle.getItems().addAll(items);
        bundle = bundleRepository.save(bundle);
        log.info("App bundle created: id={} name={} items={}", bundle.getId(), bundle.getName(), items.size());
        return toDto(bundle, true);
    }

    @Transactional
    public AppBundleDto update(String id, AppBundleRequest request) {
        AppBundle bundle = requireBundle(id);
        String name = sanitizeName(request.getName());
        bundleRepository.findByNameIgnoreCase(name).ifPresent(existing -> {
            if (!existing.getId().equals(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Пакет с таким именем уже существует: " + existing.getName());
            }
        });

        bundle.setName(name);
        bundle.setDescription(sanitizeDescription(request.getDescription()));

        // Полная замена состава: orphanRemoval уберёт выпавшие элементы.
        //
        // ВАЖНО (дефект 2026-12-27): clear() + addAll() в одной транзакции даёт
        // DataIntegrityViolationException на уникальном индексе ux_app_bundle_items_app
        // (bundle_id, application_id). Причина: при flush Hibernate мог выполнять INSERT
        // новых строк РАНЬШЕ DELETE старых, а строки с тем же (bundle_id, application_id)
        // ещё существуют → дубликат ключа (400 на сохранении правки пакета).
        // Поэтому после clear() принудительно сбрасываем изменения (flush): DELETE уходят
        // в БД ДО вставки новых элементов. Только затем добавляем новый состав.
        bundle.getItems().clear();
        bundleRepository.flush();
        bundle.getItems().addAll(buildItems(bundle, request.getItems()));
        bundle = bundleRepository.save(bundle);
        log.info("App bundle updated: id={} name={} items={}", id, name, bundle.getItems().size());
        return toDto(bundle, true);
    }

    @Transactional
    public void delete(String id) {
        AppBundle bundle = requireBundle(id);
        bundleRepository.delete(bundle);
        log.info("App bundle deleted: id={} name={}", id, bundle.getName());
    }

    /**
     * Создаёт пакет из текущего состава приложений конфигурации. Настройки переносятся
     * один-в-один (версия, ярлык, скрытие), поэтому пакет можно сразу применить к другой
     * конфигурации как есть.
     */
    @Transactional
    public AppBundleDto createFromConfiguration(String configurationId,
                                                AppBundleFromConfigurationRequest request) {
        Configuration config = configurationRepository.findById(configurationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Конфигурация не найдена: " + configurationId));

        String name = sanitizeName(request.getName());
        bundleRepository.findByNameIgnoreCase(name).ifPresent(existing -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Пакет с таким именем уже существует: " + existing.getName());
        });

        AppBundle bundle = new AppBundle();
        bundle.setId(UUID.randomUUID().toString());
        bundle.setName(name);
        bundle.setDescription(sanitizeDescription(request.getDescription()));
        bundle.setCreatedBy(currentUsername());

        List<ConfigurationApplication> existing =
                configurationApplicationRepository.findByConfigurationId(configurationId);
        int order = 0;
        for (ConfigurationApplication ca : existing) {
            AppBundleItem item = new AppBundleItem();
            item.setBundle(bundle);
            item.setApplication(ca.getApplication());
            item.setVersion(ca.getApplicationVersion());
            item.setRemove(ca.getRemove() != null ? ca.getRemove() : false);
            item.setShowIcon(ca.getShowIcon() != null ? ca.getShowIcon() : true);
            item.setSortOrder(ca.getSortOrder() != null ? ca.getSortOrder() : order);
            item.setKeycode(ca.getKeycode() != null ? ca.getKeycode() : 0);
            item.setBottom(ca.getBottom() != null ? ca.getBottom() : false);
            item.setLongtap(ca.getLongtap() != null ? ca.getLongtap() : false);
            item.setHidden(ca.getHidden() != null ? ca.getHidden() : false);
            item.setIconText(ca.getIconText());
            item.setIconUrl(ca.getIconUrl());
            bundle.getItems().add(item);
            order++;
        }

        bundle = bundleRepository.save(bundle);
        log.info("App bundle created from configuration {}: id={} name={} items={}",
                configurationId, bundle.getId(), bundle.getName(), bundle.getItems().size());
        return toDto(bundle, true);
    }

    /**
     * Применяет пакет к конфигурациям.
     *
     * <p>{@code ADD} — элементы пакета добавляются/переопределяются по {@code applicationId},
     * прочие приложения конфигурации не трогаются. {@code REPLACE} — текущий состав
     * конфигурации полностью заменяется составом пакета.
     *
     * <p>Записи выполняются в текущей транзакции; push {@code configUpdated} — после коммита.
     */
    @Transactional
    public ApplyBundleResult apply(String bundleId, ApplyBundleRequest request) {
        AppBundle bundle = requireBundle(bundleId);
        if (bundle.getItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Пакет пуст: добавлять к конфигурации нечего");
        }

        String strategy = request.getStrategy() == null ? "ADD" : request.getStrategy();
        boolean replace = "REPLACE".equals(strategy);

        ApplyBundleResult result = new ApplyBundleResult();
        result.setBundleId(bundleId);
        result.setBundleName(bundle.getName());
        result.setStrategy(strategy);

        // Дубликаты конфигураций в запросе не должны приводить к двойной работе.
        Set<String> configIds = new LinkedHashSet<>(request.getConfigurationIds());
        Set<String> touched = new LinkedHashSet<>();

        for (String configId : configIds) {
            Configuration config = configurationRepository.findById(configId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Конфигурация не найдена: " + configId));
            touched.add(configId);
            result.getConfigurationNames().add(config.getName());

            List<ConfigurationApplication> existing =
                    configurationApplicationRepository.findByConfigurationId(configId);
            Map<String, ConfigurationApplication> byApp = existing.stream()
                    .collect(Collectors.toMap(ca -> ca.getApplication().getId(), ca -> ca,
                            (a, b) -> a, LinkedHashMap::new));

            if (replace) {
                // Удаляем все строки конфигурации, затем записываем состав пакета заново:
                // так гарантируется, что «лишние» приложения не останутся.
                if (!existing.isEmpty()) {
                    configurationApplicationRepository.deleteAll(existing);
                    result.setRemoved(result.getRemoved() + existing.size());
                }
                byApp.clear();
            }

            for (AppBundleItem item : bundle.getItems()) {
                String appId = item.getApplication().getId();
                ConfigurationApplication ca = byApp.remove(appId);
                if (ca == null) {
                    ca = new ConfigurationApplication();
                    ca.setConfiguration(config);
                    ca.setApplication(item.getApplication());
                } else if (isIdentical(ca, item)) {
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }
                applyItem(ca, item);
                configurationApplicationRepository.save(ca);
                result.setAdded(result.getAdded() + 1);
            }

            // В режиме ADD оставшиеся в byApp — прочие приложения конфигурации: их не трогаем.
            result.setConfigurations(result.getConfigurations() + 1);
        }

        applyConfigTouchAndNotify(touched);
        log.info("App bundle applied: id={} strategy={} configs={} added={} removed={} skipped={}",
                bundleId, strategy, result.getConfigurations(), result.getAdded(),
                result.getRemoved(), result.getSkipped());
        return result;
    }

    // ==================== Вспомогательное ====================

    /** Переносятся ли настройки элемента пакета в строку конфигурации один-в-один. */
    private boolean isIdentical(ConfigurationApplication ca, AppBundleItem item) {
        Long currentVersionId = ca.getApplicationVersion() != null
                ? ca.getApplicationVersion().getId() : null;
        Long itemVersionId = item.getVersion() != null ? item.getVersion().getId() : null;
        return normalize(ca.getRemove()).equals(normalize(item.getRemove()))
                && normalize(ca.getShowIcon()).equals(normalize(item.getShowIcon()))
                && normalize(ca.getHidden()).equals(normalize(item.getHidden()))
                && eq(currentVersionId, itemVersionId)
                && eq(ca.getKeycode(), item.getKeycode())
                && eq(ca.getBottom(), item.getBottom())
                && eq(ca.getLongtap(), item.getLongtap())
                && eqText(ca.getIconText(), item.getIconText())
                && eqText(ca.getIconUrl(), item.getIconUrl());
    }

    private void applyItem(ConfigurationApplication ca, AppBundleItem item) {
        ca.setRemove(item.getRemove() != null ? item.getRemove() : false);
        ca.setShowIcon(item.getShowIcon() != null ? item.getShowIcon() : true);
        ca.setHidden(item.getHidden() != null ? item.getHidden() : false);
        ca.setSortOrder(item.getSortOrder() != null ? item.getSortOrder() : 0);
        ca.setKeycode(item.getKeycode() != null ? item.getKeycode() : 0);
        ca.setBottom(item.getBottom() != null ? item.getBottom() : false);
        ca.setLongtap(item.getLongtap() != null ? item.getLongtap() : false);
        ca.setIconText(item.getIconText());
        ca.setIconUrl(item.getIconUrl());
        ca.setApplicationVersion(item.getVersion());
    }

    private List<AppBundleItem> buildItems(AppBundle bundle, List<AppBundleItemRequest> requests) {
        List<AppBundleItemRequest> raw = requests == null ? List.of() : requests;
        if (raw.size() > AppBundleRequest.MAX_ITEMS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Слишком много приложений в пакете (максимум " + AppBundleRequest.MAX_ITEMS + ")");
        }
        List<AppBundleItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int order = 0;
        for (AppBundleItemRequest req : raw) {
            String appId = sanitizeId(req.getApplicationId());
            if (!seen.add(appId)) {
                // Одно приложение входит в пакет не более одного раза — дубликат пропускаем.
                continue;
            }
            Application app = applicationRepository.findById(appId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Приложение не найдено: " + appId));

            AppBundleItem item = new AppBundleItem();
            item.setBundle(bundle);
            item.setApplication(app);
            item.setRemove(req.getRemove() != null ? req.getRemove() : false);
            item.setShowIcon(req.getShowIcon() != null ? req.getShowIcon() : true);
            item.setSortOrder(req.getSortOrder() != null ? req.getSortOrder() : order);
            item.setKeycode(req.getKeycode() != null ? req.getKeycode() : 0);
            item.setBottom(req.getBottom() != null ? req.getBottom() : false);
            item.setLongtap(req.getLongtap() != null ? req.getLongtap() : false);
            item.setHidden(req.getHidden() != null ? req.getHidden() : false);
            item.setIconText(truncate(req.getIconText(), MAX_ICON_TEXT_LENGTH));
            item.setIconUrl(truncate(req.getIconUrl(), MAX_ICON_URL_LENGTH));

            if (req.getVersionId() != null) {
                ApplicationVersion version = applicationVersionRepository
                        .findByIdAndApplicationId(req.getVersionId(), appId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Версия " + req.getVersionId() + " не найдена для приложения " + appId));
                item.setVersion(version);
            } else {
                item.setVersion(null); // авто
            }
            items.add(item);
            order++;
        }
        return items;
    }

    private AppBundle requireBundle(String id) {
        return bundleRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Пакет не найден: " + id));
    }

    private void applyConfigTouchAndNotify(Set<String> configIds) {
        if (configIds.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (String configId : configIds) {
            configurationRepository.findById(configId).ifPresent(config -> {
                config.setUpdatedAt(now);
                configurationRepository.save(config);
            });
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifyDevicesAboutConfigUpdate(configIds);
                }
            });
        } else {
            notifyDevicesAboutConfigUpdate(configIds);
        }
        log.info("App bundle apply touched {} config(s): updatedAt touched, push queued", configIds.size());
    }

    private void notifyDevicesAboutConfigUpdate(Set<String> configIds) {
        PushMessage push = new PushMessage();
        push.setMessageType("configUpdated");
        push.setPayload(null);
        for (String configId : configIds) {
            List<Device> devices = deviceRepository.findByConfigurationId(configId);
            int sent = 0, failed = 0;
            for (Device d : devices) {
                if (mqttPublisher.publishPushMessage(d.getDeviceId(), push)) sent++;
                else failed++;
            }
            log.info("configUpdated push sent to {}/{} device(s) for config {} (failed: {})",
                    sent, devices.size(), configId, failed);
        }
    }

    private AppBundleDto toDto(AppBundle bundle, boolean withItems) {
        AppBundleDto dto = new AppBundleDto();
        dto.setId(bundle.getId());
        dto.setName(bundle.getName());
        dto.setDescription(bundle.getDescription());
        dto.setCreatedBy(bundle.getCreatedBy());
        dto.setCreatedAt(bundle.getCreatedAt());
        dto.setUpdatedAt(bundle.getUpdatedAt());
        dto.setItemCount(bundle.getItems() != null ? bundle.getItems().size() : 0);
        if (withItems && bundle.getItems() != null) {
            dto.setItems(bundle.getItems().stream()
                    .sorted((a, b) -> Integer.compare(
                            a.getSortOrder() != null ? a.getSortOrder() : 0,
                            b.getSortOrder() != null ? b.getSortOrder() : 0))
                    .map(this::toItemDto)
                    .collect(Collectors.toList()));
        }
        return dto;
    }

    private AppBundleItemDto toItemDto(AppBundleItem item) {
        AppBundleItemDto dto = new AppBundleItemDto();
        Application app = item.getApplication();
        dto.setApplicationId(app.getId());
        dto.setPackageName(app.getPkg());
        dto.setAppName(app.getName());
        ApplicationVersion version = item.getVersion();
        dto.setVersionId(version != null ? version.getId() : null);
        dto.setVersionLabel(version != null ? version.getVersion() : null);
        dto.setRemove(item.getRemove());
        dto.setShowIcon(item.getShowIcon());
        dto.setSortOrder(item.getSortOrder());
        dto.setKeycode(item.getKeycode());
        dto.setBottom(item.getBottom());
        dto.setLongtap(item.getLongtap());
        dto.setHidden(item.getHidden());
        dto.setIconText(item.getIconText());
        dto.setIconUrl(item.getIconUrl());
        return dto;
    }

    // ==================== Санитизация (недоверенный ввод) ====================

    private static String sanitizeName(String value) {
        String cleaned = cleanText(value);
        cleaned = cleaned == null ? "" : cleaned.trim();
        if (cleaned.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Имя пакета не может быть пустым");
        }
        return truncate(cleaned, MAX_NAME_LENGTH);
    }

    private static String sanitizeDescription(String value) {
        return truncate(cleanText(value), MAX_DESCRIPTION_LENGTH);
    }

    private static String sanitizeId(String value) {
        String cleaned = cleanText(value);
        cleaned = cleaned == null ? "" : cleaned.trim();
        if (cleaned.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Не указано приложение в пакете");
        }
        return cleaned;
    }

    private static String normalizeSearch(String value) {
        String cleaned = cleanText(value);
        return cleaned == null ? "" : cleaned.trim();
    }

    /** Удаляет управляющие символы (в т.ч. перевод строки) — защита от порчи вывода в UI. */
    private static String cleanText(String value) {
        if (value == null) return null;
        return value.replaceAll("[\\p{Cntrl}]", "");
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static Boolean normalize(Boolean value) {
        return value != null ? value : Boolean.FALSE;
    }

    private static boolean eq(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    private static boolean eqText(String a, String b) {
        String na = a == null ? "" : a;
        String nb = b == null ? "" : b;
        return na.equals(nb);
    }

    private static String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        return null;
    }
}
