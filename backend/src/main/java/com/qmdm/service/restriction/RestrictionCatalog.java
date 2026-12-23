package com.qmdm.service.restriction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Каталог поддерживаемых ограничений устройства (Android {@code UserManager.DISALLOW_*}).
 *
 * <p>Ограничения передаются в конфигурации одним CSV-полем {@code restrictions} и применяются
 * на устройстве через {@code DevicePolicyManager.addUserRestriction} (см. клиент:
 * {@code Utils.lockUserRestrictions} / {@code RestrictionPolicy}). До появления каталога
 * панель отдавала «сырую» строку без проверки: опечатка или несуществующее имя молча
 * игнорировались, и ограничение не включалось — дефект, невидимый ни в панели, ни в логах
 * ({@code 04-security-mdm.md} §2).
 *
 * <p>Класс <b>чистый</b>: без Spring и Android-зависимостей, проверяется JVM-тестом.
 * Он отвечает ровно за две вещи: <b>канонический набор</b> известных значений и
 * <b>нормализацию</b> недоверенного ввода (обрезка, дедупликация, отсев неизвестных).
 *
 * <p><b>Значения</b> — строковые имена констант ({@code UserManager.DISALLOW_*.value()}),
 * например {@code "no_config_wifi"}. Именно эти строки уходят на устройство, поэтому
 * канонический вид берётся из этого каталога, а не из ввода администратора.
 *
 * <p><b>Инвариант значений (дефект 2026-12-19).</b> Значение записи обязано быть <b>точно равно</b>
 * строке платформенной константы: платформа проверяет ограничения по строке, и «похожее» имя
 * молча ничего не делает. Три значения были написаны «по памяти» и на устройстве не действовали
 * ({@code no_config_private_dns}, {@code no_apps_control}, {@code no_camera}); способ проверки —
 * сверка множеств с {@code javap -constants} по {@code android.jar} целевого API, разбор —
 * {@code memory-bank/plan-samsung-debloat.md} §10. Уже сохранённые конфигурации приведены к
 * каноническим значениям Flyway-миграцией {@code V58__fix_user_restriction_keys.sql}.
 *
 * <p><b>Уровни API</b> ({@code minApi}) — подсказка панели и клиента: платформа игнорирует
 * ограничение на более старом API. Значения и уровни подтверждаются <b>первоисточниками</b>:
 * строки — {@code javap -constants} по {@code android.jar} целевого API, уровни —
 * {@code platforms/android-<N>/data/api-versions.xml} (атрибут {@code since} у поля
 * {@code android/os/UserManager}). Так найдено, что 13 из 27 уровней были написаны «по памяти»
 * и завышены (например, {@code no_install_apps} — 21 вместо 18, {@code no_config_location} — 30
 * вместо 28): панель показывала администратору неверный «Android N+», хотя ограничение
 * действует и на более старых API. Сверка с платформой — обязательный шаг при добавлении записи.
 */
public final class RestrictionCatalog {

    /** Группы каталога — для группировки в панели. */
    public enum Group {
        NETWORK("Сеть и связь"),
        APPS("Приложения"),
        ACCOUNTS("Учётные записи"),
        DEVICE("Устройство и сброс"),
        PRIVACY("Приватность и датчики");

        private final String label;

