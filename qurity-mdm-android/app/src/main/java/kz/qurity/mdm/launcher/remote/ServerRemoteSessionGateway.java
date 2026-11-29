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

package kz.qurity.mdm.launcher.remote;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.RemoteClaimRequest;
import kz.qurity.mdm.launcher.json.RemoteClaimResponse;
import kz.qurity.mdm.launcher.json.RemoteCloseRequest;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import retrofit2.Response;

/**
 * Получение параметров сессии через контур устройств (G10).
 *
 * <p><b>Подпись и двухсерверность — как везде в проекте.</b> {@code claim} идёт по HMAC-подписи
 * (её ставит {@code SignatureInterceptor}), а при сбое вызова обязателен fallback на вторичный
 * сервер ({@code 01-android-client.md}): иначе при недоступности основного сервера устройство
 * «теряло» бы способность подключаться, хотя резервный канал жив.
 *
 * <p><b>Отказы различаются по смыслу, а не «ошибка/не ошибка».</b> Политика отказывает
 * ({@code 403}) или версия не подходит ({@code 409}) — повторять бессмысленно; сетевой сбой или
 * {@code 5xx} — имеет смысл. Смешать их значило бы либо ретраить запрет, либо сдаваться при
 * временном сбое.
 *
 * <p><b>Токен не логируется</b> ({@code 04-security-mdm.md} §1.2): в журнал попадает только
 * идентификатор сессии, а из ошибок — исключительно тип.
 */
public class ServerRemoteSessionGateway implements RemoteSessionGateway {

    private final Context context;
    private final String deviceId;
    private final SettingsHelper settings;

    public ServerRemoteSessionGateway(Context context, String deviceId) {
        // ApplicationContext: гейтвей переживает активити (сервис долгоживущий).
        this.context = context.getApplicationContext();
        this.deviceId = deviceId;
        this.settings = SettingsHelper.getInstance(this.context);
    }

    @Override
    public ClaimResult claim() {
        RemoteClaimRequest request = new RemoteClaimRequest(
                Build.VERSION.SDK_INT, true, RemoteControlProtocol.VERSION);

        // Сначала основной сервер, затем вторичный — обязательный порядок проекта.
        ClaimResult primary = claimOn(getPrimaryService(), request);
        if (primary.getStatus() == ClaimResult.Status.OK) {
            return primary;
        }
        if (primary.getStatus() == ClaimResult.Status.REJECTED) {
            // Отказ политики одинаков на обоих серверах: повторять на резервном не нужно
            // и вредно — это лишний отказ в журнале резервного сервера.
            return primary;
        }
        Log.i(Const.LOG_TAG, "Remote control: claim failed on primary, trying secondary");
        return claimOn(getSecondaryService(), request);
    }

    /** Подтверждение на конкретном сервисе: используется и для primary, и для secondary. */
    private ClaimResult claimOn(ServerService service, RemoteClaimRequest request) {
        if (service == null) {
            return ClaimResult.retryable("Сервис недоступен");
        }
        try {
            Response<RemoteClaimResponse> response = service
                    .claimRemoteSession(BuildConfig.SERVER_PROJECT, deviceId, request)
                    .execute();
            if (response.isSuccessful() && response.body() != null) {
                RemoteClaimResponse body = response.body();
                if (body.getSessionToken() == null || body.getSessionToken().isEmpty()) {
                    // Успех без токена: сервер «сказал да», но подключаться нечем.
                    return ClaimResult.retryable("Сервер не выдал токен");
                }
                return ClaimResult.ok(new RemoteSessionClaim(
                        body.getSessionId() == null ? 0L : body.getSessionId(),
                        body.getSessionToken(),
                        body.getExpiresAt(),
                        body.getFps(),
                        body.getMaxWidth(),
                        body.getMaxLongSide(),
                        body.isInjectionAllowed(),
                        body.getStreamPath()));
            }
            int code = response.code();
            if (code == 403 || code == 409) {
                // Политика или версия Android: это решение сервера, а не сбой.
                return ClaimResult.rejected("Сессия отклонена сервером (" + code + ")");
            }
            return ClaimResult.retryable("Ответ сервера " + code);
        } catch (Exception e) {
            // Сеть/таймаут: сообщение может содержать адрес, поэтому только тип ошибки.
            return ClaimResult.retryable(e.getClass().getSimpleName());
        }
    }

    @Override
    public void close(RemoteControlSession.CloseReason reason, long framesSent, String errorMessage) {
        RemoteCloseRequest request = new RemoteCloseRequest(reason.name(), framesSent, errorMessage);
        if (!closeOn(getPrimaryService(), request)) {
            // Отчёт обязан дойти: без него в панели осталась бы «висящая» сессия, а устройство
            // нельзя было бы подключить повторно (409 «уже есть активная сессия»).
            Log.i(Const.LOG_TAG, "Remote control: close report failed on primary, trying secondary");
            closeOn(getSecondaryService(), request);
        }
    }

    private boolean closeOn(ServerService service, RemoteCloseRequest request) {
        if (service == null) {
            return false;
        }
        try {
            return service.closeRemoteSession(BuildConfig.SERVER_PROJECT, deviceId, request)
                    .execute().isSuccessful();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG,
                    "Remote control: close report failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    @Override
    public String streamUrl(RemoteSessionClaim claim) {
        // Адрес берётся из настроек (устройство могло уйти на другой сервер), и только
        // при их отсутствии — из сборки. Иначе после смены URL сессия подключалась бы «в никуда».
        String baseUrl = settings.getBaseUrl();
        if (baseUrl == null || baseUrl.isEmpty()) {
            baseUrl = BuildConfig.BASE_URL;
        }
        return OkHttpTransportChannel.buildStreamUrl(
                baseUrl, claim.getStreamPath(), claim.getToken());
    }

    private ServerService getPrimaryService() {
        try {
            return ServerServiceKeeper.getServerServiceInstance(context);
        } catch (Exception e) {
            return null;
        }
    }

    private ServerService getSecondaryService() {
        try {
            return ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        } catch (Exception e) {
            return null;
        }
    }
}
