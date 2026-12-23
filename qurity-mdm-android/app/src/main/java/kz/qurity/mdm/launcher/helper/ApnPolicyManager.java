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

package kz.qurity.mdm.launcher.helper;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.telephony.data.ApnSetting;

import androidx.annotation.RequiresApi;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ApnSettings;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.ApnPolicy;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Применение точек доступа (APN) из конфигурации как override APN (миграция V39).
 *
 * <p><b>Механизм.</b> {@code DevicePolicyManager.addOverrideApn/updateOverrideApn/
 * removeOverrideApn} + {@code setOverrideApnsEnabled} — публичный API 28 (Android 9) и только
 * для Device Owner. Контент-провайдер {@code content://telephony/carriers} обычному
 * приложению недоступен (нужен {@code WRITE_APN_SETTINGS} уровня {@code signature|privileged}),
 * поэтому ранее применявшийся в проекте путь через ContentResolver не работал.
 *
 * <p><b>Идемпотентность.</b> Записи сопоставляются по имени с уже применёнными
 * ({@link ApnPolicy#plan}) и перезаписываются только при фактическом изменении: синхронизация
 * конфигурации идёт при каждом подключении, и постоянная перезапись системных записей была бы
 * лишней нагрузкой на телефонию (тот же вывод, что по CA-сертификатам, дефект №40).
 *
 * <p><b>Секреты.</b> Пароль APN передаётся в систему, но <b>никогда</b> не пишется в лог —
 * ни целиком, ни частями; сообщения об ошибках содержат только тип исключения и счётчики
 * ({@code 04-security-mdm.md} §1.2).
 *
 * <p><b>Кто владеет override-записями.</b> Создавать их может только Device Owner, а он на
 * устройстве один — наш. Поэтому записи, которых нет в конфигурации, убираются: в том числе
 * жёстко заданная запись прежнего прототипа ({@code qmt2}/{@code Qrity1}).
 */
public final class ApnPolicyManager {

    private ApnPolicyManager() {
    }

    /**
     * Применяет APN конфигурации к устройству.
     *
     * <p>Вызывается из {@code ConfigUpdater.updatePolicies()} — то есть до разблокировки
     * устройства доступ к APN не требуется, поэтому отдельный workflow не нужен.
     * Результат работы фиксируется в логе устройства.
     */
    public static void apply(Context context, ServerConfig config) {
        if (config == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            // override APN существует только с Android 9. Устройства ниже остаются на
            // операторских APN — управляемая деградация, а не падение (правило §2.1).
            return;
        }
        if (!Utils.isDeviceOwner(context)) {
            RemoteLogger.log(context, Const.LOG_WARN, "APN: override APN requires device owner, skipping");
            return;
        }
        List<ApnSettings> desired = config.getApnSettings();
        boolean enabled = Boolean.TRUE.equals(config.getApnOverrideEnabled());
        // Тумблер выключен: управляемые записи всё равно убираем (на связь они не влияют —
        // не используются) и отключаем override APN. Иначе запись осталась бы в системе
        // навсегда и «всплыла» при следующем включении тумблера уже без конфигурации.
        reconcile(context, enabled || desired == null ? desiredOrEmpty(desired)
                : Collections.<ApnSettings>emptyList(), enabled);
    }

    /**
     * Применяет APN, полученный в QR-коде развёртывания (bootstrap): вызывается <b>до</b> первой
     * синхронизации конфигурации, чтобы на закрытой APN устройство подняло мобильные данные
     * и вообще смогло дойти до сервера ({@code memory-bank/plan-qr-apn.md}).
     *
     * <p><b>Владелец записи.</b> QR-APN — временный: как только конфигурация получена,
     * состояние держит {@link #apply(Context, ServerConfig)} (там reconcile снимает записи,
     * которых нет в конфигурации). Поэтому вызывающий код обязан применять bootstrap только
     * пока конфигурации ещё нет.
     */
    public static boolean applyBootstrap(Context context, List<ApnSettings> apns) {
        if (context == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false; // override APN существует только с Android 9 (та же деградация, что в apply)
        }
        if (!Utils.isDeviceOwner(context)) {
            RemoteLogger.log(context, Const.LOG_WARN, "APN (QR): override APN requires device owner, skipping");
            return false;
        }
        if (apns == null || apns.isEmpty()) {
            return false;
        }
        reconcile(context, apns, true);
        // Читаем обратно: «вызов прошёл» ≠ «запись есть». Результат — условие для отключения Wi-Fi
        // (гасить единственный канал связи, не подняв мобильный, нельзя).
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = LegacyUtils.getAdminComponentName(context);
            if (dpm == null || admin == null) {
                return false;
            }
            List<ApnSetting> applied = dpm.getOverrideApns(admin);
            return applied != null && !applied.isEmpty();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "APN (QR): read back failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private static List<ApnSettings> desiredOrEmpty(List<ApnSettings> desired) {
        return desired == null ? Collections.<ApnSettings>emptyList() : desired;
    }

    /** Синхронизирует системные override-записи с конфигурацией. */
    @RequiresApi(Build.VERSION_CODES.P)
    private static void reconcile(Context context, List<ApnSettings> desired, boolean enabled) {
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "APN: DevicePolicyManager is unavailable, skipping");
            return;
        }
        try {
            // 1. Желаемые записи: ключ + подпись. Прокси резолвим один раз — одна и та же
            //    форма должна попасть и в системную запись, и в подпись (см. resolveHost).
            Map<String, ApnSettings> desiredByKey = new LinkedHashMap<>();
            List<ApnPolicy.Entry> desiredEntries = new ArrayList<>();
            int incomplete = 0;
            for (ApnSettings apn : desired) {
                if (apn == null) {
                    continue;
                }
                String entryName = ApnPolicy.trim(apn.getEntryName());
                String apnName = ApnPolicy.trim(apn.getApn());
                if (!ApnPolicy.isApplicable(entryName, apnName)) {
                    incomplete++;
                    continue;
                }
                String key = ApnPolicy.key(entryName, apnName);
                if (desiredByKey.containsKey(key)) {
                    continue; // дубликат в конфигурации — применяется первая запись
                }
                String proxy = resolveHost(apn.getProxyHost());
                String mmsProxy = resolveHost(apn.getMmsProxyHost());
                desiredByKey.put(key, apn);
                desiredEntries.add(new ApnPolicy.Entry(key,
                        signatureOf(apn, entryName, apnName, proxy, mmsProxy)));
            }
            if (incomplete > 0) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "APN: skipped " + incomplete + " incomplete entries (name and APN are both required)");
            }

            // 2. Фактическое состояние устройства — источник истины по идентификаторам.
            List<ApnSetting> current = dpm.getOverrideApns(admin);
            List<ApnPolicy.ExistingApn> existing = new ArrayList<>();
            if (current != null) {
                for (ApnSetting apn : current) {
                    existing.add(existingOf(apn));
                }
            }

            // 3. Изменения: добавляем отсутствующие, обновляем изменившиеся, убираем лишние.
            ApnPolicy.Plan plan = ApnPolicy.plan(desiredEntries, existing);
            int added = 0;
            int updated = 0;
            int removed = 0;
            for (String key : plan.adds) {
                ApnSettings src = desiredByKey.get(key);
                if (src != null && writeApn(context, dpm, admin, -1, src)) {
                    added++;
                }
            }
            for (ApnPolicy.ExistingApn item : plan.updates) {
                ApnSettings src = desiredByKey.get(item.key);
                if (src != null && writeApn(context, dpm, admin, item.id, src)) {
                    updated++;
                }
            }
            for (Integer id : plan.removes) {
                try {
                    if (id != null && dpm.removeOverrideApn(admin, id)) {
                        removed++;
                    }
                } catch (Exception e) {
                    logFailure(context, "remove", e);
                }
            }

            // 4. Включаем/выключаем использование override APN — после того, как записи применены.
            setOverrideEnabled(context, enabled);

            if (added > 0 || updated > 0 || removed > 0) {
                RemoteLogger.log(context, Const.LOG_INFO, "APN applied: added=" + added
                        + ", updated=" + updated + ", removed=" + removed
                        + ", total=" + desiredEntries.size());
            } else {
                // Явная запись «изменений нет»: без неё прогон на устройстве не отличить от
                // «код вообще не выполнялся» — а это ровно та проверка, ради которой делается
                // прогон (R8-минификация видна только на устройстве).
                RemoteLogger.log(context, Const.LOG_DEBUG, "APN: already up to date ("
                        + desiredEntries.size() + " entries, override "
                        + (enabled ? "enabled" : "disabled") + ")");
            }
        } catch (Exception e) {
            // Только тип исключения: текст мог бы содержать значения полей APN.
            logFailure(context, "apply", e);
        }
    }

    /**
     * Записывает точку доступа в систему: {@code apnId < 0} — добавление, иначе обновление.
     *
     * @return {@code true}, если запись применена
     */
    @RequiresApi(Build.VERSION_CODES.P)
    private static boolean writeApn(Context context, DevicePolicyManager dpm, ComponentName admin,
                                    int apnId, ApnSettings src) {
        try {
            ApnSetting apn = buildApn(src);
            if (apnId < 0) {
                return dpm.addOverrideApn(admin, apn) >= 0;
            }
            return dpm.updateOverrideApn(admin, apnId, apn);
        } catch (Exception e) {
            logFailure(context, apnId < 0 ? "add" : "update", e);
            return false;
        }
    }

    /**
     * Собирает системную запись APN из конфигурации.
     *
     * <p>Передаются только <b>заданные</b> поля: {@code ApnSetting.Builder} отличает «не
     * задано» от «пусто», и подстановка пустых строк сделала бы запись непригодной
     * (например, пустой прокси перебил бы наследование от оператора).
     */
    @RequiresApi(Build.VERSION_CODES.P)
    private static ApnSetting buildApn(ApnSettings src) throws Exception {
        ApnSetting.Builder builder = new ApnSetting.Builder()
                .setEntryName(ApnPolicy.trim(src.getEntryName()))
                .setApnName(ApnPolicy.trim(src.getApn()))
                .setAuthType(ApnPolicy.authType(src.getAuthType()))
                .setApnTypeBitmask(ApnPolicy.apnTypeBitmask(src.getApnTypes()))
                .setProtocol(ApnPolicy.protocol(src.getProtocol()))
                .setRoamingProtocol(ApnPolicy.protocol(src.getRoamingProtocol()))
                .setCarrierEnabled(src.getCarrierEnabled() == null || src.getCarrierEnabled());

        String operatorNumeric = ApnPolicy.operatorNumeric(src.getMcc(), src.getMnc());
        if (operatorNumeric != null) {
            builder.setOperatorNumeric(operatorNumeric);
        }
        String user = ApnPolicy.trim(src.getUser());
        if (user != null) {
            builder.setUser(user);
        }
        if (src.getPassword() != null && !src.getPassword().isEmpty()) {
            // Пароль — учётные данные: в лог не попадает даже при ошибке (см. logFailure).
            builder.setPassword(src.getPassword());
        }
        String proxy = resolveHost(src.getProxyHost());
        if (proxy != null) {
            builder.setProxyAddress(InetAddress.getByName(proxy));
            builder.setProxyPort(ApnPolicy.port(src.getProxyPort()));
        }
        String mmsc = ApnPolicy.trim(src.getMmsc());
        if (mmsc != null) {
            builder.setMmsc(Uri.parse(mmsc));
        }
        String mmsProxy = resolveHost(src.getMmsProxyHost());
        if (mmsProxy != null) {
            builder.setMmsProxyAddress(InetAddress.getByName(mmsProxy));
            builder.setMmsProxyPort(ApnPolicy.port(src.getMmsProxyPort()));
        }
        int networkTypes = ApnPolicy.networkTypeBitmask(src.getNetworkTypeBitmask());
        if (networkTypes != 0) {
            builder.setNetworkTypeBitmask(networkTypes);
        }
        applyMtu(builder, src);
        return builder.build();
    }

    /**
     * MTU доступен только с API 33 (Android 13).
     *
     * <p>На более старых устройствах остаётся системное значение — осознанная деградация,
     * а не ошибка: поля MTU не влияют на саму возможность подключения по APN.
     * Проверка обязательна: {@code setMtuV4/V6} появились в API 33, и без неё вызов
     * на Android 12 дал бы {@code NoSuchMethodError} (найдено lint-проверкой {@code NewApi}).
     */
    private static void applyMtu(ApnSetting.Builder builder, ApnSettings src) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        int mtuV4 = ApnPolicy.port(src.getMtuV4());
        if (mtuV4 != ApnPolicy.PORT_UNSET) {
            builder.setMtuV4(mtuV4);
        }
        int mtuV6 = ApnPolicy.port(src.getMtuV6());
        if (mtuV6 != ApnPolicy.PORT_UNSET) {
            builder.setMtuV6(mtuV6);
        }
    }

    /** Представление системной записи для планирования (идентификатор + ключ + подпись). */
    @RequiresApi(Build.VERSION_CODES.P)
    private static ApnPolicy.ExistingApn existingOf(ApnSetting apn) {
        String entryName = apn.getEntryName();
        String apnName = apn.getApnName();
        String proxy = apn.getProxyAddress() == null ? null : apn.getProxyAddress().getHostAddress();
        String mmsProxy = apn.getMmsProxyAddress() == null ? null : apn.getMmsProxyAddress().getHostAddress();
        String mmsc = apn.getMmsc() == null ? null : apn.getMmsc().toString();
        String signature = ApnPolicy.signature(entryName, apnName, apn.getOperatorNumeric(), proxy,
                apn.getProxyPort(), mmsc, mmsProxy, apn.getMmsProxyPort(), apn.getUser(),
                apn.getPassword(), apn.getAuthType(), apn.getApnTypeBitmask(), apn.getProtocol(),
                apn.getRoamingProtocol(), apn.getNetworkTypeBitmask(), apn.isEnabled());
        return new ApnPolicy.ExistingApn(apn.getId(), ApnPolicy.key(entryName, apnName), signature);
    }

    /** Подпись желаемой записи — обязательно в той же форме, что и у системной (см. {@link #existingOf}). */
    private static String signatureOf(ApnSettings apn, String entryName, String apnName,
                                      String proxy, String mmsProxy) {
        return ApnPolicy.signature(entryName, apnName,
                ApnPolicy.operatorNumeric(apn.getMcc(), apn.getMnc()), proxy,
                ApnPolicy.port(apn.getProxyPort()), ApnPolicy.trim(apn.getMmsc()), mmsProxy,
                ApnPolicy.port(apn.getMmsProxyPort()), ApnPolicy.trim(apn.getUser()), apn.getPassword(),
                ApnPolicy.authType(apn.getAuthType()), ApnPolicy.apnTypeBitmask(apn.getApnTypes()),
                ApnPolicy.protocol(apn.getProtocol()), ApnPolicy.protocol(apn.getRoamingProtocol()),
                ApnPolicy.networkTypeBitmask(apn.getNetworkTypeBitmask()),
                apn.getCarrierEnabled() == null || apn.getCarrierEnabled());
    }

    /**
     * Приводит адрес прокси к форме, в которой его хранит система.
     *
     * <p>{@code ApnSetting} хранит не имя хоста, а {@code InetAddress}, поэтому системная
     * запись вернёт IP-адрес. Если бы подпись считалась по имени хоста, сравнение всегда
     * давало бы «изменилось», и запись переписывалась бы при каждой синхронизации.
     *
     * <p>Разрешение имени здесь — единственный сетевой вызов, поэтому применение APN
     * выполняется в фоновом потоке ({@code BackgroundRunner} в {@code ConfigUpdater}).
     */
    private static String resolveHost(String host) {
        String value = ApnPolicy.trim(host);
        if (value == null) {
            return null;
        }
        try {
            return InetAddress.getByName(value).getHostAddress();
        } catch (Exception e) {
            // Имя не разрешилось: используем как есть — запись сообщит об ошибке и повторится
            // на следующей синхронизации (подменять адрес «на глаз» нельзя).
            return value;
        }
    }

    /** Включает/выключает использование override APN — только при фактическом изменении. */
    @RequiresApi(Build.VERSION_CODES.P)
    private static void setOverrideEnabled(Context context, boolean enabled) {
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            return;
        }
        try {
            if (dpm.isOverrideApnEnabled(admin) == enabled) {
                return;
            }
            dpm.setOverrideApnsEnabled(admin, enabled);
            RemoteLogger.log(context, Const.LOG_INFO, enabled
                    ? "APN: override APNs enabled"
                    : "APN: override APNs disabled");
        } catch (Exception e) {
            logFailure(context, enabled ? "enable" : "disable", e);
        }
    }

    /**
     * Пишет в лог факт сбоя <b>без значений полей APN</b>.
     *
     * <p>Сообщение исключения сознательно не выводится: {@code IllegalArgumentException} из
     * {@code ApnSetting.Builder} или ошибка DPM может содержать значения записи, а среди них —
     * параметры авторизации ({@code 04-security-mdm.md} §1.2).
     */
    private static void logFailure(Context context, String phase, Exception e) {
        String type = e == null ? "UnknownError" : e.getClass().getSimpleName();
        RemoteLogger.log(context, Const.LOG_WARN, "APN: " + phase + " failed (" + type + ")");
    }
}