        Group(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /** Запись каталога: строковое значение, подпись, группа и признаки. */
    public static final class Restriction {
        private final String value;
        private final String label;
        private final Group group;
        private final int minApi;
        private final boolean dangerous;

        Restriction(String value, String label, Group group, int minApi, boolean dangerous) {
            this.value = value;
            this.label = label;
            this.group = group;
            this.minApi = minApi;
            this.dangerous = dangerous;
        }

        public String getValue() {
            return value;
        }

        public String getLabel() {
            return label;
        }

        public Group getGroup() {
            return group;
        }

        public int getMinApi() {
            return minApi;
        }

        /** Требует осознанного применения: влияет на работу MDM/оверлеев или ожидания админа. */
        public boolean isDangerous() {
            return dangerous;
        }
    }

    /** Формат ключа ограничения (как у строковых имён {@code UserManager.DISALLOW_*}). */
    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    /** Защитный предел числа ограничений в одной конфигурации (не даёт «залить» поле). */
    private static final int MAX_ENTRIES = 128;

    /**
     * «Легаси»-написания ограничений (дефект 2026-12-19): три значения были написаны «по памяти»
     * и не совпадали ни одной строке платформы, поэтому на устройстве ограничение не включалось.
     * Панель, собранная до фикса, всё ещё может прислать их — нормализация приводит такие значения
     * к каноническим. Та же замена выполняется для уже сохранённых данных миграцией
     * {@code V58__fix_user_restriction_keys.sql}.
     */
    private static final Map<String, String> LEGACY_ALIASES = Map.of(
            "no_config_private_dns", "disallow_config_private_dns",
            "no_apps_control", "no_control_apps",
            "no_camera", "disallow_camera_toggle");

    private static final List<Restriction> ALL;
    private static final Map<String, Restriction> BY_VALUE;

    static {
        List<Restriction> list = new ArrayList<>();

        // ---- Сеть и связь ----
        add(list, "no_config_wifi", "Запретить изменение настроек Wi-Fi", Group.NETWORK, 18, false);
        add(list, "no_change_wifi_state", "Запретить включение и выключение Wi-Fi", Group.NETWORK, 33, false);
        add(list, "no_add_wifi_config", "Запретить добавление сетей Wi-Fi", Group.NETWORK, 33, false);
        add(list, "no_wifi_direct", "Запретить Wi-Fi Direct", Group.NETWORK, 33, false);
        add(list, "no_config_bluetooth", "Запретить изменение настроек Bluetooth", Group.NETWORK, 18, false);
        add(list, "no_bluetooth_sharing", "Запретить передачу файлов по Bluetooth", Group.NETWORK, 26, false);
        add(list, "no_outgoing_beam", "Запретить передачу через Android Beam (NFC)", Group.NETWORK, 22, false);
        add(list, "no_config_mobile_networks", "Запретить изменение мобильных сетей", Group.NETWORK, 21, false);
        add(list, "no_config_tethering", "Запретить точку доступа и USB-модем", Group.NETWORK, 21, false);
        add(list, "no_wifi_tethering", "Запретить Wi-Fi точку доступа", Group.NETWORK, 33, false);
        add(list, "no_config_vpn", "Запретить изменение настроек VPN", Group.NETWORK, 21, false);
        add(list, "disallow_config_private_dns", "Запретить изменение Private DNS", Group.NETWORK, 29, false);
        add(list, "no_bluetooth", "Полностью отключить Bluetooth", Group.NETWORK, 26, false);
        add(list, "no_data_roaming", "Запретить передачу данных в роуминге", Group.NETWORK, 24, false);
        add(list, "no_airplane_mode", "Запретить включение режима «самолёт»", Group.NETWORK, 28, false);
        add(list, "no_cellular_2g", "Запретить сети 2G", Group.NETWORK, 34, false);
        add(list, "no_config_cell_broadcasts", "Запретить изменение настроек сотовых broadcast-сообщений", Group.NETWORK, 21, false);

        // ---- Приложения ----
        add(list, "no_install_apps", "Запретить установку приложений", Group.APPS, 18, true);
        add(list, "no_uninstall_apps", "Запретить удаление приложений", Group.APPS, 18, true);
        add(list, "no_install_unknown_sources", "Запретить установку из неизвестных источников", Group.APPS, 18, false);
        add(list, "no_install_unknown_sources_globally", "Запретить установку из неизвестных источников (все пользователи)", Group.APPS, 29, false);
        add(list, "no_control_apps", "Запретить управление приложениями (очистка данных, остановка)", Group.APPS, 21, false);
        add(list, "no_config_default_apps", "Запретить смену приложений по умолчанию", Group.APPS, 34, false);
        add(list, "no_autofill", "Запретить автозаполнение", Group.APPS, 26, false);

        // ---- Учётные записи ----
        add(list, "no_add_user", "Запретить добавление пользователей", Group.ACCOUNTS, 21, false);
        add(list, "no_remove_user", "Запретить удаление пользователей", Group.ACCOUNTS, 18, false);
        add(list, "no_add_managed_profile", "Запретить добавление рабочего профиля", Group.ACCOUNTS, 26, false);
        add(list, "no_remove_managed_profile", "Запретить удаление рабочего профиля", Group.ACCOUNTS, 26, false);
        add(list, "no_modify_accounts", "Запретить изменение учётных записей", Group.ACCOUNTS, 18, false);
        add(list, "no_user_switch", "Запретить переключение пользователей", Group.ACCOUNTS, 28, false);

        // ---- Устройство и сброс ----
        // Все ограничения этого блока управляются чекбоксами панели напрямую (V42):
        // usbStorage (панельный тумблер) разделён на no_physical_media + no_usb_file_transfer,
        // no_safe_boot стал управляемым (раньше блокировался безусловно на клиенте).
        add(list, "no_factory_reset", "Запретить сброс к заводским настройкам", Group.DEVICE, 21, true);
        add(list, "no_network_reset", "Запретить сброс настроек сети", Group.DEVICE, 23, false);
        add(list, "no_safe_boot", "Запретить безопасный режим", Group.DEVICE, 23, false);
        add(list, "no_physical_media", "Запретить физические носители (SD/USB)", Group.DEVICE, 21, false);
        add(list, "no_usb_file_transfer", "Запретить передачу файлов по USB", Group.DEVICE, 18, false);
        add(list, "no_debugging_features", "Запретить отладку по USB", Group.DEVICE, 21, false);
        add(list, "no_create_windows", "Запретить окна поверх других приложений", Group.DEVICE, 21, true);
        add(list, "no_system_error_dialogs", "Запретить системные диалоги об ошибках", Group.DEVICE, 28, false);
        add(list, "no_config_date_time", "Запретить изменение даты и времени", Group.DEVICE, 28, false);
        add(list, "no_config_locale", "Запретить изменение языка и региона", Group.DEVICE, 28, false);
        add(list, "no_config_credentials", "Запретить изменение учётных данных (сертификаты, VPN)", Group.DEVICE, 18, false);
        add(list, "no_set_wallpaper", "Запретить смену обоев", Group.DEVICE, 24, false);
        add(list, "no_printing", "Запретить печать", Group.DEVICE, 28, false);
        add(list, "no_ambient_display", "Запретить Always On Display", Group.DEVICE, 28, false);

        // ---- Приватность и датчики ----
        add(list, "no_share_location", "Запретить передачу геолокации приложениям", Group.PRIVACY, 18, false);
        add(list, "no_config_location", "Запретить переключение геолокации", Group.PRIVACY, 28, true);
        add(list, "disallow_camera_toggle", "Запретить камеру", Group.PRIVACY, 31, false);
        add(list, "disallow_microphone_toggle", "Запретить микрофон", Group.PRIVACY, 31, false);
        add(list, "no_unmute_microphone", "Микрофон нельзя включить (остаётся выключенным)", Group.PRIVACY, 21, false);

        // Осознанно НЕ включены в каталог (управляются отдельными методами клиента — иначе
        // политики конфликтовали бы: одна снимала бы ограничение, установленное другой):
        //   no_config_brightness     — Utils (яркость),
        //   no_config_screen_timeout — Utils.setScreenTimeoutPolicy,
        //   no_adjust_volume         — Utils (громкость).
        // Также не входят профильные/нишевые ключи (cross_profile_*, share_into_managed_profile,
        // add_private_profile, set_user_icon, fun, unified_password, content_capture/suggestions,
        // assist_content, grant_admin, sim_globally, NFC/UWB/Thread-радио) — их можно задать
        // режимом «Дополнительно», там они проходят как well-formed ключи. Осознанно не курируем
        // и полный запрет связи (no_sms, no_outgoing_calls): для киоска это решается per-парк,
        // а массовый чекбокс слишком легко выключить «на всякий случай».

        ALL = Collections.unmodifiableList(list);

        Map<String, Restriction> map = new LinkedHashMap<>();
        for (Restriction r : ALL) {
            map.put(r.getValue(), r);
        }
        BY_VALUE = Collections.unmodifiableMap(map);
    }

    private RestrictionCatalog() {
    }

    private static void add(List<Restriction> list, String value, String label, Group group,
                            int minApi, boolean dangerous) {
        list.add(new Restriction(value, label, group, minApi, dangerous));
    }

    /**
     * Ограничения, из которых складывается «Блокировка USB диска» (V42): панельный тумблер
     * {@code usbStorage} разделён на два независимых ограничения каталога. Наличие любого из
     * них означает, что USB-накопители/передача файлов запрещены.
     */
    private static final List<String> USB_STORAGE_KEYS =
            List.of("no_usb_file_transfer", "no_physical_media");

    /**
     * Блокирует ли набор ограничений USB-накопители (для обратной совместимости поля
     * {@code usbStorage}: старые клиенты читают его и применяют оба ограничения парой, а
     * compliance берёт из него состояние {@code usbStorageBlocked}).
     */
    public static boolean blocksUsbStorage(String csv) {
        List<String> values = normalizeValues(csv);
        for (String value : values) {
            if (USB_STORAGE_KEYS.contains(value)) {
                return true;
            }
        }
        return false;
    }

    /** Полный каталог (в порядке объявления, сгруппированный). */
    public static List<Restriction> all() {
        return ALL;
    }

    /** Запись по значению или {@code null}, если значение неизвестно (регистр и пробелы не значимы). */
    public static Restriction find(String value) {
        if (value == null) {
            return null;
        }
        return BY_VALUE.get(value.trim().toLowerCase(Locale.ROOT));
    }

    /** Является ли значение известным ограничением каталога. */
    public static boolean isKnown(String value) {
        return find(value) != null;
    }

    /**
     * Канонические значения из CSV: обрезка, дедупликация (порядок первого появления),
     * приведение известных значений к каноническому виду каталога.
     *
     * <p>Значения вне каталога, но <b>корректного формата</b> ключа ограничения
     * ({@link #isValidKey}) сохраняются как есть — это forward-compat: платформа развивается,
     * а режим «Дополнительно» в панели позволяет задать ключ, которого ещё нет в курированном
     * списке. Отбрасывается только невалидный формат (иначе ограничение молча не применилось
     * бы на устройстве, а администратор не узнал бы причину).
     *
     * <p><b>«Легаси»-написания</b> ({@link #LEGACY_ALIASES}, дефект 2026-12-19) «как есть»
     * <b>не</b> сохраняются, а приводятся к каноническим значениям: они заведомо не работают
     * на устройстве, а панель, собранная до фикса, всё ещё может их прислать.
     */
    public static List<String> normalizeValues(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> canonical = new LinkedHashSet<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Restriction r = find(trimmed);
            if (r != null) {
                canonical.add(r.getValue());
            } else {
                String alias = LEGACY_ALIASES.get(trimmed.toLowerCase(Locale.ROOT));
                if (alias != null) {
                    canonical.add(alias);
                } else if (isValidKey(trimmed)) {
                    canonical.add(trimmed.toLowerCase(Locale.ROOT));
                }
            }
            if (canonical.size() >= MAX_ENTRIES) {
                break;
            }
        }
        return new ArrayList<>(canonical);
    }

