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

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import kz.qurity.mdm.launcher.util.WifiShutdownPolicy;

/**
 * Клиент микропомощника «Wi-Fi off» ({@code kz.qurity.mdm.wifioff}, {@code targetSdk 28}):
 * проверка наличия и <b>подписи</b>, отправка команды (broadcast).
 *
 * <p><b>Зачем.</b> Платформа отвергает {@code setWifiEnabled} нашему приложению
 * ({@code targetSdk 36}) на Android 10 и ниже — переключение радио возможно только помощником,
 * подписанным <b>тем же ключом</b> (иначе {@code signature}-разрешение не пропустит вызов) и
 * объявившим у себя это разрешение. Спецификация — {@code memory-bank/plan-wifi-off-helper-apk.md}.
 *
 * <p><b>Почему проверка подписи тут, а не «пусть откажет платформа».</b> Отказ платформы — это
 * {@code SecurityException} без объяснения причины; заранее видно, что помощник чужой, и в лог
 * уходит понятная запись вместо «не работает и непонятно почему».
 *
 * <p><b>Кэш.</b> Положительный результат (наличие + совпадение подписи) кэшируется: сверка не
 * повторяется на каждой синхронизации. Отрицательный — <b>не</b> кэшируется (помощник могли
 * установить позже), а при сбое старта кэш сбрасывается: пакет могли удалить/переустановить.
 *
 * <p><b>Решение об успехе принимает вызывающий — чтением состояния радио.</b> Ответ помощника
 * диагностический («принял» ≠ «состояние изменилось»); так же сделано и внутри помощника.
 *
 * <p><b>Безопасность.</b> Значения Wi-Fi (SSID/пароли) не читаются и не логируются
 * ({@code 04-security-mdm.md} §1.2): наружу идут только {@code ok} и код ошибки.
 */
final class WifiOffHelperClient {

    private static final String PREFS = "qmdm_wifi_helper";
    private static final String KEY_STATE = "helper_state";

    /** Состояние пригодности помощника: только {@link #STATE_OK} означает «можно вызывать». */
    static final String STATE_OK = "ok";
    /** API 30+: переключение радио доступно самому приложению — помощник не нужен. */
    static final String STATE_NOT_NEEDED = "not_needed";
    /** Пакет помощника не установлен (или подпись не читается). */
    static final String STATE_MISSING = "missing";
    /** Помощник установлен, но подписан чужим ключом. */
    static final String STATE_MISMATCH = "mismatch";
    /** Подпись совпала, но МЫ не объявили его разрешение — платформа откажет в вызове. */
    static final String STATE_NO_PERMISSION = "no_permission";

    private WifiOffHelperClient() {
        // утилитный класс
    }

    /** Итог отправки команды: {@code sent} — команда отправлена; {@code error} — причина (nullable). */
    static final class Result {
        final boolean sent;
        final String error;

        Result(boolean sent, String error) {
            this.sent = sent;
            this.error = error;
        }
    }

    /**
     * Состояние пригодности помощника (для решения о вызове и для понятного сообщения в журнале).
     *
     * <p>Порядок проверок — от «внешнего» к «своему»: так причина в логе получается точной
     * («не установлен» / «чужая подпись» / «мы не объявили разрешение» лечатся по-разному).
     * Положительный результат кэшируется, отрицательный перепроверяется: помощник могли
     * установить после первой попытки.
     */
    static String state(Context context) {
        if (context == null) {
            return STATE_MISSING;
        }
        // API 30+: платформа переключает радио для Device Owner сама — помощник не нужен.
        if (WifiShutdownPolicy.decideHelper(Build.VERSION.SDK_INT, true, true)
                != WifiShutdownPolicy.HelperDecision.CALL) {
            return STATE_NOT_NEEDED;
        }
        SharedPreferences prefs = prefs(context);
        if (STATE_OK.equals(prefs.getString(KEY_STATE, ""))) {
            return STATE_OK;
        }
        String detected = detect(context);
        prefs.edit().putString(KEY_STATE, detected).apply();
        return detected;
    }

    /** Пригоден ли помощник к вызову (установлен, подписан нашим ключом и разрешение объявлено). */
    static boolean isUsable(Context context) {
        return STATE_OK.equals(state(context));
    }

