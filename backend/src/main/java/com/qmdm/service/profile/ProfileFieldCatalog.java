package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Объединённый белый список полей профиля: поля устройства ({@link ProfileFieldRegistry}) плюс
 * серверные политики ({@link PolicyFieldRegistry}).
 *
 * <p><b>Зачем объединение.</b> Панель строит один редактор, а сервис проверяет один набор ключей,
 * поэтому «схема в UI» и «белый список на сервере» не могут разойтись. Резолвер и валидация
 * работают через этот каталог, а не через конкретный реестр — иначе серверные политики молча
 * отбрасывались бы как «неизвестное поле».
 *
 * <p>Класс чистый: статические данные, без Spring и БД.
 */
public final class ProfileFieldCatalog {

    private static final List<ProfileFieldSpec> ALL = buildAll();
    private static final Map<String, ProfileFieldSpec> BY_KEY = indexByKey(ALL);

    private ProfileFieldCatalog() {
    }

    /** Все разрешённые поля: сначала поля устройства, затем серверные политики. */
    public static List<ProfileFieldSpec> all() {
        return ALL;
    }

    public static Optional<ProfileFieldSpec> find(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key.trim().toLowerCase(Locale.ROOT)));
    }

    /** Поле требует особого режима (ADMIN + подтверждение + только уровень устройства). */
    public static boolean isDangerous(String key) {
        return find(key).map(ProfileFieldSpec::dangerous).orElse(false);
    }

    /** Есть ли среди ключей хотя бы одно опасное поле (для записи профиля и назначений). */
    public static boolean containsDangerous(Iterable<String> keys) {
        if (keys == null) {
            return false;
        }
        for (String key : keys) {
            if (isDangerous(key)) {
                return true;
            }
        }
        return false;
    }

    /** Ключи опасных полей (для тестов и подсказок в UI). */
    public static List<String> dangerousKeys() {
        return ALL.stream().filter(ProfileFieldSpec::dangerous).map(ProfileFieldSpec::key).toList();
    }

    /** Проверка значения по объединённому списку; неизвестный ключ — отказ. */
    public static String validate(String key, String raw) {
        Optional<ProfileFieldSpec> found = find(key);
        if (found.isEmpty()) {
            return "Неизвестное поле профиля: " + key;
        }
        return ProfileFieldRegistry.validateSpec(found.get(), raw);
    }

    /** Канонизация значения по объединённому списку. */
    public static String normalize(String key, String raw) {
        return ProfileFieldRegistry.normalizeSpec(find(key).orElse(null), raw);
    }

    /**
     * Запись значения в конфигурацию устройства. Серверные политики в {@code ServerConfig} не
     * пишутся вовсе (они читаются видом значений — {@code ServerPolicyView}), поэтому для них
     * метод — no-op.
     */
    public static void apply(ServerConfig target, String key, String value) {
        ProfileFieldRegistry.apply(target, key, value);
    }

    /** Базовое (из конфигурации) значение поля устройства; {@code null} — не задано/не поле устройства. */
    public static String readDevice(ServerConfig target, String key) {
        return ProfileFieldRegistry.currentValue(target, key);
    }

    private static List<ProfileFieldSpec> buildAll() {
        List<ProfileFieldSpec> all = new ArrayList<>();
        all.addAll(ProfileFieldRegistry.allFields());
        all.addAll(PolicyFieldRegistry.allFields());
        return List.copyOf(all);
    }

    private static Map<String, ProfileFieldSpec> indexByKey(List<ProfileFieldSpec> fields) {
        Map<String, ProfileFieldSpec> index = new LinkedHashMap<>();
        for (ProfileFieldSpec field : fields) {
            index.put(field.key().toLowerCase(Locale.ROOT), field);
        }
        return index;
    }
}
