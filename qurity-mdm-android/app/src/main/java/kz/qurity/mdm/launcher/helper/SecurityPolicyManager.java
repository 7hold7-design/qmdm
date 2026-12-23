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
import android.content.pm.PackageManager;
import android.os.Build;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.CaCertificate;
import kz.qurity.mdm.launcher.json.DeviceSecurityReport;
import kz.qurity.mdm.launcher.util.AccessibilityServiceHelper;
import kz.qurity.mdm.launcher.util.KeyguardFeaturePolicy;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.RootPolicy;
import kz.qurity.mdm.launcher.util.Utils;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Применение политик безопасности из конфигурации (G9): CA-сертификаты, VPN, шифрование.
 *
 * <p><b>Секретов не обрабатывает.</b> Панель передаёт только публичные CA и флаги VPN;
 * профиль VPN настраивает само VPN-приложение (ключи и пароли через панель не идут).
 *
 * <p><b>Проверки API.</b> Устройство работает на {@code minSdk 16}, поэтому каждый вызов
 * обёрнут проверкой уровня API и try/catch: отсутствие возможности — управляемая деградация
 * с записью в лог, а не падение (правило §2.1 {@code 01-android-client.md}).
 *
 * <p><b>Защита от потери связи.</b> VPN lockdown применяется <b>только</b> если VPN-пакет
 * реально установлен: иначе трафик был бы заблокирован без работающего VPN, и устройство
 * потеряло бы связь с сервером без физического доступа к нему.
 */
public final class SecurityPolicyManager {

    /** SharedPreferences с несекретными хешами установленных CA (для снятия отозванных из панели). */
    private static final String CA_PREFS = "mdm_security_policy";
    private static final String CA_KEY = "installed_ca";

    private SecurityPolicyManager() {
    }

    /**
     * Нужно ли устанавливать сертификат (чистое решение — тестируется без Android).
     *
     * <p>Смысл проверок по порядку:
     * <ol>
     *   <li>заявленный сервером SHA-256 не совпал с фактическим — сертификат повреждён или
     *       подменён в канале, устанавливать нельзя;</li>
     *   <li>сертификат уже доверенный на устройстве — повторная установка бессмысленна и лишь
     *       перезаписывает запись в хранилище доверенных CA при каждой синхронизации;</li>
     *   <li>иначе — установка нужна.</li>
     * </ol>
     *
     * @param hashMatches     заявленный SHA-256 совпадает с фактическим содержимым PEM
     * @param trustedOnDevice сертификат уже присутствует в доверенных на устройстве
     * @return {@code true}, если сертификат нужно установить
     */
    public static boolean shouldInstallCa(boolean hashMatches, boolean trustedOnDevice) {
        return hashMatches && !trustedOnDevice;
    }

    /**
     * Применяет политики безопасности и формирует отчёт о состоянии.
     *
     * @param config конфигурация с сервера (может содержать CA, флаги VPN)
     * @return отчёт для отправки на сервер (не {@code null})
     */
    public static DeviceSecurityReport applyAndReport(Context context,
                                                      kz.qurity.mdm.launcher.json.ServerConfig config) {
        DeviceSecurityReport report = new DeviceSecurityReport();

        if (config != null) {
            List<String> installed = installCaCertificates(context, config.getCaCertificates());
            applyVpnPolicy(context, config);
            // V60: ограничения экрана блокировки (setKeyguardDisabledFeatures) — политика киоска.
            applyKeyguardFeatures(context, config);
            // Парольная политика (G9) — ЕДИНАЯ точка применения: режим (passwordMode) + длина/
            // срок/тайм-аут. Раньше режим применялся из MainActivity отдельно от этих полей —
            // гонка, из-за которой заданная «Мин. длина» перезаписывалась значением режима.
            Utils.applyPasswordPolicy(context, config);
            report.setInstalledCaSha256(installed);
            report.setCaCount(installed.size());
        } else {
            report.setCaCount(0);
            report.setInstalledCaSha256(new ArrayList<String>());
        }

        report.setEncryptionStatus(readEncryptionStatus(context));
        report.setVpnActive(isVpnActive(context));
        report.setVpnPackage(readVpnPackage(context));
        report.setRooted(isDeviceRooted(context));
        // Статус второго фактора — информационный факт для карточки устройства (§7.3 клиента).
        // Секрет/коды не передаются: только «включён/выключен» (V49, plan-device-totp-status.md).
        report.setTotpEnabled(AdminTotpManager.isEnabled(context));
        // Мониторинг (P3, plan-monitoring-inactive.md): без активного accessibility-сервиса
        // не работает ни блокировка приложений вне списка, ни удалённый снимок экрана.
        // Отдаём и факт, и возможность включить: без права WRITE_SECURE_SETTINGS сервис
        // включить нельзя, и панель обязана видеть причину, а не «просто выключено».
        report.setAccessibilityEnabled(AccessibilityServiceHelper.isEnabled(context));
        report.setAccessibilityCanEnable(AccessibilityServiceHelper.canWriteSecureSettings(context));
        return report;
    }

