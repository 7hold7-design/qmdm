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

import android.Manifest;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

import kz.qurity.mdm.launcher.Const;

/**
 * Программное включение/выключение <b>собственного</b> accessibility-сервиса (B3).
 *
 * <p><b>Зачем это нужно.</b> Команда «снимок экрана» выполняется через
 * {@code AccessibilityService.takeScreenshot()} (Android 11+). Метод существует только
 * у <i>подключённого</i> сервиса: если наш сервис не включён в системных настройках,
 * снимок технически невозможен, и команда обречена. До этого класса включение
 * было <b>шагом развёртывания руками</b> — то есть тихо ломалось на каждом новом устройстве.
 *
 * <p><b>Почему нельзя было просто вызвать {@link SystemUtils#autoSetAccessibilityPermission}.</b>
 * Этот метод записывает в {@code Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES}
 * <b>одну строку вместо списка</b> — то есть сносит все уже включённые сервисы (включая
 * чужие, нужные пользователю или вендору). Здесь список <b>объединяется</b>, а не заменяется.
 *
 * <p><b>Почему не Device Policy API.</b> {@code DevicePolicyManager.setSecureSetting}
 * не годится: {@code ENABLED_ACCESSIBILITY_SERVICES} отсутствует в
 * {@code SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST} (проверено по AOSP), и вызов вернул бы
 * {@code SecurityException}. {@code setPermittedAccessibilityServices} только <i>разрешает</i>
 * сервис, но не включает его. Остаётся прямая запись в {@code Settings.Secure} — она требует
 * {@code WRITE_SECURE_SETTINGS} (объявлена в манифесте; protection level
 * {@code signature|privileged|development}, поэтому выдаётся при развёртывании:
 * {@code adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS}).
 *
 * <p><b>Поведение без разрешения.</b> Никаких исключений наружу: метод возвращает
 * {@code false} и пишет причину в лог. Отсутствие разрешения — ожидаемое состояние
 * (устройство ещё не доменено развёртыванием), а не сбой приложения.
 *
 * <p><b>Идемпотентность.</b> Повторный вызов при уже включённом сервисе ничего не меняет —
 * лишняя запись в {@code Settings.Secure} не делается.
 */
public final class AccessibilityServiceHelper {

    /**
     * Разделитель сервисов в {@code Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES}.
     * Формат значения — «компонент[:флаг]» через {@code ':'}, например
     * {@code com.a/com.a.Svc:com.b/com.b.Svc:0}. Поэтому флаг — это токен <b>без</b> {@code '/'}.
     */
    private static final String SEPARATOR = ":";

    private AccessibilityServiceHelper() {
        // утилитный класс
    }

    /**
     * Наш accessibility-сервис как компонент: {@code <package>/<class>}.
     *
     * <p>Имя пакета берётся из {@code context} (а не из константы) — компонент обязан
     * указывать на <b>это</b> приложение, даже если {@code applicationId} изменится.
     * Возвращает {@code null}, если контекста нет: вызывающий код обязан это учесть.
     */
    public static String ownComponent(Context context) {
        if (context == null) {
            return null;
        }
        return context.getPackageName() + "/" + Const.ACCESSIBILITY_SERVICE_CLASS_NAME;
    }