    /**
     * Отправляет команду помощнику. <b>Ответа нет осознанно</b> (дефект 3, найденный на
     * устройстве 2026-12-23): попытка передать свой {@code ResultReceiver} в другой процесс
     * обрушивала помощника —
     * {@code BadParcelableException: ClassNotFoundException when unmarshalling: <обфусцированный класс>}
     * (получатель обязан уметь создать класс из extra, а класс лаунчера ему неизвестен).
     * Факт изменения состояния проверяет вызывающий <b>чтением</b> радио — это и есть надёжная
     * проверка, ответ помощника был лишь диагностикой.
     *
     * @param state {@link WifiShutdownPolicy#STATE_ENABLE} | {@link WifiShutdownPolicy#STATE_DISABLE}
     * @return результат отправки ({@code sent=false} — не отправлено, причина в {@code error})
     */
    static Result call(Context context, String state) {
        if (context == null || state == null) {
            return new Result(false, "bad_state");
        }
        Intent intent = new Intent(WifiShutdownPolicy.HELPER_ACTION);
        intent.setClassName(WifiShutdownPolicy.HELPER_PACKAGE, WifiShutdownPolicy.HELPER_RECEIVER);
        intent.putExtra(WifiShutdownPolicy.HELPER_EXTRA_STATE, state);
        // У помощника нет активностей, пользователь его не запускает: процесс может быть
        // в «stopped»-состоянии, а такому приложению broadcast без этого флага не доставляется.
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        try {
            // Явный broadcast: в отличие от startService он НЕ подпадает под запрет фонового
            // старта сервисов (Android 8+), из-за которого первая версия (Service) не работала
            // из фонового лаунчера — дефект найден прогоном на RF8NA0A7SPB 2026-12-23.
            context.sendBroadcast(intent);
            return new Result(true, null);
        } catch (Exception e) {
            // SecurityException (нет разрешения/чужая подпись), иные сбои отправки:
            // кэш сбрасываем — состояние пакета могло измениться.
            invalidate(context);
            return new Result(false, "send_failed:" + e.getClass().getSimpleName());
        }
    }

    /** Наличие пакета + совпадение подписи + объявленное у НАС разрешение (см. {@link #state}). */
    private static String detect(Context context) {
        List<String> helper = digests(context, WifiShutdownPolicy.HELPER_PACKAGE);
        if (helper == null) {
            return STATE_MISSING;
        }
        List<String> own = digests(context, context.getPackageName());
        if (!WifiShutdownPolicy.signatureMatches(helper, own)) {
            return STATE_MISMATCH;
        }
        // Подпись совпала, но вызов всё равно невозможен, если разрешение не объявлено у нас:
        // платформа отвечает SecurityException (дефект, найденный на устройстве 2026-12-23).
        return hasOwnPermission(context) ? STATE_OK : STATE_NO_PERMISSION;
    }

    /** Объявлено ли у нас разрешение помощника — платформа требует его помимо совпадения подписи. */
    private static boolean hasOwnPermission(Context context) {
        try {
            return context.checkSelfPermission(WifiShutdownPolicy.HELPER_PERMISSION)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * SHA-256 отпечатки сертификатов подписи пакета. {@code null} = «не удалось прочитать»
     * (пакета нет или подпись недоступна) — это <b>не</b> «совпало».
     */
    @SuppressWarnings("deprecation")
    private static List<String> digests(Context context, String packageName) {
        PackageManager pm = context.getPackageManager();
        if (pm == null) {
            return null;
        }
        try {
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info =
                        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo signing = info == null ? null : info.signingInfo;
                if (signing == null) {
                    return null;
                }
                signatures = signing.hasMultipleSigners()
                        ? signing.getApkContentsSigners()
                        : signing.getSigningCertificateHistory();
            } else {
                PackageInfo info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
                signatures = info == null ? null : info.signatures;
            }
            if (signatures == null) {
                return null;
            }
            List<String> result = new ArrayList<>(signatures.length);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signature : signatures) {
                if (signature != null) {
                    result.add(hex(digest.digest(signature.toByteArray())));
                }
            }
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(Character.forDigit((b >> 4) & 0xF, 16));
            builder.append(Character.forDigit(b & 0xF, 16));
        }
        return builder.toString().toUpperCase(Locale.US);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void invalidate(Context context) {
        prefs(context).edit().remove(KEY_STATE).apply();
    }

    /** Сброс кэша «помощник пригоден» — вызывается вызывающим, когда команда не сработала. */
    static void invalidateCache(Context context) {
        if (context != null) {
            invalidate(context);
        }
    }
}