    // ================= Ограничения экрана блокировки (V60) =================

    /**
     * Ограничения экрана блокировки (V60): {@code setKeyguardDisabledFeatures}.
     *
     * <p>Флаг конфигурации {@code keyguardDisabledFeatures} (CSV имён каталога) превращается в
     * битовую маску на клиенте ({@link KeyguardFeaturePolicy}) — с учётом уровня API устройства:
     * недоступную на этом API функцию платформе не отправляем (иначе получили бы ложный {@code WARN}).
     *
     * <p>Пустой набор = маска {@code 0} ({@code KEYGUARD_DISABLE_FEATURES_NONE}) — политика
     * <b>обратима</b>: снятие всех пунктов в панели возвращает локскрин в исходное состояние.
     *
     * <p>Идемпотентно: при совпадении текущей маски с желаемой вызовов и записей в лог нет.
     * После применения маска <b>читается обратно</b> ({@code getKeyguardDisabledFeatures}) —
     * платформа умеет «принять и не сохранить», расхождение пишется {@code WARN} (урок
     * «молчаливого игнора»). Оговорка: прочитанная маска доказывает, что политика <b>сохранена</b>,
     * а не что вендор её исполняет (на One UI часть битов может не действовать) — поэтому финальная
     * проверка делается на устройстве (скриншот экрана блокировки), а не по коду.
     */
    private static void applyKeyguardFeatures(Context context,
                                              kz.qurity.mdm.launcher.json.ServerConfig config) {
        if (!Utils.isDeviceOwner(context)) {
            return;
        }
        DevicePolicyManager dpm =
                (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            return;
        }
        int desired = KeyguardFeaturePolicy.maskFor(
                config.getKeyguardDisabledFeatures(), Build.VERSION.SDK_INT);
        try {
            int current = dpm.getKeyguardDisabledFeatures(admin);
            if (current != desired) {
                dpm.setKeyguardDisabledFeatures(admin, desired);
                int actual = dpm.getKeyguardDisabledFeatures(admin);
                if (actual == desired) {
                    RemoteLogger.log(context, Const.LOG_INFO,
                            "Keyguard disabled features applied: "
                                    + KeyguardFeaturePolicy.describe(desired));
                } else {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Keyguard features not applied (setKeyguardDisabledFeatures): requested="
                                    + KeyguardFeaturePolicy.describe(desired)
                                    + " actual=" + KeyguardFeaturePolicy.describe(actual));
                }
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to set keyguard disabled features: " + e.getMessage());
        }
    }

    // ================= CA-сертификаты =================

