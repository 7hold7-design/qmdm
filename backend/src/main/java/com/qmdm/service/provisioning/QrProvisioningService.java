package com.qmdm.service.provisioning;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.hmdm.ApnSettings;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.repository.ApplicationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Сборка payload QR-кода развёртывания (Android Enterprise / DPC provisioning).
 *
 * <p><b>Зачем отдельный сервис.</b> Логика (пакет/URL/checksum/компонент DPC, флаги,
 * Wi-Fi, {@code PROVISIONING_ADMIN_EXTRAS_BUNDLE}) нужна <b>двум</b> целям: конкретному
 * устройству ({@code DeviceQrController}) и группе ({@code GroupController.qrPayload}).
 * Дублировать её значит развести контракт: правка одного места не доедет до второго, и
 * «QR группы» начнёт молча терять поля (дефект, который уже случался — сервер клал
 * {@code mdmServerUrl}, а клиент читает {@code kz.qurity.mdm.*}).
 *
 * <p><b>Контракт ключей — источник истины клиент.</b> Клиент ({@code AdminReceiver.updateSettings})
 * читает из {@code EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE}: {@code kz.qurity.mdm.BASE_URL},
 * {@code SECONDARY_BASE_URL}, {@code SERVER_PROJECT}, {@code DEVICE_ID} (опц.),
 * {@code GROUP} (путь группы), {@code CONFIG} (имя конфигурации).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QrProvisioningService {

    private final ApplicationRepository applicationRepository;
    private final ObjectMapper objectMapper;

    @Value("${qmdm.hmdm.server-url}")
    private String serverUrl;

    /** Пакет DPC-приложения (используется, если не задан mainApp в конфигурации). */
    @Value("${qmdm.hmdm.provisioning.dpc-package:kz.qurity.mdm.launcher}")
    private String dpcPackage;

    /** Admin-receiver DPC в плоской форме {@code package/class} (пусто → соберётся из пакета). */
    @Value("${qmdm.hmdm.provisioning.dpc-component:}")
    private String dpcComponent;

    /** Signature checksum APK DPC (base64url SHA-256 подписи). */
    @Value("${qmdm.hmdm.provisioning.signature-checksum:}")
    private String dpcSignatureChecksum;

    /** Явный URL APK DPC (пусто → берётся из приложения в БД). */
    @Value("${qmdm.hmdm.provisioning.apk-url:}")
    private String dpcApkUrlOverride;

    @Value("${qmdm.hmdm.provisioning.skip-encryption:false}")
    private boolean skipEncryption;

    @Value("${qmdm.hmdm.provisioning.leave-all-system-apps-enabled:true}")
    private boolean leaveAllSystemAppsEnabled;

    /** Включать Wi-Fi из профиля конфигурации в QR-код. */
    @Value("${qmdm.hmdm.provisioning.include-wifi:true}")
    private boolean includeWifi;

    /**
     * Отдельный контурный ключ для обфускации данных APN в QR ({@link ApnQrCipher}). Должен
     * совпадать с клиентским {@code BuildConfig.QR_APN_KEY} ({@code QMDM_QR_APN_KEY}). Пусто →
     * значение уходит открытым JSON (локальный стенд; поведение не ломаем).
     *
     * <p><b>Почему отдельный ключ, а не общий HMAC-секрет</b> (ADR-031 §2 п.6): QR-обфускация —
     * это <em>другая</em> подсистема, и связывать её с рельсом подписи не нужно. Ключ всё равно
     * лежит в APK (обфускация, не защита, {@code 04-security-mdm.md} §3b), но теперь это
     * отдельная сущность, а не «тот же секрет, что подпись».
     */
    @Value("${qmdm.security.qr-apn-key:}")
    private String qrApnKey;

    /** Базовый адрес сервера (панель показывает его в окне рядом с QR). */
    public String getServerUrl() {
        return serverUrl;
    }

    /**
     * Payload для конкретного устройства: содержит {@code DEVICE_ID}, чтобы устройство
     * прописало свой номер без ручного ввода и точно совпало с записью в БД.
     */
    public String buildDevicePayload(String deviceId, Configuration config) {
        return buildPayload(deviceId, null, null, config, Overrides.NONE).payload();
    }

    /**
     * Payload для группы без переопределений (совместимый вариант) — см. {@link #buildGroupQr}.
     */
    public String buildGroupPayload(String groupPath, String configurationName, Configuration config) {
        return buildGroupQr(groupPath, configurationName, config, Overrides.NONE).payload();
    }

    /**
     * Переопределения из «генератора QR-кода» панели. Пустое поле = «взять как настроено»
     * (настройки сервера / каталог «Приложения» / конфигурация).
     *
     * <p>Wi-Fi задаётся вручную, когда сети нет в конфигурации или развернуть нужно в другую сеть.
     * {@code wifiSecurity} принимает значения Android: {@code WPA} (WPA/WPA2/WPA3-PSK),
     * {@code WEP}, {@code EAP}, {@code NONE} (открытая сеть — пароль <b>не передаётся</b>).
     *
     * <p>{@code deviceIdUse} — чем устройство считает <b>свой</b> идентификатор
     * ({@code imei}/{@code serial}); применяется только к групповому QR (в QR устройства ID задан
     * явно). Пусто → {@code serial}.
     *
     * @param extras дополнительные записи {@code ADMIN_EXTRAS_BUNDLE}. Ключи, которыми управляет
     *               генератор ({@code BASE_URL}, {@code GROUP}, {@code CONFIG}, {@code DEVICE_ID},
     *               {@code SERVER_PROJECT}, {@code SECONDARY_BASE_URL}, {@code mdmServerUrl}),
     *               <b>игнорируются</b> с {@code WARN} — иначе свободный ввод молча ломал бы
     *               enrollment (устройство ушло бы на другой сервер)
     */
    public record Overrides(String apkUrl, String signatureChecksum,
                            String wifiSsid, String wifiPassword, String wifiSecurity,
                            String deviceIdUse, Map<String, String> extras,
                            List<ApnSettings> apns, String apnSource, Boolean allowDataRoaming) {

        /** Без переопределений: всё берётся из настроек сервера / каталога / конфигурации. */
        public static final Overrides NONE =
                new Overrides(null, null, null, null, null, null, null, null, null, null);
    }

    /** Payload для группы с переопределениями из «генератора QR-кода» панели. */
    public BuiltPayload buildGroupQr(String groupPath, String configurationName, Configuration config,
                                     Overrides overrides) {
        return buildPayload(null, groupPath, configurationName, config,
                overrides != null ? overrides : Overrides.NONE);
    }

    private BuiltPayload buildPayload(String deviceId, String groupPath, String configurationName,
                                      Configuration config, Overrides ov) {
        // 1. Пакет DPC: из профиля (mainApp) либо из настроек сервера
        String pkg = (config != null && config.getMainApp() != null && !config.getMainApp().isBlank())
                ? config.getMainApp().trim()
                : dpcPackage;

        // 2. URL APK DPC: ручное значение (генератор) → настройка сервера → приложение в БД
        String apkUrl = firstNonBlank(ov.apkUrl(), dpcApkUrlOverride, resolveApkUrl(pkg));

        // 3. Signature checksum: ручное значение (генератор) → приложение в БД → настройка сервера
        String signatureChecksum = firstNonBlank(ov.signatureChecksum(), resolveSignatureChecksum(pkg));

        // 4. Имя admin-receiver'а DPC (всегда плоская форма package/class)
        String componentName = resolveComponentName(config, pkg);

        Map<String, Object> payload = new LinkedHashMap<>();

        // ----- Wi-Fi: ручной ввод из генератора имеет приоритет над конфигурацией -----
        String wifiSsid = null;
        String wifiSecurity = null;
        if (includeWifi) {
            if (ov.wifiSsid() != null && !ov.wifiSsid().isBlank()) {
                wifiSsid = ov.wifiSsid().trim();
                wifiSecurity = normalizeWifiSecurity(ov.wifiSecurity());
                putWifi(payload, wifiSsid, wifiSecurity, ov.wifiPassword());
            } else if (config != null && config.getWifiSsid() != null && !config.getWifiSsid().isBlank()) {
                wifiSsid = config.getWifiSsid();
                wifiSecurity = normalizeWifiSecurity(config.getWifiSecurity());
                putWifi(payload, wifiSsid, wifiSecurity, config.getWifiPassword());
            }
        }

        return finishPayload(payload, pkg, apkUrl, signatureChecksum, componentName,
                deviceId, groupPath, configurationName, ov.extras(), wifiSsid, wifiSecurity,
                ov.deviceIdUse(), ov.apns(), ov.apnSource(), ov.allowDataRoaming());
    }

    /**
     * Кладёт Wi-Fi в provisioning-extras. При {@code security == NONE} пароль <b>не передаётся</b>:
     * у открытой сети его нет, а пустое значение мастер настройки считает ошибкой.
     */
    private void putWifi(Map<String, Object> payload, String ssid, String security, String password) {
        payload.put("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE", security);
        payload.put("android.app.extra.PROVISIONING_WIFI_SSID", ssid);
        if (password != null && !password.isBlank() && !"NONE".equals(security)) {
            payload.put("android.app.extra.PROVISIONING_WIFI_PASSWORD", password);
        }
    }

    /**
     * Собранный payload + фактически применённые значения (панель показывает их рядом с QR,
     * чтобы администратор видел, что именно ушло, а не догадывался).
     */
    public record BuiltPayload(String payload, String downloadLocation, String signatureChecksum,
                               String wifiSsid, String wifiSecurity, String deviceIdUse,
                               List<String> extraKeys, List<String> ignoredExtraKeys,
                               List<String> apnNames, String apnSource, Boolean allowDataRoaming) {
    }

    /** Отдельный mapper: {@code NON_NULL} — компактный JSON (ёмкость QR-кода конечна). */
    private static final ObjectMapper QR_APN_MAPPER =
            new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL);

    /** Первое непустое (после {@code trim}) значение; {@code null}, если все пусты. */
    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    /**
     * Дозаполняет payload: DPC-ссылка/компонент, флаги и {@code ADMIN_EXTRAS_BUNDLE}.
     * Отсутствие APK DPC — явная ошибка (409), а не «QR без приложения».
     */
    private BuiltPayload finishPayload(Map<String, Object> payload, String pkg, String apkUrl,
                                       String signatureChecksum, String componentName,
                                       String deviceId, String groupPath, String configurationName,
                                       Map<String, String> extras, String wifiSsid, String wifiSecurity,
                                       String deviceIdUseOverride, List<ApnSettings> apns,
                                       String apnSource, Boolean allowRoamingOverride) {
        if (apkUrl == null || apkUrl.isBlank()) {
            log.warn("QR payload: DPC APK URL not resolved for package '{}' (target={})",
                    pkg, groupPath != null ? "group " + groupPath : "device " + deviceId);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "APK приложения-лаунчера (package '" + pkg + "') не найден в базе. "
                    + "Загрузите APK в разделе «Приложения» или задайте PROVISIONING_APK_URL.");
        }
        payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION", apkUrl);
        if (signatureChecksum != null && !signatureChecksum.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM", signatureChecksum);
        }
        // Мастер настройки принимает эти ключи взаимоисключающе: отдаём КОМПОНЕНТ,
        // а PACKAGE_NAME — как страховку (см. разбор в DeviceQrController).
        if (componentName != null && !componentName.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME", componentName);
        }
        if (pkg != null && !pkg.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME", pkg.trim());
        }

        payload.put("android.app.extra.PROVISIONING_SKIP_ENCRYPTION", skipEncryption);
        payload.put("android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED", leaveAllSystemAppsEnabled);

        Map<String, Object> adminExtras = new LinkedHashMap<>();
        if (deviceId != null && !deviceId.isBlank()) {
            adminExtras.put("kz.qurity.mdm.DEVICE_ID", deviceId);
        }
        // Как устройство выбирает СВОЙ идентификатор (только когда конкретный не задан — то есть
        // для группового QR). Без этого ключа клиент спрашивает ID у человека: сборка идёт с
        // DEVICE_ID_CHOICE="user", и групповой код на каждом устройстве требовал бы ручного ввода.
        String deviceIdUse = null;
        if (deviceId == null || deviceId.isBlank()) {
            deviceIdUse = normalizeDeviceIdUse(deviceIdUseOverride);
            adminExtras.put("kz.qurity.mdm.DEVICE_ID_USE", deviceIdUse);
        }
        // Передача данных в роуминге для bootstrap: у части операторов APN работает только в роуминге,
        // а конфигурация (где есть тот же флаг) приедет лишь по связи — значит флаг нужен в QR.
        // Значение не секрет, поэтому кладём открыто; ключ зарезервирован (extra bundle его не подменит).
        Boolean roaming = Boolean.TRUE.equals(allowRoamingOverride) ? Boolean.TRUE : null;
        if (Boolean.TRUE.equals(roaming)) {
            adminExtras.put("kz.qurity.mdm.DATA_ROAMING", "true");
        }
        if (groupPath != null && !groupPath.isBlank()) {
            adminExtras.put("kz.qurity.mdm.GROUP", groupPath);
        }
        if (configurationName != null && !configurationName.isBlank()) {
            adminExtras.put("kz.qurity.mdm.CONFIG", configurationName);
        }
        adminExtras.put("kz.qurity.mdm.BASE_URL", serverUrl);
        adminExtras.put("kz.qurity.mdm.SECONDARY_BASE_URL", serverUrl);
        // Префикс проекта — ПУСТОЙ: backend этого контура слушает `/rest/**` без префикса
        // (клиентский `BuildConfig.SERVER_PROJECT = ""`).
        adminExtras.put("kz.qurity.mdm.SERVER_PROJECT", "");
        // Обратная совместимость: ключ прежнего формата.
        adminExtras.put("mdmServerUrl", serverUrl);

        // ----- Дополнительные записи из «генератора QR» -----
        // Ключи, которыми управляет генератор, НЕ переопределяются: свободный ввод не должен
        // молча подменять адрес сервера/группу/идентификатор (иначе устройство уедет не туда).
        // Что именно попало в bundle и что отброшено — возвращаем панели: «запись не добавилась»
        // не должно быть загадкой (иначе админ ищет ошибку в QR, а причина — в отброшенном ключе).
        List<String> extraKeys = new ArrayList<>();
        List<String> ignoredExtraKeys = new ArrayList<>();
        if (extras != null) {
            for (Map.Entry<String, String> entry : extras.entrySet()) {
                String key = entry.getKey() == null ? null : entry.getKey().trim();
                if (key == null || key.isEmpty()) {
                    continue;
                }
                if (RESERVED_EXTRA_KEYS.contains(key)) {
                    log.warn("QR payload: extra bundle key '{}' is reserved — ignored", key);
                    ignoredExtraKeys.add(key);
                    continue;
                }
                // Недоверенный ввод (§2.5): чрезмерные значения не обрезаем «наполовину»,
                // а пропускаем целиком — иначе администратор получил бы усечённое значение
                // и не понял почему.
                if (key.length() > MAX_EXTRA_KEY_LENGTH) {
                    log.warn("QR payload: extra bundle key longer than {} chars — ignored",
                            MAX_EXTRA_KEY_LENGTH);
                    ignoredExtraKeys.add(key);
                    continue;
                }
                String value = entry.getValue() == null ? "" : entry.getValue();
                if (value.length() > MAX_EXTRA_VALUE_LENGTH) {
                    log.warn("QR payload: extra bundle value for key '{}' longer than {} chars — ignored",
                            key, MAX_EXTRA_VALUE_LENGTH);
                    ignoredExtraKeys.add(key);
                    continue;
                }
                adminExtras.put(key, value);
                extraKeys.add(key);
            }
        }

        // ----- APN для развёртывания (bootstrap до первой синхронизации) -----
        // Кладём ПОСЛЕ extra bundle, а ключ зарезервирован: свободный ввод его не подменяет.
        // Зачем: на закрытой APN мобильные данные нужны, чтобы устройство дошло до сервера,
        // а APN из конфигурации приезжает только по связи (замкнутый круг, plan-qr-apn.md §1).
        List<String> apnNames = new ArrayList<>();
        if (apns != null && !apns.isEmpty()) {
            adminExtras.put("kz.qurity.mdm.APN", serializeApns(apns));
            for (ApnSettings apn : apns) {
                if (apn == null) {
                    continue;
                }
                String name = apn.getEntryName() != null && !apn.getEntryName().isBlank()
                        ? apn.getEntryName().trim()
                        : (apn.getApn() == null ? null : apn.getApn().trim());
                if (name != null && !name.isEmpty()) {
                    apnNames.add(name);
                }
            }
        }

        payload.put("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE", adminExtras);

        // Источник APN для панели: без точек — всегда NONE (в Overrides он может быть не задан).
        String apnSourceOut = apnNames.isEmpty() ? "NONE"
                : (apnSource == null || apnSource.isBlank() ? "NONE" : apnSource);

        try {
            return new BuiltPayload(objectMapper.writeValueAsString(payload), apkUrl, signatureChecksum,
                    wifiSsid, wifiSecurity, deviceIdUse, extraKeys, ignoredExtraKeys,
                    apnNames, apnSourceOut, roaming);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize QR payload", e);
        }
    }

    /**
     * JSON для {@code kz.qurity.mdm.APN}: список точек доступа без null-полей (QR-ёмкость конечна).
     * Значения полей (в том числе пароль APN) в текст исключения не попадают.
     */
    /**
     * JSON для {@code kz.qurity.mdm.APN}: список точек доступа без null-полей (QR-ёмкость конечна),
     * зашифрованный {@link ApnQrCipher} (обфускация QR — пароль APN не читается сканером).
     * Значения полей (в том числе пароль) в текст исключения не попадают.
     */
    private String serializeApns(List<ApnSettings> apns) {
        try {
            return ApnQrCipher.encrypt(QR_APN_MAPPER.writeValueAsString(apns), qrApnKey);
        } catch (JsonProcessingException e) {
            log.warn("QR payload: failed to serialize APN entries ({})", e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Не удалось подготовить APN для QR-кода");
        }
    }

    /** Значение по умолчанию для {@code kz.qurity.mdm.DEVICE_ID_USE}: серийный номер устройства. */
    private static final String DEFAULT_DEVICE_ID_USE = "serial";

    /**
     * Приводит выбор идентификатора устройства к словарю клиента ({@code imei}/{@code serial}).
     * Пустое или неизвестное значение → {@value #DEFAULT_DEVICE_ID_USE}: групповой QR обязан
     * давать устройству способ выбрать ID сам, иначе мастер настройки спросит его у человека.
     */
    private String normalizeDeviceIdUse(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_DEVICE_ID_USE;
        }
        String normalized = value.trim().toLowerCase();
        if ("imei".equals(normalized) || "serial".equals(normalized)) {
            return normalized;
        }
        log.warn("QR payload: unknown deviceIdUse '{}' — using '{}'", value, DEFAULT_DEVICE_ID_USE);
        return DEFAULT_DEVICE_ID_USE;
    }

    /** Ключи {@code ADMIN_EXTRAS_BUNDLE}, которыми управляет генератор (см. {@link #buildGroupQr}). */
    private static final java.util.Set<String> RESERVED_EXTRA_KEYS = java.util.Set.of(
            "kz.qurity.mdm.BASE_URL",
            "kz.qurity.mdm.SECONDARY_BASE_URL",
            "kz.qurity.mdm.SERVER_PROJECT",
            "kz.qurity.mdm.DEVICE_ID",
            "kz.qurity.mdm.DEVICE_ID_USE",
            "kz.qurity.mdm.APN",
            "kz.qurity.mdm.DATA_ROAMING",
            "kz.qurity.mdm.GROUP",
            "kz.qurity.mdm.CONFIG",
            "mdmServerUrl");

    /** Пределы дополнительных записей bundle (недоверенный ввод, {@code 02-server-backend.md} §2.5). */
    private static final int MAX_EXTRA_KEY_LENGTH = 128;
    private static final int MAX_EXTRA_VALUE_LENGTH = 1024;

    /**
     * Ищет URL APK DPC в БД: приложение по package name → apk_url, иначе последняя версия.
     */
    private String resolveApkUrl(String pkg) {
        Application app = findDpcApplication(pkg);
        if (app == null) {
            return null;
        }
        if (app.getApkUrl() != null && !app.getApkUrl().isBlank()) {
            return app.getApkUrl();
        }
        if (app.getLatestVersion() != null && app.getLatestVersion().getUrl() != null) {
            return app.getLatestVersion().getUrl();
        }
        return null;
    }

    /**
     * Signature checksum подписи APK: сначала из приложения в БД (вычислен при загрузке),
     * затем — из настроек сервера.
     */
    private String resolveSignatureChecksum(String pkg) {
        Application app = findDpcApplication(pkg);
        if (app != null && app.getSignatureChecksum() != null && !app.getSignatureChecksum().isBlank()) {
            return app.getSignatureChecksum().trim();
        }
        return (dpcSignatureChecksum != null && !dpcSignatureChecksum.isBlank())
                ? dpcSignatureChecksum.trim()
                : null;
    }

    /** Ищет приложение DPC в БД по package name. */
    private Application findDpcApplication(String pkg) {
        if (pkg == null || pkg.isBlank()) {
            return null;
        }
        return applicationRepository.findByPkg(pkg).orElse(null);
    }

    /**
     * Имя admin-receiver'а DPC в формате {@code package/class} (flattened).
     *
     * <p>Порядок: настройки сервера → конфигурация (если согласована с пакетом) →
     * {@code <pkg>/<pkg>.AdminReceiver}. Без слэша Android вернул бы {@code null} и
     * провижининг упал бы с «Не удалось настроить устройство».
     */
    private String resolveComponentName(Configuration config, String pkg) {
        if (dpcComponent != null && !dpcComponent.isBlank()) {
            return flattenComponent(dpcComponent.trim(), pkg);
        }
        if (config != null && config.getEventreceivingcomponent() != null
                && !config.getEventreceivingcomponent().isBlank()) {
            String configured = config.getEventreceivingcomponent().trim();
            if (componentBelongsToPackage(configured, pkg)) {
                return flattenComponent(configured, pkg);
            }
            log.warn("Configuration component '{}' does not belong to package '{}' — using default",
                    configured, pkg);
        }
        if (pkg == null || pkg.isBlank()) {
            return null;
        }
        return pkg + "/" + pkg + ".AdminReceiver";
    }

    /**
     * Приводит имя компонента к плоской форме {@code package/class}. Принимает
     * {@code pkg.Class}, {@code pkg/pkg.Class} и {@code pkg/.Class}.
     */
    private static String flattenComponent(String component, String defaultPkg) {
        if (component == null || component.isBlank()) {
            return null;
        }
        int slash = component.indexOf('/');
        if (slash > 0) {
            String pkgPart = component.substring(0, slash).trim();
            String classPart = component.substring(slash + 1).trim();
            if (classPart.startsWith(".")) {
                classPart = pkgPart + classPart;
            }
            return pkgPart + "/" + classPart;
        }
        String pkgPart;
        if (defaultPkg != null && !defaultPkg.isBlank()
                && component.startsWith(defaultPkg + ".")) {
            pkgPart = defaultPkg;
        } else {
            int lastDot = component.lastIndexOf('.');
            pkgPart = (lastDot > 0) ? component.substring(0, lastDot) : defaultPkg;
        }
        if (pkgPart == null || pkgPart.isBlank()) {
            return null;
        }
        return pkgPart + "/" + component;
    }

    /** Компонент вида {@code pkg.Receiver} / {@code pkg/pkg.Receiver} относится к пакету? */
    private static boolean componentBelongsToPackage(String component, String pkg) {
        if (pkg == null || pkg.isBlank() || component == null) {
            return false;
        }
        int slash = component.indexOf('/');
        if (slash > 0) {
            return component.substring(0, slash).trim().equals(pkg);
        }
        return component.startsWith(pkg + ".");
    }

    /** Приводит тип защиты Wi-Fi к значениям Android: WPA / WEP / NONE / EAP. */
    private String normalizeWifiSecurity(String security) {
        if (security == null || security.isBlank()) {
            return "NONE";
        }
        String s = security.trim().toUpperCase();
        switch (s) {
            case "WPA":
            case "WPA2":
            case "WPA3":
            case "SAE":
                return "WPA";
            case "WEP":
                return "WEP";
            case "EAP":
                return "EAP";
            default:
                return "NONE";
        }
    }
}
