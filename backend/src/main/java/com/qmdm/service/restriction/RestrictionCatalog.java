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
 * <p><b>Уровни API</b> ({@code minApi}) — подсказка панели и клиента: платформа игнорирует
 * ограничение на более старом API. Значения констант и их уровни подтверждаются через
 * {@code javap} по {@code android.jar} (принятая в проекте практика).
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

    private static final List<Restriction> ALL;
    private static final Map<String, Restriction> BY_VALUE;

    static {
        List<Restriction> list = new ArrayList<>();

        // ---- Сеть и связь ----
        add(list, "no_config_wifi", "Запретить изменение настроек Wi-Fi", Group.NETWORK, 18, false);
        add(list, "no_config_bluetooth", "Запретить изменение настроек Bluetooth", Group.NETWORK, 18, false);
        add(list, "no_config_mobile_networks", "Запретить изменение мобильных сетей", Group.NETWORK, 23, false);
        add(list, "no_config_tethering", "Запретить точку доступа и USB-модем", Group.NETWORK, 21, false);
        add(list, "no_config_vpn", "Запретить изменение настроек VPN", Group.NETWORK, 19, false);
        add(list, "no_config_private_dns", "Запретить изменение Private DNS", Group.NETWORK, 29, false);
        add(list, "no_bluetooth", "Полностью отключить Bluetooth", Group.NETWORK, 28, false);
        add(list, "no_data_roaming", "Запретить передачу данных в роуминге", Group.NETWORK, 28, false);
        add(list, "no_airplane_mode", "Запретить включение режима «самолёт»", Group.NETWORK, 28, false);

        // ---- Приложения ----
        add(list, "no_install_apps", "Запретить установку приложений", Group.APPS, 21, true);
        add(list, "no_uninstall_apps", "Запретить удаление приложений", Group.APPS, 21, true);
        add(list, "no_install_unknown_sources", "Запретить установку из неизвестных источников", Group.APPS, 21, false);
        add(list, "no_install_unknown_sources_globally", "Запретить установку из неизвестных источников (все пользователи)", Group.APPS, 29, false);
        add(list, "no_apps_control", "Запретить управление приложениями (очистка данных, остановка)", Group.APPS, 21, false);

        // ---- Учётные записи ----
        add(list, "no_add_user", "Запретить добавление пользователей", Group.ACCOUNTS, 21, false);
        add(list, "no_add_managed_profile", "Запретить добавление рабочего профиля", Group.ACCOUNTS, 24, false);
        add(list, "no_modify_accounts", "Запретить изменение учётных записей", Group.ACCOUNTS, 18, false);

        // ---- Устройство и сброс ----
        // Все ограничения этого блока управляются чекбоксами панели напрямую (V42):
        // usbStorage (панельный тумблер) разделён на no_physical_media + no_usb_file_transfer,
        // no_safe_boot стал управляемым (раньше блокировался безусловно на клиенте).
        add(list, "no_factory_reset", "Запретить сброс к заводским настройкам", Group.DEVICE, 22, true);
        add(list, "no_network_reset", "Запретить сброс настроек сети", Group.DEVICE, 22, false);
        add(list, "no_safe_boot", "Запретить безопасный режим", Group.DEVICE, 21, false);
        add(list, "no_physical_media", "Запретить физические носители (SD/USB)", Group.DEVICE, 21, false);
        add(list, "no_usb_file_transfer", "Запретить передачу файлов по USB", Group.DEVICE, 21, false);
        add(list, "no_debugging_features", "Запретить отладку по USB", Group.DEVICE, 23, false);
        add(list, "no_create_windows", "Запретить окна поверх других приложений", Group.DEVICE, 23, true);

        // ---- Приватность и датчики ----
        add(list, "no_share_location", "Запретить передачу геолокации приложениям", Group.PRIVACY, 18, false);
        add(list, "no_config_location", "Запретить переключение геолокации", Group.PRIVACY, 30, true);
        add(list, "no_camera", "Запретить камеру", Group.PRIVACY, 30, false);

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
            } else if (isValidKey(trimmed)) {
                canonical.add(trimmed.toLowerCase(Locale.ROOT));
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
            if (!trimmed.isEmpty() && find(trimmed) == null && isValidKey(trimmed)) {
                unknown.add(trimmed);
            }
        }
        return unknown;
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

