/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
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

package kz.qurity.mdm.launcher.server;


import kz.qurity.mdm.launcher.db.LocationTable;
import kz.qurity.mdm.launcher.json.AppInventoryRequest;
import kz.qurity.mdm.launcher.json.ArtifactDeclareRequest;
import kz.qurity.mdm.launcher.json.ArtifactDeclareResponse;
import kz.qurity.mdm.launcher.json.ArtifactStatusRequest;
import kz.qurity.mdm.launcher.json.DetailedInfo;
import kz.qurity.mdm.launcher.json.DetailedInfoConfigResponse;
import kz.qurity.mdm.launcher.json.DeviceCreateOptions;
import kz.qurity.mdm.launcher.json.DeviceInfo;
import kz.qurity.mdm.launcher.json.DeviceSecurityReport;
import kz.qurity.mdm.launcher.json.FileListingRequest;
import kz.qurity.mdm.launcher.json.MessageAckRequest;
import kz.qurity.mdm.launcher.json.PushResponse;
import kz.qurity.mdm.launcher.json.RemoteClaimRequest;
import kz.qurity.mdm.launcher.json.RemoteClaimResponse;
import kz.qurity.mdm.launcher.json.RemoteCloseRequest;
import kz.qurity.mdm.launcher.json.RemoteLogConfigResponse;
import kz.qurity.mdm.launcher.json.RemoteLogItem;
import kz.qurity.mdm.launcher.json.ServerConfigResponse;

import java.util.List;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

public interface ServerService {

    static final String REQUEST_SIGNATURE_HEADER = "X-Request-Signature";
    static final String CPU_ARCH_HEADER = "X-CPU-Arch";

    @POST("{project}/rest/public/sync/configuration/{number}")
    Call<ResponseBody> createAndGetRawServerConfig(@Path("project") String project,
                                                   @Path("number") String number,
                                                   @Header(REQUEST_SIGNATURE_HEADER) String signature,
                                                   @Header(CPU_ARCH_HEADER) String cpuArch,
                                                   @Body DeviceCreateOptions createOptions);

    @GET("{project}/rest/public/sync/configuration/{number}")
    Call<ResponseBody> getRawServerConfig(@Path("project") String project,
                                          @Path("number") String number,
                                          @Header(REQUEST_SIGNATURE_HEADER) String signature,
                                          @Header(CPU_ARCH_HEADER) String cpuArch);

    @POST("{project}/rest/public/sync/configuration/{number}")
    Call<ServerConfigResponse> createAndGetServerConfig(@Path("project") String project,
                                                        @Path("number") String number,
                                                        @Header(REQUEST_SIGNATURE_HEADER) String signature,
                                                        @Header(CPU_ARCH_HEADER) String cpuArch,
                                                        @Body DeviceCreateOptions createOptions);

    @GET("{project}/rest/public/sync/configuration/{number}")
    Call<ServerConfigResponse> getServerConfig(@Path("project") String project,
                                               @Path("number") String number,
                                               @Header(REQUEST_SIGNATURE_HEADER) String signature,
                                               @Header(CPU_ARCH_HEADER) String cpuArch);

    @POST("{project}/rest/public/sync/info")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendDevice(@Path("project") String project, @Body DeviceInfo deviceInfo);

    @GET("{project}/rest/notifications/device/{number}")
    Call<PushResponse> queryPushNotifications(@Path("project") String project, @Path("number") String number);

    @GET( "{project}/rest/plugins/devicelog/log/rules/{number}" )
    Call<RemoteLogConfigResponse> getRemoteLogConfig(@Path("project") String project, @Path("number") String number);

