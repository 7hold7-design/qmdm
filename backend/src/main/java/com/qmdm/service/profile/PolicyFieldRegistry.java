package com.qmdm.service.profile;

import com.qmdm.model.Configuration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Белый список <b>серверных</b> полей профиля (Phase 2): то, что читает только сервер и что
 * устройству <b>не передаётся</b>.
 *
 * <p><b>Зачем отдельный реестр.</b> Часть решений принимает не клиент, а сервер: включена ли оценка
 * соответствия (compliance), сколько хранить логи и detailed info. Они лежат в
 * {@link Configuration}, а не в {@code ServerConfig}, поэтому {@link ProfileFieldRegistry} их не
 * видит — а без них исключение «транспорту хранить логи дольше» снова требовало бы копии
 * конфигурации.
 *
 * <p><b>Почему только чтение.</b> Значения <b>не записываются</b> в сущность конфигурации:
 * {@code Configuration} — управляемая JPA-сущность, и её изменение означало бы правку политики
 * всего парка (плюс dirty-check/flush на следующем коммите транзакции). Эффективные значения живут
 * в отдельном виде ({@code ServerPolicyView}), который потребители читают вместо сущности.
 *
 * <p>Класс чистый (без Spring и БД) — проверяется {@code PolicyFieldRegistryTest}.
 */
public final class PolicyFieldRegistry {

    /** Раздел формы профиля для серверных политик. */
    public static final String SECTION_POLICY = "Политики сервера (оценка и хранение)";

    /** Разрешённое серверное поле: метаданные + чтение значения из конфигурации. */
    public record Field(
            String key,
            String label,
            String section,
            ProfileFieldRegistry.Type type,
            boolean dangerous,
            Integer min,
            Integer max,
            Integer maxLength,
            List<String> allowed,
            String hint,
            Function<Configuration, String> getter) implements ProfileFieldSpec {

        /** Серверные поля — не адреса (проверка URL к ним не применяется). */
        @Override
        public boolean url() {
            return false;
        }

        /** Шаблон значения не задаётся: границы выражаются типом и диапазоном. */
        @Override
        public String pattern() {
            return null;
        }

        /** Текущее значение поля в конфигурации устройства; {@code null} — не задано. */
        public String read(Configuration config) {
            return config == null ? null : getter.apply(config);
        }
    }

    private static final List<Field> FIELDS = buildFields();
    private static final Map<String, Field> BY_KEY = indexByKey(FIELDS);

    private PolicyFieldRegistry() {
    }

    public static List<Field> allFields() {
        return FIELDS;
    }

    public static Optional<Field> find(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key.trim().toLowerCase(Locale.ROOT)));
    }

    public static List<String> keys() {
        return FIELDS.stream().map(Field::key).toList();
    }

    /** Значение поля в конфигурации ({@code null} — поле/значение не задано). */
    public static String read(Configuration config, String key) {
        return find(key).map(f -> f.read(config)).orElse(null);
    }

    /** Проверка значения (общие правила — {@link ProfileFieldRegistry#validateSpec}). */
    public static String validate(String key, String raw) {
        return ProfileFieldRegistry.validateSpec(find(key).orElse(null), raw);
    }

    /** Канонизация значения (общие правила — {@link ProfileFieldRegistry#normalizeSpec}). */
    public static String normalize(String key, String raw) {
        return ProfileFieldRegistry.normalizeSpec(find(key).orElse(null), raw);
    }

    private static List<Field> buildFields() {
        List<Field> f = new ArrayList<>();
        f.add(number("logRetentionDays", "Хранить логи устройства, дней", 0, 3650,
                "0 — не удалять автоматически (срок из конфигурации продолжает действовать)",
                Configuration::getLogRetentionDays));
        f.add(number("detailedInfoRetentionDays", "Хранить detailed info, дней", 0, 3650,
                "0 — не удалять автоматически",
                Configuration::getDetailedInfoRetentionDays));
        f.add(bool("complianceEnabled", "Оценка соответствия (compliance)",
                "Включает проверку устройства по политике ниже",
                Configuration::getComplianceEnabled));
        f.add(number("complianceMinApiLevel", "Минимальный Android API level", 0, 99,
                "Ниже — нарушение MIN_API_LEVEL",
                Configuration::getComplianceMinApiLevel));
        f.add(bool("complianceRequireGps", "Требовать включённый GPS", null,
                Configuration::getComplianceRequireGps));
        f.add(bool("complianceRequireWifi", "Требовать включённый Wi-Fi", null,
                Configuration::getComplianceRequireWifi));
        f.add(bool("complianceForbidBluetooth", "Запрещать включённый Bluetooth", null,
                Configuration::getComplianceForbidBluetooth));
        f.add(bool("complianceForbidUsbStorage", "Запрещать USB-накопители",
                "Выполнимо только при блокировке USB в ограничениях устройства",
                Configuration::getComplianceForbidUsbStorage));
        f.add(number("complianceMinBatteryLevel", "Минимальный заряд батареи, %", 0, 100,
                "Ниже — нарушение LOW_BATTERY",
                Configuration::getComplianceMinBatteryLevel));
        f.add(number("complianceMaxStaleHours", "Считать нарушителем после, часов без связи", 0, 8760,
                "0 — не проверять (нарушение STALE)",
                Configuration::getComplianceMaxStaleHours));
        return f;
    }

    private static Field bool(String key, String label, String hint,
                              Function<Configuration, Boolean> getter) {
        return new Field(key, label, SECTION_POLICY, ProfileFieldRegistry.Type.BOOL, false,
                null, null, null, List.of(), hint,
                config -> {
                    Boolean value = getter.apply(config);
                    return value == null ? null : value.toString();
                });
    }

    private static Field number(String key, String label, int min, int max, String hint,
                                Function<Configuration, Integer> getter) {
        return new Field(key, label, SECTION_POLICY, ProfileFieldRegistry.Type.INT, false,
                min, max, null, List.of(), hint,
                config -> {
                    Integer value = getter.apply(config);
                    return value == null ? null : value.toString();
                });
    }

    private static Map<String, Field> indexByKey(List<Field> fields) {
        Map<String, Field> index = new LinkedHashMap<>();
        for (Field field : fields) {
            index.put(field.key().toLowerCase(Locale.ROOT), field);
        }
        return index;
    }
}