    /**
     * Устанавливает публичные CA из конфигурации.
     *
     * <p>Перед установкой хеш содержимого сверяется с заявленным SHA-256: повреждённый или
     * подменённый в канале сертификат установлен не будет. Невалидный/нечитаемый CA
     * пропускается с записью в лог — остальные всё равно применяются.
     *
     * <p><b>Повторная установка не выполняется.</b> Сертификат, уже доверенный на устройстве
     * ({@link DevicePolicyManager#hasCaCertInstalled}), <b>не переустанавливается</b>: иначе
     * каждая синхронизация конфигурации («Configuration updated» → {@code applyAndReport})
     * заново парсила бы PEM, ходила в {@code system_server} и перезаписывала запись в
     * хранилище доверенных CA — без какого-либо эффекта. Источник истины — <b>платформа</b>
     * (а не только локальная запись в {@code SharedPreferences}): сертификат мог быть
     * установлен до появления учёта или при очищенных данных приложения.
     *
     * <p><b>Почему пропущенный сертификат всё равно попадает в {@code installed}/{@code current}.</b>
     * Оба списка описывают <b>факт доверия</b>, а не «кто установил»: {@code installed} идёт в
     * отчёт ({@code caCount} → compliance {@code CERT_MISSING}), а {@code current} — в локальный
     * учёт, по которому снимается отозванный CA. Если исключить пропущенные, отчёт занизил бы
     * число доверенных CA, а отзыв сертификата перестал бы работать (регрессия дефекта §5a ADR-005).
     *
     * <p><b>Деградация безопасна:</b> если проверку наличия выполнить не удалось
     * (недоступен сервис, отказ прав), сертификат устанавливается как раньше — «не смог
     * проверить» не должно означать «не применять политику».
     *
     * @return список SHA-256 доверенных на устройстве сертификатов
     */
    private static List<String> installCaCertificates(Context context, List<CaCertificate> certs) {
        List<String> installed = new ArrayList<String>();
        if (certs == null || certs.isEmpty()) {
            return installed;
        }
        if (!Utils.isDeviceOwner(context)) {
            if (certs != null && !certs.isEmpty()) {
                RemoteLogger.log(context, Const.LOG_WARN, "Cannot install CA certificates: not a device owner");
            }
            return installed;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null) {
            return installed;
        }
        ComponentName admin = LegacyUtils.getAdminComponentName(context);

        // Что было установлено ранее (sha256 -> PEM): нужно, чтобы снять отозванные сертификаты.
        Map<String, String> previous = loadInstalledCa(context);
        Map<String, String> current = new LinkedHashMap<String, String>();

        List<CaCertificate> list = certs == null ? new ArrayList<CaCertificate>() : certs;
        for (CaCertificate cert : list) {
            if (cert == null || cert.getPem() == null || cert.getPem().trim().isEmpty()) {
                continue;
            }
            String pem = cert.getPem().trim();
            String actualSha256 = sha256(pem);
            boolean hashMatches = cert.getSha256() == null
                    || cert.getSha256().equalsIgnoreCase(actualSha256);
            if (!hashMatches) {
                // Содержимое не совпало с заявленным хешем: подмена в канале или битый PEM.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "CA certificate hash mismatch, skipping: " + cert.getName());
                continue;
            }
            byte[] bytes;
            try {
                bytes = pem.getBytes("UTF-8");
            } catch (Exception e) {
                // UTF-8 поддержан на всех уровнях API; сюда попасть практически невозможно.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Error encoding CA certificate " + cert.getName() + ": " + e.getMessage());
                continue;
            }

            // Проверка наличия на устройстве ДО установки: уже доверенный CA не переустанавливаем.
            // Тот же парсер, что и у installCaCert (getCaCertAlias), поэтому результат совпадает.
            boolean trusted = isCaCertTrusted(dpm, admin, bytes, cert.getName(), context);
            if (!shouldInstallCa(hashMatches, trusted)) {
                // Хеш уже проверен выше, поэтому сюда попадаем по единственной причине:
                // сертификат доверенный. Ставим его в отчёт и в локальный учёт как «есть».
                installed.add(actualSha256);
                current.put(actualSha256, pem);
                continue;
            }

            try {
                boolean ok = dpm.installCaCert(admin, bytes);
                if (ok) {
                    installed.add(actualSha256);
                    current.put(actualSha256, pem);
                    RemoteLogger.log(context, Const.LOG_INFO, "CA certificate installed: " + cert.getName());
                } else {
                    RemoteLogger.log(context, Const.LOG_WARN, "Failed to install CA certificate: " + cert.getName());
                }
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Error installing CA certificate " + cert.getName() + ": " + e.getMessage());
            }
        }

        // Снятие: сертификат был установлен, но больше не приходит — значит отозван из панели.
        for (Map.Entry<String, String> old : previous.entrySet()) {
            if (current.containsKey(old.getKey())) {
                continue; // всё ещё доверенный
            }
            try {
                byte[] bytes = old.getValue().getBytes("UTF-8");
                dpm.uninstallCaCert(admin, bytes);
                RemoteLogger.log(context, Const.LOG_INFO, "CA certificate removed (revoked): " + old.getKey());
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to remove revoked CA certificate " + old.getKey() + ": " + e.getMessage());
            }
        }

        saveInstalledCa(context, current);
        return installed;
    }