    @POST("{project}/rest/plugins/devicelog/log/list/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendLogs(@Path("project") String project, @Path("number") String number, @Body List<RemoteLogItem> logItems);

    @PUT("{project}/rest/plugins/deviceinfo/deviceinfo/public/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendDetailedInfo(@Path("project") String project, @Path("number") String number, @Body List<DetailedInfo> infoItems);

    @PUT("{project}/rest/plugins/devicelocations/public/update/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendLocations(@Path("project") String project, @Path("number") String number, @Body List<LocationTable.Location> locationItems);

    @GET( "{project}/rest/plugins/deviceinfo/deviceinfo-plugin-settings/device/{number}" )
    Call<DetailedInfoConfigResponse> getDetailedInfoConfig(@Path("project") String project, @Path("number") String number);

    @POST("{project}/rest/plugins/devicereset/public/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> confirmDeviceReset(@Path("project") String project, @Path("number") String number, @Body DeviceInfo deviceInfo);

    @POST("{project}/rest/plugins/devicereset/public/reboot/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> confirmReboot(@Path("project") String project, @Path("number") String number, @Body DeviceInfo deviceInfo);

    @POST("{project}/rest/plugins/devicereset/public/password/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> confirmPasswordReset(@Path("project") String project, @Path("number") String number, @Body DeviceInfo deviceInfo);

    // ==================== Удалённая поддержка (B3) ====================

    /**
     * Заявка на выгрузку артефакта: устройство сообщает размер и SHA-256 содержимого и
     * получает одноразовый токен. Запрос подписан HMAC — как и остальной контур.
     */
    @POST("{project}/rest/artifacts/declare/{number}")
    @Headers("Content-Type: application/json")
    Call<ArtifactDeclareResponse> declareArtifact(@Path("project") String project,
                                                  @Path("number") String number,
                                                  @Body ArtifactDeclareRequest request);

    /**
     * Выгрузка содержимого по одноразовому токену.
     *
     * <p><b>Тело — сырые байты</b>, поэтому HMAC-подпись здесь не ставится
     * (см. {@code SignatureInterceptor}): она строится по телу как UTF-8-строке и бинарный
     * снимок испортила бы. Роль подписи выполняет сам токен (одноразовый, привязан к
     * устройству, ограничен по времени).
     */
    @POST("{project}/rest/artifacts/upload/{token}")
    @Headers("Content-Type: application/octet-stream")
    Call<ResponseBody> uploadArtifactContent(@Path("project") String project,
                                             @Path("token") String token,
                                             @Body RequestBody body);

    /** Снимок каталога устройства (ответ на команду {@code listFiles}). */
    @PUT("{project}/rest/plugins/devicefiles/list/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendFileListing(@Path("project") String project,
                                       @Path("number") String number,
                                       @Body FileListingRequest listing);

    /** Снимок списка установленных приложений (ответ на команду {@code scanApps}, V41). */
    @PUT("{project}/rest/plugins/deviceapps/list/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> sendAppInventory(@Path("project") String project,
                                        @Path("number") String number,
                                        @Body AppInventoryRequest inventory);

    /**
     * Подтверждение сообщения администратора (Этап 1): {@code DELIVERED} — показано,
     * {@code READ} — «Ознакомлен».
     *
     * <p>Нужно потому, что публикация push в брокер означает лишь «брокер принял»: без этого
     * вызова сервер не знал бы, увидел ли сообщение человек.
     */
    @POST("{project}/rest/plugins/devicemessages/public/{number}/ack")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> ackMessage(@Path("project") String project,
                                  @Path("number") String number,
                                  @Body MessageAckRequest request);

    /** Отчёт о судьбе артефакта ({@code READY}/{@code FAILED}). */
    @POST("{project}/rest/plugins/devicefiles/artifact/{number}/status")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> reportArtifactStatus(@Path("project") String project,
                                            @Path("number") String number,
                                            @Body ArtifactStatusRequest status);

    /**
     * Отчёт о состоянии безопасности устройства (G9): статус шифрования, активность VPN,
     * число установленных CA. Секретов не содержит — только состояние.
     */
    @POST("{project}/rest/devicesecurity/public/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> reportDeviceSecurity(@Path("project") String project,
                                            @Path("number") String number,
                                            @Body DeviceSecurityReport report);

    // ==================== Удалённое управление (G10) ====================

    /**
     * Подтверждение готовности устройства к сессии: выдаёт одноразовый токен.
     *
     * <p>Подпись HMAC ставится автоматически ({@code SignatureInterceptor}), как и у
     * остального контура: именно ею подтверждается, что устройство — это оно, а не кто-то,
     * заявляющий готовность за него.
     *
     * <p><b>Токен получают здесь, а не из push.</b> Push идёт через брокер (MQTT/polling) —
     * это не место для секретов: токен выдаётся по подписанному запросу, после проверки
     * политики на сервере.
     */
    @POST("{project}/rest/remote/claim/{number}")
    @Headers("Content-Type: application/json")
    Call<RemoteClaimResponse> claimRemoteSession(@Path("project") String project,
                                                 @Path("number") String number,
                                                 @Body RemoteClaimRequest request);

    /**
     * Отчёт о завершении сессии: причина + счётчик кадров.
     *
     * <p>Без этого вызова сервер не узнал бы, что сессия закончилась, и в панели осталась бы
     * «висящая» запись, а устройство нельзя было бы подключить повторно.
     */
    @POST("{project}/rest/remote/close/{number}")
    @Headers("Content-Type: application/json")
    Call<ResponseBody> closeRemoteSession(@Path("project") String project,
                                          @Path("number") String number,
                                          @Body RemoteCloseRequest request);

}
