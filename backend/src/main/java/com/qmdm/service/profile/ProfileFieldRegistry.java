package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Белый список полей, которые <b>профиль</b> может переопределять (Phase 1 — настройки,
 * влияющие на устройство).
 *
 * <p><b>Зачем реестр, а не свободные ключи.</b> Профиль — это власть над парком: если разрешить
 * задавать любое поле конфигурации, профиль становится «второй конфигурацией с чёрным ходом» и
 * обходит правила безопасности (смена сервера, VPN-lockdown, стирание данных). Поэтому:
 * <ul>
 *   <li>в профиль попадает <b>только</b> то, что есть в реестре (иначе {@code 400});</li>
 *   <li>реестр — единственный источник истины и для сервера (валидация), и для панели
 *       (схема формы приходит из {@code GET /api/profiles/fields});</li>
 *   <li>опасные поля отмечены флагом {@code dangerous} и в Phase 1 <b>не объявлены вовсе</b>
 *       (включение — Phase 2 и только на уровне отдельного устройства).</li>
 * </ul>
 *
 * <p><b>Почему на {@link ServerConfig}, а не на сущности конфигурации.</b> Профиль управляет тем,
 * что реально приходит устройству; имена полей {@code ServerConfig} — уже проверенный контракт
 * контура {@code /rest/**}, и клиент при этом не меняется вовсе.
 *
 * <p>Класс без Spring и без БД: чистые функции, покрыты {@code ProfileFieldRegistryTest}.
 */
public final class ProfileFieldRegistry {

    public enum Type {BOOL, INT, STRING, ENUM}

    /** Разделы формы профиля в панели (порядок объявления = порядок секций в UI). */
    public static final String SECTION_BRANDING = "Брендинг и экран";
    public static final String SECTION_KIOSK = "Режим киоска";
    public static final String SECTION_DEVICE = "Связь и управление устройством";
    public static final String SECTION_LOCATION = "Геолокация и трек";
    public static final String SECTION_UPDATES = "Обновления";
    public static final String SECTION_CUSTOM = "Поля компании";

    /** Разрешённое поле профиля: метаданные (для валидации и UI) + доступ к значению в конфигурации. */
    public record Field(
            String key,
            String label,
            String section,
            Type type,
            boolean dangerous,
            boolean url,
            Integer min,
            Integer max,
            Integer maxLength,
            List<String> allowed,
            String pattern,
            String hint,
            Function<ServerConfig, String> getter,
            BiConsumer<ServerConfig, String> setter) {

        /** Текущее значение поля в конфигурации устройства; {@code null} — не задано. */
        public String read(ServerConfig target) {
            return target == null ? null : getter.apply(target);
        }
    }

    private static final List<Field> FIELDS = buildFields();
    private static final Map<String, Field> BY_KEY = indexByKey(FIELDS);

    private ProfileFieldRegistry() {
    }

    /** Все разрешённые поля в порядке отображения (секции — по порядку объявления). */
    public static List<Field> allFields() {
        return FIELDS;
    }

    /** Поле по ключу (регистр не важен, пробелы обрезаются). */
    public static Optional<Field> find(String key) {
        if (key == null) return Optional.empty();
        return Optional.ofNullable(BY_KEY.get(key.trim().toLowerCase(Locale.ROOT)));
    }

    /** Ключи разрешённых полей (для проверок и тестов). */
    public static List<String> keys() {
        return FIELDS.stream().map(Field::key).toList();
    }

    /** Применяет значение к конфигурации устройства. Неизвестный ключ — не ошибка (тихо игнорируется). */
    public static void apply(ServerConfig target, String key, String rawValue) {
        Optional<Field> field = find(key);
        if (field.isEmpty() || target == null || rawValue == null) return;
        field.get().setter().accept(target, rawValue);
    }

    /** Текущее значение поля в конфигурации устройства ({@code null} — поле/значение не задано). */
    public static String currentValue(ServerConfig target, String key) {
        return find(key).map(f -> f.read(target)).orElse(null);
    }

    private static List<Field> buildFields() {
        List<Field> f = new ArrayList<>();
        f.addAll(brandingFields());
        f.addAll(kioskFields());
        f.addAll(deviceFields());
        f.addAll(locationFields());
        f.addAll(updateFields());
        f.addAll(customFields());
        return f;
    }

    // ============================ Фабрики полей ============================

    private static Field bool(String key, String label, String section, String hint,
                              Function<ServerConfig, Boolean> getter,
                              BiConsumer<ServerConfig, Boolean> setter) {
        return new Field(key, label, section, Type.BOOL, false, false, null, null, null,
                List.of(), null, hint,
                target -> {
                    Boolean v = getter.apply(target);
                    return v == null ? null : v.toString();
                },
                (target, raw) -> setter.accept(target, Boolean.parseBoolean(raw)));
    }

    private static Field bool(String key, String label, String section,
                              Function<ServerConfig, Boolean> getter,
                              BiConsumer<ServerConfig, Boolean> setter) {
        return bool(key, label, section, null, getter, setter);
    }

    private static Field number(String key, String label, String section, int min, int max, String hint,
                                Function<ServerConfig, Integer> getter,
                                BiConsumer<ServerConfig, Integer> setter) {
        return new Field(key, label, section, Type.INT, false, false, min, max, null,
                List.of(), null, hint,
                target -> {
                    Integer v = getter.apply(target);
                    return v == null ? null : v.toString();
                },
                (target, raw) -> setter.accept(target, Integer.valueOf(raw)));
    }

    private static Field number(String key, String label, String section, int min, int max,
                                Function<ServerConfig, Integer> getter,
                                BiConsumer<ServerConfig, Integer> setter) {
        return number(key, label, section, min, max, null, getter, setter);
    }

    private static Field text(String key, String label, String section, int maxLength, String hint,
                              Function<ServerConfig, String> getter,
                              BiConsumer<ServerConfig, String> setter) {
        return new Field(key, label, section, Type.STRING, false, false, null, null, maxLength,
                List.of(), null, hint, getter, setter);
    }

    private static Field text(String key, String label, String section, int maxLength,
                              String pattern, String patternHint,
                              Function<ServerConfig, String> getter,
                              BiConsumer<ServerConfig, String> setter) {
        return new Field(key, label, section, Type.STRING, false, false, null, null, maxLength,
                List.of(), pattern, patternHint, getter, setter);
    }

    private static Field url(String key, String label, String section,
                             Function<ServerConfig, String> getter,
                             BiConsumer<ServerConfig, String> setter) {
        return new Field(key, label, section, Type.STRING, false, true, null, null, 1024,
                List.of(), null, "Полный адрес, http:// или https://", getter, setter);
    }

    private static Field choice(String key, String label, String section, List<String> allowed, String hint,
                                Function<ServerConfig, String> getter,
                                BiConsumer<ServerConfig, String> setter) {
        return new Field(key, label, section, Type.ENUM, false, false, null, null, 64,
                allowed, null, hint, getter, setter);
    }

    private static Map<String, Field> indexByKey(List<Field> fields) {
        Map<String, Field> index = new LinkedHashMap<>();
        for (Field field : fields) {
            index.put(field.key().toLowerCase(Locale.ROOT), field);
        }
        return index;
    }


    // ============================ Секции ============================

    /** Брендинг и экран: оформление, которое в разных парках должно отличаться. */
    private static List<Field> brandingFields() {
        List<Field> f = new ArrayList<>();
        f.add(choice("title", "Заголовок на экране", SECTION_BRANDING,
                List.of("none", "deviceId", "description", "custom1", "custom2", "custom3",
                        "imei", "serialNumber", "externalIp"),
                "Что показывать в заголовке лаунчера",
                ServerConfig::getTitle, ServerConfig::setTitle));
        f.add(text("appName", "Название приложения", SECTION_BRANDING, 255, null,
                ServerConfig::getAppName, ServerConfig::setAppName));
        f.add(text("vendor", "Поставщик (vendor)", SECTION_BRANDING, 255, null,
                ServerConfig::getVendor, ServerConfig::setVendor));
        f.add(text("backgroundColor", "Цвет фона", SECTION_BRANDING, 32,
                "^#?[0-9A-Fa-f]{6}$", "HEX-цвет, например #1E88E5",
                ServerConfig::getBackgroundColor, ServerConfig::setBackgroundColor));
        f.add(text("textColor", "Цвет текста", SECTION_BRANDING, 32,
                "^#?[0-9A-Fa-f]{6}$", "HEX-цвет, например #FFFFFF",
                ServerConfig::getTextColor, ServerConfig::setTextColor));
        f.add(url("backgroundImageUrl", "Картинка фона", SECTION_BRANDING,
                ServerConfig::getBackgroundImageUrl, ServerConfig::setBackgroundImageUrl));
        f.add(url("lockScreenImageUrl", "Заставка экрана блокировки", SECTION_BRANDING,
                ServerConfig::getLockScreenImageUrl, ServerConfig::setLockScreenImageUrl));
        f.add(choice("wallpaperChangeMode", "Обои: что менять", SECTION_BRANDING,
                List.of("NONE", "HOME", "LOCK", "BOTH"),
                "NONE — не менять, HOME — фон лаунчера, LOCK — заставку, BOTH — оба",
                ServerConfig::getWallpaperChangeMode, ServerConfig::setWallpaperChangeMode));
        f.add(numberText("iconSize", "Размер иконок", SECTION_BRANDING, 40, 300,
                "Размер иконок лаунчера в единицах клиента (по умолчанию 100)",
                ServerConfig::getIconSize, ServerConfig::setIconSize));
        f.add(bool("displayStatus", "Показывать статус устройства", SECTION_BRANDING,
                ServerConfig::getDisplayStatus, ServerConfig::setDisplayStatus));
        return f;
    }

    /** Режим киоска: сюда чаще всего и нужны исключения по группам. */
    private static List<Field> kioskFields() {
        List<Field> f = new ArrayList<>();
        f.add(bool("kioskMode", "Режим киоска", SECTION_KIOSK,
                "Киоск включается только если задано основное приложение (иначе клиент его не запустит)",
                ServerConfig::getKioskMode, ServerConfig::setKioskMode));
        f.add(text("mainApp", "Основное приложение киоска", SECTION_KIOSK, 255,
                "^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$", "packageId, например kz.qurity.shumomer",
                ServerConfig::getMainApp, ServerConfig::setMainApp));
        f.add(bool("kioskHome", "Кнопка «Домой»", SECTION_KIOSK,
                ServerConfig::getKioskHome, ServerConfig::setKioskHome));
        f.add(bool("kioskRecents", "Кнопка «Недавние»", SECTION_KIOSK,
                ServerConfig::getKioskRecents, ServerConfig::setKioskRecents));
        f.add(bool("kioskNotifications", "Панель уведомлений", SECTION_KIOSK,
                ServerConfig::getKioskNotifications, ServerConfig::setKioskNotifications));
        f.add(bool("kioskSystemInfo", "Системная информация", SECTION_KIOSK,
                ServerConfig::getKioskSystemInfo, ServerConfig::setKioskSystemInfo));
        f.add(bool("kioskKeyguard", "Экран блокировки", SECTION_KIOSK,
                ServerConfig::getKioskKeyguard, ServerConfig::setKioskKeyguard));
        f.add(bool("kioskLockButtons", "Блокировать системные кнопки", SECTION_KIOSK,
                ServerConfig::getKioskLockButtons, ServerConfig::setKioskLockButtons));
        f.add(bool("kioskScreenOn", "Держать экран включённым", SECTION_KIOSK,
                "Системная настройка под Device Owner: экран не гаснет, пока устройство на зарядке",
                ServerConfig::getKioskScreenOn, ServerConfig::setKioskScreenOn));
        f.add(bool("kioskExit", "Разрешить выход из киоска", SECTION_KIOSK,
                ServerConfig::getKioskExit, ServerConfig::setKioskExit));
        f.add(bool("runDefaultLauncher", "Запускать системный лаунчер", SECTION_KIOSK,
                ServerConfig::getRunDefaultLauncher, ServerConfig::setRunDefaultLauncher));
        f.add(bool("blockUnlistedApps", "Запрещать приложения вне списка", SECTION_KIOSK,
                "Устройство возвращает пользователя на лаунчер при запуске постороннего приложения",
                ServerConfig::getBlockUnlistedApps, ServerConfig::setBlockUnlistedApps));
        return f;
    }

    /** Связь и управление устройством: разрешения, экран, звук, часовой пояс. */
    private static List<Field> deviceFields() {
        List<Field> f = new ArrayList<>();
        f.add(bool("gps", "Разрешить GPS", SECTION_DEVICE,
                ServerConfig::getGps, ServerConfig::setGps));
        f.add(bool("bluetooth", "Разрешить Bluetooth", SECTION_DEVICE,
                ServerConfig::getBluetooth, ServerConfig::setBluetooth));
        f.add(bool("wifi", "Разрешить Wi-Fi", SECTION_DEVICE,
                ServerConfig::getWifi, ServerConfig::setWifi));
        f.add(bool("mobileData", "Разрешить мобильные данные", SECTION_DEVICE,
                ServerConfig::getMobileData, ServerConfig::setMobileData));
        f.add(bool("disableLocation", "Запретить геолокацию", SECTION_DEVICE,
                ServerConfig::getDisableLocation, ServerConfig::setDisableLocation));
        f.add(bool("autoBrightness", "Автояркость", SECTION_DEVICE,
                ServerConfig::getAutoBrightness, ServerConfig::setAutoBrightness));
        f.add(number("brightness", "Яркость", SECTION_DEVICE, 0, 255, "Значение яркости экрана",
                ServerConfig::getBrightness, ServerConfig::setBrightness));
        f.add(bool("manageTimeout", "Управлять тайм-аутом экрана", SECTION_DEVICE,
                ServerConfig::getManageTimeout, ServerConfig::setManageTimeout));
        f.add(number("timeout", "Тайм-аут экрана, сек", SECTION_DEVICE, 0, 86400, null,
                ServerConfig::getTimeout, ServerConfig::setTimeout));
        f.add(bool("lockVolume", "Блокировать изменение громкости", SECTION_DEVICE,
                ServerConfig::getLockVolume, ServerConfig::setLockVolume));
        f.add(bool("manageVolume", "Управлять громкостью", SECTION_DEVICE,
                ServerConfig::getManageVolume, ServerConfig::setManageVolume));
        f.add(number("volume", "Громкость (0–100)", SECTION_DEVICE, 0, 100, null,
                ServerConfig::getVolume, ServerConfig::setVolume));
        f.add(bool("lockStatusBar", "Блокировать строку статуса", SECTION_DEVICE,
                ServerConfig::getLockStatusBar, ServerConfig::setLockStatusBar));
        f.add(bool("lockSafeSettings", "Блокировать безопасные настройки", SECTION_DEVICE,
                ServerConfig::getLockSafeSettings, ServerConfig::setLockSafeSettings));
        f.add(bool("showWifi", "Показывать Wi-Fi в интерфейсе", SECTION_DEVICE,
                ServerConfig::getShowWifi, ServerConfig::setShowWifi));
        f.add(bool("autostartForeground", "Автозапуск приложения на переднем плане", SECTION_DEVICE,
                ServerConfig::getAutostartForeground, ServerConfig::setAutostartForeground));
        f.add(text("timeZone", "Часовой пояс", SECTION_DEVICE, 64,
                "^[A-Za-z0-9_+\\-/]{1,64}$", "Идентификатор зоны, например Asia/Almaty",
                ServerConfig::getTimeZone, ServerConfig::setTimeZone));
        return f;
    }

    /**
     * Геолокация и трек. База этих полей — <b>глобальные настройки</b> панели
     * («Настройки → Геолокация и трек»), поэтому профиль здесь — единственный способ задать
     * политику для конкретной группы (например, чаще опрашивать фиксы на транспорте).
     */
    private static List<Field> locationFields() {
        List<Field> f = new ArrayList<>();
        f.add(number("maxLocationAccuracyM", "Точность фикса не грубее, м", SECTION_LOCATION, 0, 10000,
                "0 — не фильтровать",
                ServerConfig::getMaxLocationAccuracyM, ServerConfig::setMaxLocationAccuracyM));
        f.add(number("locationIntervalSec", "Интервал фиксов, сек", SECTION_LOCATION, 5, 600, null,
                ServerConfig::getLocationIntervalSec, ServerConfig::setLocationIntervalSec));
        f.add(number("locationMinDistanceM", "Минимальное смещение, м", SECTION_LOCATION, 0, 1000,
                "0 — без ограничения",
                ServerConfig::getLocationMinDistanceM, ServerConfig::setLocationMinDistanceM));
        f.add(bool("gpsOnly", "Только GPS", SECTION_LOCATION,
                "Для киосков без интернета: фиксы только от GPS-провайдера",
                ServerConfig::getGpsOnly, ServerConfig::setGpsOnly));
        f.add(bool("locationFreezeWhenStill", "Заморозка позиции при покое", SECTION_LOCATION,
                ServerConfig::getLocationFreezeWhenStill, ServerConfig::setLocationFreezeWhenStill));
        f.add(number("locationStillnessSeconds", "Покой подтверждается, сек", SECTION_LOCATION, 10, 600, null,
                ServerConfig::getLocationStillnessSeconds, ServerConfig::setLocationStillnessSeconds));
        return f;
    }

    /** Обновления системы и приложений (окна расписания). */
    private static List<Field> updateFields() {
        List<Field> f = new ArrayList<>();
        f.add(number("systemUpdateType", "Обновления системы", SECTION_UPDATES, 0, 3,
                "0 — по умолчанию, 1 — мгновенно, 2 — по расписанию, 3 — вручную",
                ServerConfig::getSystemUpdateType, ServerConfig::setSystemUpdateType));
        f.add(text("systemUpdateFrom", "Система: окно с", SECTION_UPDATES, 16,
                "^\\d{1,2}:\\d{2}$", "ЧЧ:ММ, например 02:00",
                ServerConfig::getSystemUpdateFrom, ServerConfig::setSystemUpdateFrom));
        f.add(text("systemUpdateTo", "Система: окно до", SECTION_UPDATES, 16,
                "^\\d{1,2}:\\d{2}$", "ЧЧ:ММ, например 05:00",
                ServerConfig::getSystemUpdateTo, ServerConfig::setSystemUpdateTo));
        f.add(bool("scheduleAppUpdate", "Обновлять приложения по расписанию", SECTION_UPDATES,
                "Окно ниже применяется только при включённом переключателе",
                ServerConfig::getScheduleAppUpdate, ServerConfig::setScheduleAppUpdate));
        f.add(text("appUpdateFrom", "Приложения: окно с", SECTION_UPDATES, 16,
                "^\\d{1,2}:\\d{2}$", "ЧЧ:ММ, например 01:00",
                ServerConfig::getAppUpdateFrom, ServerConfig::setAppUpdateFrom));
        f.add(text("appUpdateTo", "Приложения: окно до", SECTION_UPDATES, 16,
                "^\\d{1,2}:\\d{2}$", "ЧЧ:ММ, например 06:00",
                ServerConfig::getAppUpdateTo, ServerConfig::setAppUpdateTo));
        return f;
    }

    /** Поля компании (custom1–custom3): произвольные метки, которые клиент показывает на устройстве. */
    private static List<Field> customFields() {
        List<Field> f = new ArrayList<>();
        f.add(text("custom1", "Поле компании 1", SECTION_CUSTOM, 255, null,
                ServerConfig::getCustom1, ServerConfig::setCustom1));
        f.add(text("custom2", "Поле компании 2", SECTION_CUSTOM, 255, null,
                ServerConfig::getCustom2, ServerConfig::setCustom2));
        f.add(text("custom3", "Поле компании 3", SECTION_CUSTOM, 255, null,
                ServerConfig::getCustom3, ServerConfig::setCustom3));
        return f;
    }

    /** Числовое поле, которое в {@link ServerConfig} хранится строкой ({@code iconSize}). */
    private static Field numberText(String key, String label, String section, int min, int max, String hint,
                                    Function<ServerConfig, String> getter,
                                    BiConsumer<ServerConfig, String> setter) {
        return new Field(key, label, section, Type.INT, false, false, min, max, null,
                List.of(), null, hint,
                target -> {
                    String v = getter.apply(target);
                    return (v == null || v.isBlank()) ? null : v.trim();
                },
                setter);
    }

    // ============================ Валидация ============================

    /**
     * Проверка значения для ключа профиля (недоверенный ввод — {@code 04-security-mdm.md} §2).
     *
     * @return {@code null}, если значение допустимо; иначе — причина отказа словами
     *         (панель покажет её как {@code 400}: администратор должен понять, что не так)
     */
    public static String validate(String key, String raw) {
        Optional<Field> found = find(key);
        if (found.isEmpty()) {
            return "Неизвестное поле профиля: " + key;
        }
        // Пустое значение — это не ошибка, а снятие переопределения (ключ в профиль не пишется).
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Field field = found.get();
        String value = raw.trim();

        switch (field.type()) {
            case BOOL -> {
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    return "Поле «" + field.label() + "»: ожидается true или false";
                }
            }
            case INT -> {
                int number;
                try {
                    number = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    return "Поле «" + field.label() + "»: ожидается целое число";
                }
                if (field.min() != null && number < field.min()) {
                    return "Поле «" + field.label() + "»: минимум " + field.min();
                }
                if (field.max() != null && number > field.max()) {
                    return "Поле «" + field.label() + "»: максимум " + field.max();
                }
            }
            case ENUM -> {
                boolean known = field.allowed().stream().anyMatch(a -> a.equalsIgnoreCase(value));
                if (!known) {
                    return "Поле «" + field.label() + "»: допустимые значения — "
                            + String.join(", ", field.allowed());
                }
            }
            case STRING -> {
                if (field.maxLength() != null
                        && value.codePointCount(0, value.length()) > field.maxLength()) {
                    return "Поле «" + field.label() + "»: слишком длинное (максимум "
                            + field.maxLength() + " символов)";
                }
                if (value.chars().anyMatch(Character::isISOControl)) {
                    return "Поле «" + field.label() + "»: содержит управляющие символы";
                }
                if (field.url() && !value.matches("^https?://\\S+$")) {
                    return "Поле «" + field.label() + "»: укажите полный адрес http:// или https://";
                }
                if (field.pattern() != null && !value.matches(field.pattern())) {
                    return "Поле «" + field.label() + "»: "
                            + (field.hint() != null ? field.hint() : "неверный формат значения");
                }
            }
        }
        return null;
    }

    /**
     * Приводит значение к каноническому виду перед записью: обрезка пробелов, нижний регистр для
     * {@code true/false} и точная форма значения из списка для полей-выборов (чтобы устройство
     * получало ровно то, что ожидает клиент).
     */
    public static String normalize(String key, String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        Optional<Field> found = find(key);
        if (found.isEmpty()) {
            return value;
        }
        Field field = found.get();
        return switch (field.type()) {
            case BOOL -> value.toLowerCase(Locale.ROOT);
            case ENUM -> field.allowed().stream()
                    .filter(a -> a.equalsIgnoreCase(value))
                    .findFirst()
                    .orElse(value);
            default -> value;
        };
    }




}
