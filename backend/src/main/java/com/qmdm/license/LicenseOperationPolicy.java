package com.qmdm.license;

import java.util.Locale;

/**
 * Политика допустимых операций HTTP при блокирующем состоянии лицензии
 * (решение владельца: при недействительной/истёкшей лицензии панель остаётся
 * <b>только для чтения</b>, а единственная разрешённая команда устройству —
 * <b>factory reset</b>).
 *
 * <p><b>Почему «GET разрешён целиком».</b> Чтение не несёт управления, но нужно
 * администратору, чтобы выгрузить отчёты и <i>починить лицензию</i>. Плюс по GET
 * устройство забирает очередь команд ({@code /rest/notifications/device/{number}}),
 * то есть канал доставки factory reset остаётся живым.
 *
 * <p><b>Почему команда не отсеивается здесь.</b> Тип команды находится в теле запроса;
 * политика работает по методу/пути. Поэтому {@code POST /api/devices/{id}/commands}
 * пропускается фильтром, а усечение до {@code WIPE_DEVICE} выполняет
 * {@code DeviceService.sendCommand} (там тип известен).
 *
 * <p>Чистая функция — легко покрывается тестами.
 */
public final class LicenseOperationPolicy {

    private LicenseOperationPolicy() {
    }

    /**
     * Разрешён ли запрос при блокирующем состоянии лицензии.
     *
     * @param blocking включён ли режим блокировки
     * @param method   HTTP-метод
     * @param path     путь запроса (без query)
     */
    public static boolean isAllowed(boolean blocking, String method, String path) {
        if (!blocking) {
            return true;
        }
        if (method == null || path == null) {
            return true;
        }
        // Политика касается только контуров панели и устройств.
        if (!path.startsWith("/api/") && !path.startsWith("/rest/")) {
            return true;
        }

        String m = method.toUpperCase(Locale.ROOT);

        // Чтение всегда разрешено.
        if ("GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m)) {
            return true;
        }
        // Аутентификация и сама страница лицензии (чтобы можно было войти и загрузить новую лицензию).
        if (path.startsWith("/api/auth/")) {
            return true;
        }
        if (path.equals("/api/license") || path.startsWith("/api/license/")) {
            return true;
        }
        // SSE-тикет (POST, но операция только на чтение: открывает поток событий).
        if (path.equals("/api/events/ticket")) {
            return true;
        }
        // Отправка команды: фильтр пропускает, тип ограничивает DeviceService (только WIPE_DEVICE).
        if ("POST".equals(m) && isDeviceCommandPath(path)) {
            return true;
        }
        // Подтверждение factory reset самим устройством (иначе мы не узнаем о выполнении).
        if (path.startsWith("/rest/plugins/devicereset/public/")) {
            return true;
        }
        return false;
    }

    /** Соответствует ли путь отправке команды устройству ({@code /api/devices/{deviceId}/commands}). */
    public static boolean isDeviceCommandPath(String path) {
        return path != null && path.matches("^/api/devices/[^/]+/commands$");
    }
}
