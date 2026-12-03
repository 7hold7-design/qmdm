/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Правило применения точек доступа (APN) как override APN (миграция V39).
 *
 * <p><b>Зачем отдельный класс, а не логика «в сервисе».</b> Сравнение «что уже есть на
 * устройстве / что надо изменить» — единственное место, где ошибка приводит к тихой
 * поломке мобильной связи или к бессмысленной перезаписи системных записей на каждой
 * синхронизации. Логика чистая (никаких Android-типов), поэтому покрыта JVM-тестами:
 * {@code ApnPolicyTest}.
 *
 * <p><b>Секреты.</b> Пароль APN участвует только в виде хеша подписи
 * ({@link #hashSecret(String)}): сам пароль ни в подписи, ни в логах не появляется
 * ({@code 04-security-mdm.md} §1.2).
 *
 * <p><b>Почему подпись, а не «обновляем всегда».</b> {@code updateOverrideApn} перезаписывает
 * системную запись точки доступа. При синхронизации конфигурации (а она идёт при каждом
 * подключении) это означало бы постоянные обращения к {@code system_server} без изменений —
 * тот же класс дефекта, что был найден с CA-сертификатами (дефект №40).
 */
public final class ApnPolicy {

    /** Предел битовых масок типов APN / типов сети ({@code TelephonyManager.TYPE_*} / {@code NETWORK_TYPE_*}). */
    public static final int BITMASK_LIMIT = 0xFFFF;

    /** {@code TelephonyManager.TYPE_DEFAULT} — «данные». */
    public static final int TYPE_DEFAULT = 1;

    /** {@code ApnSetting.AUTH_TYPE_NONE}. */
    public static final int AUTH_NONE = 0;

    /** {@code ApnSetting.AUTH_TYPE_PAP_OR_CHAP} — максимальный применяемый тип авторизации. */
    public static final int AUTH_PAP_OR_CHAP = 3;

    /** {@code ApnSetting.PROTOCOL_IP}. */
    public static final int PROTOCOL_IP = 0;

    /** {@code ApnSetting.PROTOCOL_IPV4V6} — максимальный применяемый протокол (PPP не поддерживаем). */
    public static final int PROTOCOL_IPV4V6 = 2;

    /** «Порт не задан» — именно это значение понимает {@code ApnSetting.Builder} по умолчанию. */
    public static final int PORT_UNSET = -1;

    /** Разделитель полей подписи: управляющий символ, не встречающийся в значениях APN. */
    private static final String SEP = "\u0001";

    private ApnPolicy() {
    }

    // ================= нормализация значений =================

    /** Пустое/пробельное значение — {@code null}. */
    public static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Годится ли запись для применения.
     *
     * <p>Android ({@code ApnSetting.Builder#build()}) требует непустыми и имя записи, и точку
     * доступа, поэтому запись «только с именем» применить нельзя — она пропускается с
     * предупреждением в лог (лучше явный пропуск одной записи, чем падение применения всех).
     */
    public static boolean isApplicable(String entryName, String apnName) {
        return trim(entryName) != null && trim(apnName) != null;
    }

    /**
     * Ключ сопоставления записи конфигурации с уже применённой на устройстве.
     *
     * <p>Сопоставление идёт по имени записи ({@code entryName}), а при его отсутствии — по
     * точке доступа. Ключ приводится к нижнему регистру: смена регистра в панели не должна
     * выглядеть как «другая запись» (иначе на устройстве копились бы дубликаты).
     */
    public static String key(String entryName, String apnName) {
        String name = trim(entryName) != null ? trim(entryName) : trim(apnName);
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    /** {@code operatorNumeric} = MCC + MNC (3 + 2/3 цифры), иначе {@code null}. */
    public static String operatorNumeric(String mcc, String mnc) {
        String mccValue = trim(mcc);
        String mncValue = trim(mnc);
        if (!isDigits(mccValue) || !isDigits(mncValue)) {
            return null;
        }
        if (mccValue.length() != 3 || (mncValue.length() != 2 && mncValue.length() != 3)) {
            return null;
        }
        return mccValue + mncValue;
    }

    /** Только цифры (непустая строка), иначе {@code false}. */
    public static boolean isDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Маска типов APN: неположительная/пустая приводится к {@code default}. */
    public static int apnTypeBitmask(Integer value) {
        if (value == null || value <= 0) {
            return TYPE_DEFAULT;
        }
        return value & BITMASK_LIMIT;
    }

    /** Тип авторизации в допустимом диапазоне, иначе {@code NONE}. */
    public static int authType(Integer value) {
        if (value == null || value < AUTH_NONE || value > AUTH_PAP_OR_CHAP) {
            return AUTH_NONE;
        }
        return value;
    }

    /** Протокол в допустимом диапазоне, иначе {@code IP}. */
    public static int protocol(Integer value) {
        if (value == null || value < PROTOCOL_IP || value > PROTOCOL_IPV4V6) {
            return PROTOCOL_IP;
        }
        return value;
    }

    /** Маска типов сети: неположительная/пустая — {@code 0} («без ограничения по типу сети»). */
    public static int networkTypeBitmask(Integer value) {
        if (value == null || value <= 0) {
            return 0;
        }
        return value & BITMASK_LIMIT;
    }

    /** Порт в диапазоне 1..65535, иначе {@link #PORT_UNSET}. */
    public static int port(Integer value) {
        if (value == null || value < 1 || value > 65535) {
            return PORT_UNSET;
        }
        return value;
    }

    /**
     * Хеш секрета (пароля APN) для подписи записи.
     *
     * <p>{@code null} и пустая строка дают <b>одинаковый</b> результат: «пароль не задан» в
     * конфигурации и {@code null} в системной записи — одно и то же состояние.
     */
    public static String hashSecret(String value) {
        String raw = value == null ? "" : value;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                out.append(Character.forDigit((b >> 4) & 0xF, 16));
                out.append(Character.forDigit(b & 0xF, 16));
            }
            return out.toString();
        } catch (Exception e) {
            // SHA-256 есть на всех поддерживаемых платформах; ветка — страховка от
            // экзотической среды: сравниваем по длине, худший исход — лишнее обновление.
            return "len:" + raw.length();
        }
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * Подпись записи APN — «отпечаток» всех применяемых полей.
     *
     * <p>Пароль передаётся <b>хешем</b> ({@link #hashSecret(String)}), поэтому подпись не
     * содержит секрета и допускает безопасное сравнение (в лог она всё равно не пишется).
     */
    public static String signature(String entryName, String apnName, String operatorNumeric,
                                   String proxy, int proxyPort, String mmsc, String mmsProxy,
                                   int mmsProxyPort, String user, String password, int authType,
                                   int apnTypeBitmask, int protocol, int roamingProtocol,
                                   int networkTypeBitmask, boolean carrierEnabled) {
        return emptyIfNull(trim(entryName)) + SEP
                + emptyIfNull(trim(apnName)) + SEP
                + emptyIfNull(trim(operatorNumeric)) + SEP
                + emptyIfNull(trim(proxy)) + SEP
                + proxyPort + SEP
                + emptyIfNull(trim(mmsc)) + SEP
                + emptyIfNull(trim(mmsProxy)) + SEP
                + mmsProxyPort + SEP
                + emptyIfNull(trim(user)) + SEP
                + hashSecret(password) + SEP
                + authType + SEP
                + apnTypeBitmask + SEP
                + protocol + SEP
                + roamingProtocol + SEP
                + networkTypeBitmask + SEP
                + carrierEnabled;
    }

    // ================= планирование изменений =================

    /** Запись конфигурации, подготовленная к планированию (ключ + подпись). */
    public static final class Entry {
        public final String key;
        public final String signature;

        public Entry(String key, String signature) {
            this.key = key;
            this.signature = signature;
        }
    }

    /** Уже применённая на устройстве override-запись. */
    public static final class ExistingApn {
        public final int id;
        public final String key;
        public final String signature;

        public ExistingApn(int id, String key, String signature) {
            this.id = id;
            this.key = key;
            this.signature = signature;
        }
    }

    /** Что нужно сделать на устройстве. */
    public static final class Plan {
        /** Ключи записей, которых на устройстве нет, — добавить. */
        public final List<String> adds = new ArrayList<>();
        /** Записи, которые есть, но отличаются, — обновить. */
        public final List<ExistingApn> updates = new ArrayList<>();
        /** Идентификаторы записей, которых больше нет в конфигурации, — удалить. */
        public final List<Integer> removes = new ArrayList<>();
        /** Ключи, пропущенные как дубликаты (без действий). */
        public final List<String> duplicates = new ArrayList<>();

        /** Полностью ли совпадает состояние устройства с конфигурацией. */
        public boolean isNoop() {
            return adds.isEmpty() && updates.isEmpty() && removes.isEmpty();
        }
    }

    /**
     * Сравнивает желаемое состояние с фактическим.
     *
     * <p>Совпадающие по подписи записи <b>не</b> перезаписываются. Дубликаты ключей в
     * конфигурации схлопываются (первая запись побеждает) — сервер делает то же, но клиент не
     * должен на это полагаться: две одинаковые системные записи сломали бы сопоставление на
     * следующей синхронизации.
     *
     * @param desired  записи конфигурации (в порядке приоритета)
     * @param existing записи, уже присутствующие на устройстве
     */
    public static Plan plan(List<Entry> desired, List<ExistingApn> existing) {
        Plan plan = new Plan();
        Map<String, ExistingApn> byKey = new LinkedHashMap<>();
        if (existing != null) {
            for (ExistingApn current : existing) {
                if (current == null || current.key == null || current.key.isEmpty()) {
                    continue;
                }
                // Первая запись с таким ключом считается «нашей»; найденные дубликаты
                // удаляются сразу — иначе они остались бы в системе навсегда.
                if (!byKey.containsKey(current.key)) {
                    byKey.put(current.key, current);
                } else {
                    plan.removes.add(current.id);
                }
            }
        }
        List<String> processed = new ArrayList<>();
        if (desired != null) {
            for (Entry entry : desired) {
                if (entry == null || entry.key == null || entry.key.isEmpty()) {
                    continue;
                }
                if (processed.contains(entry.key)) {
                    plan.duplicates.add(entry.key);
                    continue;
                }
                processed.add(entry.key);
                ExistingApn current = byKey.remove(entry.key);
                if (current == null) {
                    plan.adds.add(entry.key);
                } else if (!current.signature.equals(entry.signature)) {
                    plan.updates.add(current);
                }
            }
        }
        for (ExistingApn leftover : byKey.values()) {
            plan.removes.add(leftover.id);
        }
        return plan;
    }
}