    /**
     * Доверенный ли уже этот сертификат на устройстве.
     *
     * <p>Использует {@link DevicePolicyManager#hasCaCertInstalled} (API 21, тот же разбор
     * сертификата, что и у {@code installCaCert}), поэтому результат совпадает с тем, что
     * установка сделала бы: «уже есть» → повторять нечего.
     *
     * <p>Если проверка невозможна (нет доступа к сервису, отказ прав, нечитаемый сертификат),
     * возвращается {@code false} — сертификат будет установлен обычным путём. Это осознанная
     * <b>безопасная деградация</b>: «не смог проверить» не равно «уже установлен», иначе
     * сбой одного вызова тихо отменил бы политику доверия.
     */
    private static boolean isCaCertTrusted(DevicePolicyManager dpm, ComponentName admin,
                                           byte[] bytes, String name, Context context) {
        try {
            if (dpm.hasCaCertInstalled(admin, bytes)) {
                RemoteLogger.log(context, Const.LOG_DEBUG,
                        "CA certificate already installed, skipping: " + name);
                return true;
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_DEBUG,
                    "CA presence check failed (" + name + "): " + e.getMessage());
        }
        return false;
    }

    /** Читает карту «sha256 -> PEM» установленных ранее CA (JSON в SharedPreferences). */
    private static Map<String, String> loadInstalledCa(Context context) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        try {
            String raw = context.getSharedPreferences(CA_PREFS, Context.MODE_PRIVATE)
                    .getString(CA_KEY, null);
            if (raw == null || raw.isEmpty()) return result;
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                result.put(o.getString("sha256"), o.getString("pem"));
            }
        } catch (Exception e) {
            // Повреждённая запись не должна ломать синхронизацию — начинаем учёт заново.
        }
        return result;
    }

    /** Сохраняет карту «sha256 -> PEM» установленных CA. */
    private static void saveInstalledCa(Context context, Map<String, String> installed) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (Map.Entry<String, String> e : installed.entrySet()) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("sha256", e.getKey());
                o.put("pem", e.getValue());
                arr.put(o);
            }
            context.getSharedPreferences(CA_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(CA_KEY, arr.toString()).apply();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Failed to persist installed CA list: " + e.getMessage());
        }
    }

    // ================= VPN =================

    /**
     * Настраивает always-on VPN и lockdown (API 24+).
     *
     * <p>Lockdown применяется только при установленном VPN-пакете: иначе устройство
     * осталось бы без сети.
     */
    private static void applyVpnPolicy(Context context, kz.qurity.mdm.launcher.json.ServerConfig config) {
        if (!Utils.isDeviceOwner(context)) {
            return;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null) {
            return;
        }
        ComponentName admin = LegacyUtils.getAdminComponentName(context);

        String vpnPackage = config.getVpnPackage();
        boolean enabled = Boolean.TRUE.equals(config.getVpnEnabled());

        if (!enabled || vpnPackage == null || vpnPackage.trim().isEmpty()) {
            // Политика снята: возвращаем VPN к обычному режиму (не блокируем трафик).
            try {
                dpm.setAlwaysOnVpnPackage(admin, null, false);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_DEBUG, "Failed to clear always-on VPN: " + e.getMessage());
            }
            return;
        }

        // «Всегда держать VPN включённым» снят в панели → политику always-on НЕ навязываем
        // (VPN остаётся обычным приложением). Флаг проверяется ДО наличия пакета: очистка
        // политики пакета не требует. Раньше флаг игнорировался, и VPN принудительно
        // переводился в always-on даже при снятой галочке.
        boolean alwaysOn = Boolean.TRUE.equals(config.getVpnAlwaysOn());
        boolean lockdown = Boolean.TRUE.equals(config.getVpnLockdown());
        if (!alwaysOn && !lockdown) {
            try {
                dpm.setAlwaysOnVpnPackage(admin, null, false);
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Always-on VPN disabled by configuration (vpnAlwaysOn=false): pkg=" + vpnPackage);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_DEBUG, "Failed to clear always-on VPN: " + e.getMessage());
            }
            return;
        }

        if (!isPackageInstalled(context, vpnPackage)) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "VPN policy set, but package is not installed: " + vpnPackage + " — lockdown not applied");
            return;
        }

        // Lockdown без always-on заблокировал бы ВЕСЬ трафик, пока VPN не поднят
        // (устройство потеряло бы связь с сервером) — трактуем его как always-on.
        if (!alwaysOn) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "vpnLockdown=true при vpnAlwaysOn=false: включаю always-on, иначе трафик блокируется");
        }

        try {
            // setAlwaysOnVpnPackage() возвращает void и бросает исключение при отказе
            // (нет прав / недоступный пакет) — успех определяется отсутствием исключения.
            dpm.setAlwaysOnVpnPackage(admin, vpnPackage.trim(), lockdown);
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Always-on VPN configured: pkg=" + vpnPackage + " lockdown=" + lockdown);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Failed to set always-on VPN: " + e.getMessage());
        }
    }

    // ================= Состояние =================

    /** Статус шифрования хранилища: ENCRYPTED/UNENCRYPTED/UNKNOWN. */
    @SuppressWarnings("deprecation")
    private static String readEncryptionStatus(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm == null) {
                return "UNKNOWN";
            }
            int status = dpm.getStorageEncryptionStatus();
            if (status == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE
                    || status == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY
                    || status == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER) {
                return "ENCRYPTED";
            }
            if (status == DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE) {
                return "UNENCRYPTED";
            }
            return "UNKNOWN";
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }

    /** Активен ли always-on VPN; при отсутствии API — false. */
    private static boolean isVpnActive(Context context) {
        return readVpnPackage(context) != null;
    }

    /** Пакет активного always-on VPN (или {@code null}). */
    private static String readVpnPackage(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm == null) {
                return null;
            }
            ComponentName admin = LegacyUtils.getAdminComponentName(context);
            String pkg = dpm.getAlwaysOnVpnPackage(admin);
            return (pkg == null || pkg.isEmpty()) ? null : pkg;
        } catch (Exception e) {
            return null;
        }
    }

    // ================= Root / целостность сборки =================

    /**
     * Признаки root и незащищённой сборки ОС (compliance {@code DEVICE_ROOTED}).
     *
     * <p>Проверяются: бинарник {@code su} по стандартным путям, артефакты Magisk, пакеты
     * менеджеров root, тестовая подпись сборки ({@code test-keys}) и не-{@code user} тип
     * сборки ({@code userdebug}/{@code eng} — отладочные образы, где доступен {@code adb root}).
     *
     * <p>Решение принимает чистая {@link RootPolicy#isRooted} — здесь только сбор признаков.
     * <b>Детали (пути и имена пакетов) в лог не пишутся:</b> это индикаторы компрометации,
     * а не данные для отчёта ({@code 04-security-mdm.md} §1.2).
     */
    private static boolean isDeviceRooted(Context context) {
        boolean suBinary = anyFileExists(RootPolicy.SU_PATHS);
        boolean magiskArtifacts = anyFileExists(RootPolicy.MAGISK_PATHS);
        boolean rootPackage = false;
        for (String pkg : RootPolicy.ROOT_PACKAGES) {
            if (isPackageInstalled(context, pkg)) {
                rootPackage = true;
                break;
            }
        }
        boolean testKeys = RootPolicy.containsTestKeys(Build.TAGS);
        RootPolicy.Signals signals = new RootPolicy.Signals(
                suBinary, magiskArtifacts, rootPackage, testKeys, Build.TYPE);
        boolean rooted = RootPolicy.isRooted(signals);
        if (rooted) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Device integrity check: root or debug build detected");
        }
        return rooted;
    }

    /** Существует ли хотя бы один путь из списка (отказ доступа признаком root не считается). */
    private static boolean anyFileExists(List<String> paths) {
        for (String path : paths) {
            try {
                if (new File(path).exists()) {
                    return true;
                }
            } catch (Exception e) {
                // нет доступа к пути — не признак root
            }
        }
        return false;
    }

    // ================= Утилиты =================

    private static boolean isPackageInstalled(Context context, String packageName) {
        try {
            PackageManager pm = context.getPackageManager();
            pm.getPackageInfo(packageName, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** SHA-256 hex от строки (совпадает с вычислением на сервере для того же PEM). */
    private static String sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.trim().getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
