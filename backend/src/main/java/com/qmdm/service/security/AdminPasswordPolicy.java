package com.qmdm.service.security;

import org.apache.commons.codec.digest.DigestUtils;

/**
 * Производный (офлайн) пароль администратора клиента — <b>чистая логика</b>, 1:1 с клиентским
 * {@code kz.qurity.mdm.launcher.helper.AdminPasswordManager.deriveDefault(String)}
 * (см. {@code .clinerules/01-android-client.md} §2.22).
 *
 * <p><b>Зачем дублируется на сервере.</b> Панель должна показать администратору значение, которое
 * сработает на устройстве, когда в конфигурации не задан онлайн-пароль. Значение <b>не является
 * секретом</b> (алгоритм лежит в APK, значение выводимо из серийного номера, который панель и так
 * показывает в снимке {@code info}), но это доступ к админ-панели устройства — поэтому эндпоинт
 * ограничен правом {@code device:write} и аудируется ({@code .clinerules/04-security-mdm.md} §6/§7).
 *
 * <p><b>Паритет обязателен.</b> Изменение алгоритма на клиенте требует синхронной правки здесь:
 * тест {@code AdminPasswordPolicyTest} фиксирует общие векторы (в т.ч. {@code RF8N90KMN9J → 597853}).
 * Иначе панель показала бы администратору число, которым на устройство не войти.
 */
public final class AdminPasswordPolicy {

    /** Длина производного пароля (совпадает с клиентом: {@code AdminPasswordManager.DEFAULT_LENGTH}). */
    public static final int DEFAULT_LENGTH = 6;

    /** Соль производного пароля — не секрет, только «разделитель домена» (та же, что на клиенте). */
    private static final String DERIVE_SALT = "QMDM-ADMIN-OFFLINE-V1:";

    /** Значение, которое клиент трактует как «серийный номер не получен». */
    private static final String UNKNOWN = "unknown";

    private AdminPasswordPolicy() {
        // утилитный класс
    }

    /** Источник identity для производного пароля. */
    public enum IdentitySource {
        SERIAL, IMEI, DEVICE_ID, NONE
    }

    /** Выбранная identity: источник + значение. */
    public static final class Identity {
        public final IdentitySource source;
        public final String value;

        Identity(IdentitySource source, String value) {
            this.source = source;
            this.value = value;
        }

        /** Пригодна ли identity для вычисления (источник задан и значение непустое). */
        public boolean isPresent() {
            return source != IdentitySource.NONE && value != null && !value.isBlank();
        }
    }

    /**
     * Первое «пригодное» значение (непустое и не {@code "unknown"}).
     * Панель предпочитает данные, сообщённые устройством ({@code info}), значениям из {@code properties}.
     */
    public static String firstUsable(String primary, String secondary) {
        if (isUsable(primary)) {
            return primary.trim();
        }
        if (isUsable(secondary)) {
            return secondary.trim();
        }
        return null;
    }

    /**
     * Порядок как на клиенте ({@code AdminPasswordManager.resolveIdentity}):
     * serial → IMEI → deviceId. Первое непустое («unknown» пропускается).
     */
    public static Identity resolveIdentity(String serial, String imei, String deviceId) {
        if (isUsable(serial)) {
            return new Identity(IdentitySource.SERIAL, serial.trim());
        }
        if (isUsable(imei)) {
            return new Identity(IdentitySource.IMEI, imei.trim());
        }
        if (isUsable(deviceId)) {
            return new Identity(IdentitySource.DEVICE_ID, deviceId.trim());
        }
        return new Identity(IdentitySource.NONE, null);
    }

    /**
     * Производный пароль: последние {@link #DEFAULT_LENGTH} цифр identity. Если цифр меньше —
     * значение детерминированно добивается цифрами SHA-256 от соли и identity (результат всегда
     * существует и одинаков на одном и том же устройстве).
     *
     * @param identity идентификатор устройства (serial / IMEI / deviceId)
     * @return строка из {@link #DEFAULT_LENGTH} цифр (никогда не {@code null})
     */
    public static String deriveDefault(String identity) {
        String src = identity == null ? "" : identity.trim();
        String digits = src.replaceAll("\\D", "");
        if (digits.length() >= DEFAULT_LENGTH) {
            return digits.substring(digits.length() - DEFAULT_LENGTH);
        }
        // Мало цифр: добиваем детерминированно из хеша всего идентификатора.
        String hashDigits = DigestUtils.sha256Hex(DERIVE_SALT + src).replaceAll("\\D", "");
        String combined = digits + hashDigits;
        if (combined.length() < DEFAULT_LENGTH) {
            StringBuilder sb = new StringBuilder(combined);
            while (sb.length() < DEFAULT_LENGTH) {
                sb.append('0');
            }
            combined = sb.toString();
        }
        return combined.substring(combined.length() - DEFAULT_LENGTH);
    }

    private static boolean isUsable(String value) {
        return value != null && !value.isBlank() && !UNKNOWN.equalsIgnoreCase(value.trim());
    }
}
