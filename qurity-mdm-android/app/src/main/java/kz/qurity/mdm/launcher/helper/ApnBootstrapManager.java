package kz.qurity.mdm.launcher.helper;

import android.content.Context;

import java.util.List;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ApnSettings;
import kz.qurity.mdm.launcher.util.QrApnCrypto;
import kz.qurity.mdm.launcher.util.QrApnPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Применение APN, пришедшего в QR-коде развёртывания (bootstrap до первой синхронизации).
 *
 * <p><b>Задача.</b> На закрытой APN устройство без мобильных данных не дойдёт до сервера, а APN из
 * конфигурации приезжает только по связи — замкнутый круг ({@code memory-bank/plan-qr-apn.md} §1).
 * Поэтому APN кладётся в extras провижининга, сохраняется в настройки и применяется здесь как
 * override APN.
 *
 * <p><b>Когда вызывать.</b> Только пока конфигурации ещё нет: после первой успешной синхронизации
 * владельцем записей становится конфигурация ({@code ApnPolicyManager.apply}). Точки вызова:
 * завершение провижининга ({@code AdminReceiver.onProfileProvisioningComplete}), первый шаг
 * синхронизации ({@code GetServerConfigTask}) и старт лаунчера ({@code MainActivity.startServices},
 * пока конфигурация не получена). Вызов <b>идемпотентен</b>: при неизменных записях APN не
 * переписываются (сравнение подписи в {@code ApnPolicyManager}).
 *
 * <p><b>Wi-Fi гасится, как только APN реально применён</b> (мобильный канал поднят). Роуминг для
 * этого <b>не требуется</b>: при активном APN Wi-Fi «перехватывает» трафик, а сервер MDM доступен
 * лишь через точку доступа — значит оставленный Wi-Fi не даёт устройству дойти до сервера
 * (дефект 2026-12-22: «при развёртывании по QR Wi-Fi не отключается, нужно вручную»).
 *
 * <p><b>Секреты.</b> В лог идут только количество и имена точек — значения полей (в т.ч. пароль
 * APN) не выводятся никогда ({@code 04-security-mdm.md} §1.2).
 */
public final class ApnBootstrapManager {

    private ApnBootstrapManager() {
    }

    /** Применяет network-bootstrap из QR: роуминг → APN → (при наличии APN) выключение Wi-Fi. */
    public static void apply(Context context) {
        if (context == null) {
            return;
        }
        SettingsHelper settingsHelper = SettingsHelper.getInstance(context);

        // 1. Роуминг: у части операторов данные доступны только в роуминге — включаем ДО выхода в сеть.
        boolean roamingRequested = "true".equalsIgnoreCase(trimToEmpty(settingsHelper.getQrDataRoaming()));
        if (roamingRequested) {
            Utils.applyDataRoaming(context, true);
        }

        // 2. APN: точка доступа, через которую доступен сервер MDM (qmdm.qrity.kz — только через неё).
        boolean apnRequested = false;
        boolean apnApplied = false;
        String json = settingsHelper.getQrApnJson();
        if (json == null || json.trim().isEmpty()) {
            // Явная запись «данных нет»: иначе прогон на устройстве не отличить от «код вообще
            // не выполнялся» — та же причина, что у лога «изменений нет» в ApnPolicyManager.
            RemoteLogger.log(context, Const.LOG_DEBUG, "APN (QR): no bootstrap payload stored, skipping");
        } else {
            apnRequested = true;
            // Данные APN приходят зашифрованными (enc:v1:, AES-GCM) — пароль не читается сканером.
            // Не расшифровалось (чужой/испорченный QR) — APN не применяем, провижининг не ломаем.
            String plainJson = QrApnCrypto.decryptIfEncrypted(json, BuildConfig.REQUEST_SIGNATURE);
            if (plainJson == null) {
                RemoteLogger.log(context, Const.LOG_WARN, "APN (QR): cannot decrypt payload, skipping");
            } else {
                List<ApnSettings> apns = QrApnPolicy.parse(plainJson);
                if (apns.isEmpty()) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "APN (QR): no applicable entries (name and APN are both required), skipping");
                } else {
                    apnApplied = ApnPolicyManager.applyBootstrap(context, apns);
                    RemoteLogger.log(context, Const.LOG_INFO, "APN (QR): applied " + apns.size()
                            + " entries (" + QrApnPolicy.describe(apns) + "), persisted=" + apnApplied);
                }
            }
        }

        // 3. Wi-Fi гасим, когда мобильный канал реально поднят (APN записан) — независимо от роуминга.
        //    При активном APN Wi-Fi «перехватывает» трафик, а сервер MDM доступен лишь через точку
        //    доступа: оставленный Wi-Fi не даёт устройству дойти до сервера (нужен ручной «выключи
        //    Wi-Fi», чтобы пошёл мобильный канал). Роуминг при этом не обязателен — SIM домашней сети
        //    в нём не нуждаются (memory-bank/plan-data-roaming-apn-crypto.md, итерация 7).
        //    Если APN не применился — Wi-Fi остаётся, иначе устройство осталось бы без связи вовсе.
        if (apnApplied) {
            WifiControlHelper.disableWifi(context);
        } else if (apnRequested) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Wi-Fi left on: APN was not applied, keeping the only available link");
        }
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