    /**
     * Включён ли наш сервис <b>фактически</b>: он есть в списке и accessibility включена целиком.
     *
     * <p>Не используем {@code AccessibilityManager.getEnabledAccessibilityServiceList()}:
     * он отдаёт только сервисы, отфильтрованные по типу событий, и «наш включён, но список
     * пуст из-за фильтра» выглядел бы как «выключен».
     */
    public static boolean isEnabled(Context context) {
        if (context == null) {
            return false;
        }
        try {
            if (getAccessibilityEnabledFlag(context) != Const.ACCESSIBILITY_FLAG_ENABLED) {
                return false;
            }
            return componentsOf(getEnabledServicesValue(context)).contains(ownComponent(context));
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "AccessibilityServiceHelper: failed to read state: "
                    + e.getMessage());
            return false;
        }
    }

    /**
     * Включает наш сервис, <b>сохраняя</b> уже включённые (в т.ч. чужие).
     *
     * @return {@code true} — сервис включён (был или стал); {@code false} — нет
     *         {@code WRITE_SECURE_SETTINGS} либо запись не удалась (причина в логе)
     */
    public static boolean enable(Context context) {
        if (context == null) {
            return false;
        }
        if (!canWriteSecureSettings(context)) {
            // Типичный случай: устройство ещё не доменено развёртыванием.
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Accessibility service NOT enabled: WRITE_SECURE_SETTINGS is not granted "
                            + "(grant it during provisioning)");
            return false;
        }
        try {
            String previous = getEnabledServicesValue(context);
            String merged = addComponent(previous, ownComponent(context));

            if (!merged.equals(previous)) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, merged);
            }
            if (getAccessibilityEnabledFlag(context) != Const.ACCESSIBILITY_FLAG_ENABLED) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            }

            boolean enabled = componentsOf(getEnabledServicesValue(context)).contains(ownComponent(context));
            if (enabled && !merged.equals(previous)) {
                // Логируем только фактическое изменение — иначе журнал заполнится
                // одинаковыми строками на каждой синхронизации конфигурации.
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Accessibility service enabled programmatically (screenshot support)");
            }
            if (!enabled) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Accessibility service enable request did not take effect");
            }
            return enabled;
        } catch (Exception e) {
            // SecurityException при отсутствии прав, RuntimeException при запрете записи —
            // наружу не выпускаем: раскрутка исключения уронила бы вызывающий сервис.
            Log.w(Const.LOG_TAG, "AccessibilityServiceHelper: enable failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Выключает наш сервис, <b>не трогая</b> остальные.
     *
     * <p>Нужен для «мягкого» выключения: accessibility — чувствительный перехват UI,
     * и если функция перестала быть нужна, сервис не должен работать «по инерции».
     */
    public static boolean disable(Context context) {
        if (context == null || !canWriteSecureSettings(context)) {
            return false;
        }
        try {
            String previous = getEnabledServicesValue(context);
            String cleaned = removeComponent(previous, ownComponent(context));
            if (!cleaned.equals(previous)) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, cleaned);
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Accessibility service disabled programmatically");
            }
            return !componentsOf(getEnabledServicesValue(context)).contains(ownComponent(context));
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "AccessibilityServiceHelper: disable failed: " + e.getMessage());
            return false;
        }
    }

    /** Выдано ли приложению {@code WRITE_SECURE_SETTINGS} (без него запись невозможна). */
    public static boolean canWriteSecureSettings(Context context) {
        if (context == null) {
            return false;
        }
        try {
            return context.checkCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Включает наш сервис, если он ещё не включён (самовосстановление состояния).
     *
     * <p>Точка входа для «привести устройство в рабочее состояние»: вызывается при
     * инициализации, чтобы сервис не остался выключенным после factory reset, ручной
     * правки настроек или обновления уже развёрнутого устройства.
     *
     * <p><b>Порядок шагов важен:</b> сначала снимается возможный запрет списка разрешённых
     * сторонних accessibility-сервисов ({@link #ensurePermittedAccessibilityService(Context)},
     * Device Owner API). Иначе запись в настройку дала бы «включён, но не работает»:
     * сервис есть в списке, а система его не поднимает.
     *
     * @return {@code true}, если сервис включён (был или стал)
     */
    public static boolean ensureEnabled(Context context) {
        if (context == null) {
            return false;
        }
        if (isEnabled(context)) {
            return true;
        }
        ensurePermittedAccessibilityService(context);
        return enable(context);
    }

    /**
     * Гарантирует, что <b>наш пакет разрешён</b> списком сторонних accessibility-сервисов
     * ({@code DevicePolicyManager.setPermittedAccessibilityServices}, API 21+).
     *
     * <p><b>Зачем.</b> Если список разрешённых сторонних сервисов ограничен (например, политикой
     * другого администратора), наш сервис включить нельзя: он окажется в настройке включённых,
     * но система его не поднимет — «снимок экрана» (B3), удалённое управление (G10) и контроль
     * foreground-приложения (V40) молча перестанут работать. Мы <b>только добавляем свой
     * пакет</b> к текущему списку (плюс сохраняем уже включённые сервисы — этого требует
     * платформа). Передавать {@code null} («разрешить все сторонние сервисы») <b>запрещено</b>:
     * это сняло бы защиту, а не добавило нам право.
     *
     * <p><b>Почему нельзя «выдать себе право».</b> Для записи в {@code Settings.Secure} нужно
     * {@code WRITE_SECURE_SETTINGS}, но выдать его через Device Owner <b>невозможно</b>:
     * {@code setPermissionGrantState} принимает только runtime-разрешения
     * (AOSP {@code DevicePolicyManagerService}: {@code if (!isRuntimePermission(permission))
     * return false;}, где runtime = {@code protectionLevel == dangerous}), а у
     * {@code WRITE_SECURE_SETTINGS} уровень {@code signature|privileged|development}. Поэтому
     * право выдаётся один раз при развёртывании:
     * {@code adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS}.
     *
     * <p><b>Проверки платформы:</b> вызывать может только Device Owner (владелец профиля);
     * отдельного {@code uses-policy} в {@code device_admin.xml} политика <b>не требует</b>
     * (проверено по AOSP: {@code isDefaultDeviceOwner(caller) || isProfileOwner(caller)}).
     * Вызов возвращает {@code false}, если список не содержит <i>уже включённых</i> сторонних
     * сервисов, поэтому список строится из текущего значения настройки
     * ({@link #permittedAllowlist(List, List, String)}).
     *
     * @return {@code true} — наш пакет разрешён (был или стал) либо список не ограничен;
     *         {@code false} — нет прав Device Owner, вызов отклонён платформой или сбой чтения
     */
    public static boolean ensurePermittedAccessibilityService(Context context) {
        if (context == null || !Utils.isDeviceOwner(context)) {
            return false;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            return false;
        }
        try {
            // null = список не ограничен (любой сторонний сервис разрешён) — ничего не меняем.
            List<String> permitted = dpm.getPermittedAccessibilityServices(admin);
            if (permitted == null) {
                return true;
            }
            String ownPackage = context.getPackageName();
            if (permitted.contains(ownPackage)) {
                // Уже разрешён: лишний вызов платформы не делаем (журнал не «шумит»).
                return true;
            }
            List<String> updated = permittedAllowlist(permitted,
                    componentsOf(getEnabledServicesValue(context)), ownPackage);
            boolean applied = dpm.setPermittedAccessibilityServices(admin, updated);
            if (applied) {
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Accessibility allowlist extended: own service permitted");
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Accessibility allowlist NOT updated: our service may stay inoperative");
            }
            return applied;
        } catch (Exception e) {
            // SecurityException — не Device Owner/владелец профиля. Наружу не выпускаем.
            Log.w(Const.LOG_TAG, "ensurePermittedAccessibilityService failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Строит список пакетов для {@code setPermittedAccessibilityServices}: текущий список +
     * наш пакет + пакеты <b>уже включённых</b> сервисов.
     *
     * <p>Последнее — не «на всякий случай»: платформа отклоняет вызов, если в списке нет
     * включённого стороннего сервиса (AOSP: {@code checkPackagesInPermittedListOrSystem(...)
     * → return false}), и тогда наша политика молча не применилась бы.
     *
     * <p>Чистая функция (JVM-тесты): порядок сохраняется, дубликаты и мусорные токены
     * (флаги вида {@code "0"}, пустые строки, компоненты с {@code '/'}) отбрасываются.
     *
     * @param permitted         текущий список разрешённых пакетов ({@code null} — не ограничен)
     * @param enabledComponents компоненты из {@code ENABLED_ACCESSIBILITY_SERVICES}
     * @param ownPackage        наш пакет
     */
    public static List<String> permittedAllowlist(List<String> permitted,
            List<String> enabledComponents, String ownPackage) {
        List<String> result = new ArrayList<String>();
        if (permitted != null) {
            for (String pkg : permitted) {
                addPackage(result, pkg);
            }
        }
        addPackage(result, ownPackage);
        if (enabledComponents != null) {
            for (String component : enabledComponents) {
                if (component == null) {
                    continue;
                }
                int slash = component.indexOf('/');
                if (slash > 0) {
                    addPackage(result, component.substring(0, slash));
                }
            }
        }
        return result;
    }

    /** Добавляет имя пакета в список, если оно корректно и ещё не добавлено. */
    private static void addPackage(List<String> target, String pkg) {
        if (target == null || pkg == null) {
            return;
        }
        String trimmed = pkg.trim();
        if (isPackageToken(trimmed) && !target.contains(trimmed)) {
            target.add(trimmed);
        }
    }

    /**
     * Является ли токен именем пакета. Отсекает флаги («0»), компоненты с «/», пустые строки
     * и прочий мусор, который встречается в живых значениях настроек: невалидное имя в списке
     * разрешённых бессмысленно (платформа его не сопоставит), а лишний вызов — шум.
     */
    public static boolean isPackageToken(String value) {
        if (value == null || value.isEmpty() || value.indexOf('.') <= 0) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }

    /** Токен является компонентом (а не флагом): содержит {@code '/'}. */
    public static boolean isComponentToken(String token) {
        return token != null && token.indexOf('/') >= 0;
    }

    /** Разбивает значение настройки на токены (компоненты и флаги) по {@code ':'}. */
    public static List<String> splitTokens(String rawValue) {
        List<String> tokens = new ArrayList<String>();
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return tokens;
        }
        for (String token : rawValue.split(SEPARATOR)) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }

    /** Компоненты сервисов из значения настройки (флаги отбрасываются). */
    public static List<String> componentsOf(String rawValue) {
        List<String> components = new ArrayList<String>();
        for (String token : splitTokens(rawValue)) {
            if (isComponentToken(token)) {
                components.add(token);
            }
        }
        return components;
    }

    /**
     * Добавляет компонент к значению настройки, не теряя ни одного существующего токена
     * (включая флаги чужих сервисов). Если компонент уже есть — значение не меняется.
     */
    public static String addComponent(String rawValue, String component) {
        if (component == null || component.trim().isEmpty()) {
            return normalize(rawValue);
        }
        List<String> tokens = splitTokens(rawValue);
        if (tokens.contains(component)) {
            return normalize(rawValue);
        }
        tokens.add(component);
        return join(tokens);
    }

    /**
     * Удаляет компонент (вместе с его флагом), не трогая остальные.
     *
     * <p>Флаг — отдельный токен без {@code '/'}, идущий сразу за своим компонентом:
     * оставить его после удаления значило бы приписать флаг чужому сервису.
     */
    public static String removeComponent(String rawValue, String component) {
        List<String> kept = new ArrayList<String>();
        boolean skipFollowingFlag = false;
        for (String token : splitTokens(rawValue)) {
            if (isComponentToken(token)) {
                skipFollowingFlag = component != null && component.equals(token);
                if (!skipFollowingFlag) {
                    kept.add(token);
                }
            } else if (!skipFollowingFlag) {
                kept.add(token);
            }
        }
        return join(kept);
    }

    /** Собирает токены обратно в значение настройки (без хвостового разделителя). */
    public static String join(List<String> tokens) {
        StringBuilder builder = new StringBuilder();
        if (tokens != null) {
            for (String token : tokens) {
                if (token == null || token.trim().isEmpty()) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append(SEPARATOR);
                }
                builder.append(token);
            }
        }
        return builder.toString();
    }

    /** Приводит значение к каноническому виду (без пустых токенов и лишних разделителей). */
    public static String normalize(String rawValue) {
        return join(splitTokens(rawValue));
    }

    // ---------------------------------------------------------------------------------------
    // Обёртки над настройками: вынесены отдельно, чтобы тестируемая логика не зависела от Context
    // ---------------------------------------------------------------------------------------

    private static String getEnabledServicesValue(Context context) {
        try {
            return Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        } catch (Exception e) {
            return null;
        }
    }

    private static int getAccessibilityEnabledFlag(Context context) {
        try {
            return Settings.Secure.getInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    Const.ACCESSIBILITY_FLAG_DISABLED);
        } catch (Exception e) {
            return Const.ACCESSIBILITY_FLAG_DISABLED;
        }
    }
}
