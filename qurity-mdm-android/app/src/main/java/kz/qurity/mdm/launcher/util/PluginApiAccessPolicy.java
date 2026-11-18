package kz.qurity.mdm.launcher.util;

/**
 * Политика доступа к AIDL-API плагинов ({@code PluginApiService}, техдолг №30).
 *
 * <p><b>Проблема, которую решает класс.</b> {@code PluginApiService} объявлен
 * {@code android:exported="true"} — и обязан остаться экспортированным: сторонние
 * приложения подключаются к нему неявным интентом
 * ({@code kz.qurity.mdm.action.Connect} + {@code setPackage(Const.PACKAGE)}).
 * При этом методы API принимают {@code packageId} <b>аргументом</b>, и сервис его
 * не проверял. Значит любое приложение на устройстве могло вызвать
 * {@code setAppPreference("<чужой пакет>", attr, value)} и записать настройки
 * за другое приложение (например, подменить приложению прокси-URL, а через
 * {@code log(...)} — приписать ему записи в журнале панели).
 *
 * <p><b>Почему нельзя просто закрыть сервис permission'ом.</b> Проверено на реальном
 * парке ({@code RF8N90KMN9J}, 2026-11-18): потребители API
 * ({@code kz.qurity.shumomer}, {@code kz.qurity.qinfonit}, {@code kz.qrity.m3})
 * подписаны <b>другими</b> сертификатами, чем лаунчер
 * (лаунчер {@code c8a2e9bc…}, потребители {@code 6792d5a8…} / {@code ec33ae88…}).
 * Поэтому {@code android:protectionLevel="signature"} отсечёт весь парк, а
 * объявленный permission с {@code protectionLevel="normal"} — тоже: уже
 * установленные приложения его не запрашивают и получат {@code SecurityException}
 * при {@code bindService}. Единственный совместимый вариант — проверка на уровне
 * вызова, а не на уровне компонента.
 *
 * <p><b>Правило.</b> Вызов, действующий «от имени» пакета, разрешён, только если
 * этот пакет принадлежит UID вызывающего. Легитимные потребители передают
 * {@code context.getPackageName()}, поэтому для них проверка не меняет ничего —
 * она невидима и не требует обновления развёрнутых приложений. Это защита в глубину:
 * компонент остаётся публичным (так задумано SDK), но распоряжаться чужим именем
 * больше нельзя.
 *
 * <p>Логика вынесена в чистые функции (паттерн {@code FileAccessPolicy}), чтобы
 * проверяться unit-тестами без Android-runtime.
 */
public final class PluginApiAccessPolicy {

    private PluginApiAccessPolicy() {
        // утилитный класс
    }

    /**
     * Может ли вызов от {@code callingUid} действовать от имени {@code packageId}.
     *
     * @param callingUid UID вызывающего процесса ({@code Binder.getCallingUid()})
     * @param ownUid     UID нашего процесса ({@code Process.myUid()}) — вызов «изнутри» разрешён
     * @param packageId  пакет, от имени которого просят выполнить операцию
     * @param packageOwnedByCallerUid принадлежит ли этот пакет UID вызывающего
     * @return {@code true} — можно выполнять операцию
     */
    public static boolean canActForPackage(int callingUid, int ownUid, String packageId,
                                          boolean packageOwnedByCallerUid) {
        // Пустой packageId отвергаем: за ним нельзя проверить владельца,
        // а ключ настройки строится как packageId + "." + attr — пустая основа
        // смешала бы настройки разных приложений.
        if (packageId == null || packageId.trim().isEmpty()) {
            return false;
        }
        // Вызов из нашего же процесса (не из Binder-транзакции чужого приложения).
        if (callingUid == ownUid) {
            return true;
        }
        return packageOwnedByCallerUid;
    }

    /**
     * Есть ли {@code packageId} среди пакетов, принадлежащих UID.
     *
     * <p>Uid может владеть несколькими пакетами ({@code android:sharedUserId}) —
     * поэтому сравниваем со всем списком, а не с одним именем.
     */
    public static boolean ownsPackage(String[] packagesForUid, String packageId) {
        if (packageId == null || packagesForUid == null) {
            return false;
        }
        for (String pkg : packagesForUid) {
            if (packageId.equals(pkg)) {
                return true;
            }
        }
        return false;
    }
}