    /** Значения корректного формата, но отсутствующие в каталоге (диагностика — без самих значений). */
    public static List<String> unknownValues(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> unknown = new ArrayList<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty() && find(trimmed) == null && !isLegacyAlias(trimmed)
                    && isValidKey(trimmed)) {
                unknown.add(trimmed);
            }
        }
        return unknown;
    }

    /** «Легаси»-написания в CSV (приводятся к каноническим при нормализации; для диагностики). */
    public static List<String> legacyValues(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> legacy = new ArrayList<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty() && isLegacyAlias(trimmed)) {
                legacy.add(trimmed.toLowerCase(Locale.ROOT));
            }
        }
        return legacy;
    }

    /** Известное «легаси»-написание ограничения (см. {@link #LEGACY_ALIASES}). */
    private static boolean isLegacyAlias(String value) {
        return value != null && LEGACY_ALIASES.containsKey(value.trim().toLowerCase(Locale.ROOT));
    }

    /** Токены невалидного формата (отбрасываются при нормализации; для диагностического лога). */
    public static List<String> rejectedValues(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> rejected = new ArrayList<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty() && !isValidKey(trimmed)) {
                rejected.add(trimmed);
            }
        }
        return rejected;
    }

    /** Совпадает ли значение с форматом ключа ограничения ({@code ^[a-z][a-z0-9_]{0,63}$}). */
    public static boolean isValidKey(String value) {
        return value != null && KEY_PATTERN.matcher(value.trim().toLowerCase(Locale.ROOT)).matches();
    }

    /**
     * Нормализованный CSV или {@code null}, если после нормализации ничего не осталось
     * (пустая строка в БД не создаётся).
     */
    public static String normalize(String csv) {
        List<String> values = normalizeValues(csv);
        return values.isEmpty() ? null : String.join(",", values);
    }
}

