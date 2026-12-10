package com.qmdm.service.deviceinfo;

import com.qmdm.dto.hmdm.ApplicationSetting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Политика «значения настроек приложений, сообщённые устройством» (обратная запись, техдолг №45).
 *
 * <p><b>Зачем.</b> Устройство присылает снимок фактических значений {@code <packageId>.<имя>}
 * в теле {@code POST /rest/public/sync/info} (R3). Тело запроса — публичный контур
 * ({@code /rest/**}), данные от клиента <b>недоверенные</b> ({@code 04-security-mdm.md} §2),
 * а снимок целиком сохраняется в {@code devices.info} (JSON) и показывается в панели.
 * Без нормализации одно устройство (или подделанный запрос) могло бы раздуть колонку
 * и «замусорить» UI произвольными строками.
 *
 * <p><b>Что делает:</b> отбрасывает мусор (null, неверный формат, пустые поля), обрезает
 * значения, клампит {@code lastUpdate} (часы устройства недостоверны) и дедуплицирует по
 * {@code <packageId>.<имя>}, оставляя запись с бо́льшим {@code lastUpdate}.
 *
 * <p><b>Границы:</b> политика <b>не</b> решает приоритет значений относительно конфигурации
 * (это следующий срез — №45.2) и не пишет в БД: она только готовит снимок к сериализации.
 * Реализована чистыми функциями — тестируется без Spring и БД (как {@code SafeFileNamePolicy}).
 */
public final class DeviceReportedSettingsPolicy {

    /** Больше этого числа записей снимок не принимается (новые ключи сверх лимита отбрасываются). */
    public static final int MAX_ENTRIES = 200;

    /** Максимальная длина значения — совпадает с лимитом конфигурации (1024). */
    public static final int MAX_VALUE_LENGTH = 1024;

    /** Максимальная длина идентификатора пакета (как у колонки {@code configuration_application_settings.application_pkg}). */
    public static final int MAX_PACKAGE_ID_LENGTH = 255;

    /**
     * Формат имени настройки — совпадает с {@code ConfigurationService.SETTING_NAME_PATTERN}
     * (значение с другим именем нечем сопоставить с конфигурацией).
     */
    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    /** Формат идентификатора пакета — совпадает с {@code ConfigurationService.PACKAGE_ID_PATTERN}. */
    private static final Pattern PACKAGE_ID_PATTERN =
            Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");

    /** Допустимое опережение времени устройства относительно сервера (часы могут быть сбиты). */
    private static final long MAX_CLOCK_SKEW_MS = 24L * 60 * 60 * 1000;

    private DeviceReportedSettingsPolicy() {
    }

    /**
     * Нормализует снимок настроек от устройства. Никогда не возвращает {@code null}.
     *
     * @param reported снимок из запроса (может быть {@code null})
     * @param now      текущее время сервера (мс) — для клампинга {@code lastUpdate}
     * @return чистый список, отсортированный по {@code <packageId>.<имя>} (стабильный JSON)
     */
    public static List<ApplicationSetting> sanitize(List<ApplicationSetting> reported, long now) {
        List<ApplicationSetting> result = new ArrayList<>();
        if (reported == null || reported.isEmpty()) {
            return result;
        }

        Map<String, ApplicationSetting> byKey = new LinkedHashMap<>();
        for (ApplicationSetting item : reported) {
            if (item == null) {
                continue;
            }
            String packageId = normalizePackageId(item.getPackageId());
            String name = normalizeName(item.getName());
            if (packageId == null || name == null) {
                continue;
            }

            ApplicationSetting clean = new ApplicationSetting();
            clean.setPackageId(packageId);
            clean.setName(name);
            clean.setValue(normalizeValue(item.getValue()));
            clean.setLastUpdate(normalizeLastUpdate(item.getLastUpdate(), now));

            String key = packageId + "." + name;
            ApplicationSetting existing = byKey.get(key);
            if (existing == null) {
                if (byKey.size() >= MAX_ENTRIES) {
                    // Лимит: новые ключи не принимаем; дубликаты известных обрабатываются ниже
                    continue;
                }
                byKey.put(key, clean);
            } else if (clean.getLastUpdate() >= existing.getLastUpdate()) {
                byKey.put(key, clean);
            }
        }

        result.addAll(byKey.values());
        result.sort((left, right) -> {
            int byPackage = left.getPackageId().compareTo(right.getPackageId());
            return byPackage != 0 ? byPackage : left.getName().compareTo(right.getName());
        });
        return result;
    }

    /**
     * Находит сообщённое устройством значение в снимке ({@code applicationSettings} из device info).
     *
     * <p>Ключ — {@code <packageId>.<имя>}; сравнение точное, так как снимок уже прошёл
     * {@link #sanitize} (нормализованные строки). Используется при применении значения
     * в конфигурацию (срез 2 фичи, техдолг №45.2).
     */
    public static Optional<ApplicationSetting> find(
            List<ApplicationSetting> snapshot, String packageId, String name) {
        if (snapshot == null || packageId == null || name == null) {
            return Optional.empty();
        }
        for (ApplicationSetting item : snapshot) {
            if (item != null && packageId.equals(item.getPackageId()) && name.equals(item.getName())) {
                return Optional.of(item);
            }
        }
        return Optional.empty();
    }

    private static String normalizePackageId(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_PACKAGE_ID_LENGTH) {
            return null;
        }
        return PACKAGE_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    private static String normalizeName(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return NAME_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    /** Управляющие символы (в т.ч. переводы строк) заменяются пробелом: значение показывается в UI. */
    private static String normalizeValue(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(value.length(), MAX_VALUE_LENGTH));
        for (int i = 0; i < value.length() && sb.length() < MAX_VALUE_LENGTH; i++) {
            char c = value.charAt(i);
            sb.append(Character.isISOControl(c) ? ' ' : c);
        }
        return sb.toString().trim();
    }

    private static long normalizeLastUpdate(long lastUpdate, long now) {
        if (lastUpdate <= 0) {
            return 0L;
        }
        long upperBound = now > 0 ? now + MAX_CLOCK_SKEW_MS : lastUpdate;
        return Math.min(lastUpdate, upperBound);
    }
}
