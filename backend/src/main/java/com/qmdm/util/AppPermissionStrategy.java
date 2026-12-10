package com.qmdm.util;

import java.util.Locale;

/**
 * Перевод стратегии «Разрешения для других приложений» между двумя словарями.
 *
 * <p><b>Зачем это отдельный класс.</b> Панель (контур {@code /api/**}) и Android-клиент
 * (контур {@code /rest/**}) исторически используют <b>разные</b> значения одного и того же
 * поля {@code appPermissions}:
 *
 * <ul>
 *   <li>панель ({@code ConfigurationForm.tsx}) пишет {@code auto_all} / {@code auto_ask_location}
 *       / {@code auto_deny_location} / {@code ask_user};</li>
 *   <li>клиент ({@code ServerConfig.APP_PERMISSIONS_*}) понимает {@code asklocation} /
 *       {@code denylocation} / {@code askall}, а «выдать всё» кодирует <b>отсутствием</b>
 *       значения (по умолчанию — {@code null}).</li>
 * </ul>
 *
 * <p>Раньше значения передавались «как есть», поэтому ни одна ветка клиента не совпадала,
 * и стратегия <b>всегда</b> вырождалась в «выдать всё» (логика клиента падала в дефолты
 * {@code PERMISSION_GRANT_STATE_GRANTED}): настройки «Спрашивать пользователя» и
 * «запрашивать/отклонять локацию» не действовали. Перевод выполняется на сервере —
 * на единственной точке сборки контура устройства ({@code ServerConfigMapper}),
 * поэтому коды {@code /api/**} и {@code /rest/**} остаются неизменными и обратная
 * совместимость не ломается.
 *
 * <p>Класс — чистая функция (без Spring и Android), покрыт JVM-тестами
 * ({@link com.qmdm.util.AppPermissionStrategy} / {@code AppPermissionStrategyTest}).
 */
public final class AppPermissionStrategy {

    /** Панель ({@code /api/**}): «Авто: все разрешения». */
    public static final String PANEL_AUTO_ALL = "auto_all";
    /** Панель ({@code /api/**}): «Авто: все, запрашивать локацию». */
    public static final String PANEL_AUTO_ASK_LOCATION = "auto_ask_location";
    /** Панель ({@code /api/**}): «Авто: все, отклонять локацию». */
    public static final String PANEL_AUTO_DENY_LOCATION = "auto_deny_location";
    /** Панель ({@code /api/**}): «Спрашивать пользователя». */
    public static final String PANEL_ASK_USER = "ask_user";

    /** Устройство ({@code /rest/**}): значение клиента ({@code ServerConfig.APP_PERMISSIONS_ASK_LOCATION}). */
    public static final String DEVICE_ASK_LOCATION = "asklocation";
    /** Устройство ({@code /rest/**}): значение клиента ({@code ServerConfig.APP_PERMISSIONS_DENY_LOCATION}). */
    public static final String DEVICE_DENY_LOCATION = "denylocation";
    /** Устройство ({@code /rest/**}): значение клиента ({@code ServerConfig.APP_PERMISSIONS_ASK_ALL}). */
    public static final String DEVICE_ASK_ALL = "askall";

    private AppPermissionStrategy() {
    }

    /**
     * Значение панели → значение, которое понимает Android-клиент.
     *
     * <p>Возвращает {@code null} для «выдать всё» — это документированный дефолт клиента
     * («default (null) app permission strategy is 'Grant all'»). Так же трактуется пустое и
     * неизвестное значение: клиент в любом случае свёл бы его к «выдать всё», а явный
     * {@code null} не тащит мусор в контракт {@code /rest/**}.
     *
     * <p>Значения, уже приведённые к словарю устройства (конфигурации прежней панели либо импорт),
     * проходят <b>как есть</b> — обратная совместимость.
     *
     * @param rawValue значение из {@code configurations.app_permissions} (может быть {@code null})
     * @return {@code null} («выдать всё»), {@code "asklocation"}, {@code "denylocation"} или {@code "askall"}
     */
    public static String toDeviceValue(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        String value = rawValue.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case PANEL_AUTO_ALL:
                // «Авто: все разрешения» = «выдать всё»; у клиента это состояние по умолчанию
                // (любое незнакомое/пустое значение) — отдаём null, а не строку.
                return null;
            case PANEL_AUTO_ASK_LOCATION:
                return DEVICE_ASK_LOCATION;
            case PANEL_AUTO_DENY_LOCATION:
                return DEVICE_DENY_LOCATION;
            case PANEL_ASK_USER:
                return DEVICE_ASK_ALL;
            // Уже словарь устройства (старая панель / импортированная конфигурация) — как есть.
            case DEVICE_ASK_LOCATION:
            case DEVICE_DENY_LOCATION:
            case DEVICE_ASK_ALL:
                return value;
            default:
                // Пустое и неизвестное — безопасный дефолт «выдать всё» (поведение клиента).
                return null;
        }
    }
}
