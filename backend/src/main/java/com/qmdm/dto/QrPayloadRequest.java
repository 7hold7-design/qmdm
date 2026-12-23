package com.qmdm.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * Параметры «генератора QR-кода» для группы (`POST /api/groups/{id}/qr-payload`).
 *
 * <p><b>Все поля необязательны.</b> Пустое значение означает «как настроено»: адрес APK —
 * из настроек сервера / каталога «Приложения», checksum — из каталога / настроек. Поля нужны,
 * чтобы администратор мог собрать QR для случая, когда APK ещё не заведён в панели, либо
 * задать дополнительные записи {@code ADMIN_EXTRAS_BUNDLE}.
 *
 * <p><b>Недоверенный ввод</b> ({@code 04-security-mdm.md} §2): размеры ограничены, адрес обязан
 * быть {@code http(s)} (иначе мастер настройки не сможет скачать APK), checksum — только
 * base64url-символы. Ключи {@code extraBundle}, которыми управляет генератор, отсекаются
 * в {@code QrProvisioningService} (они не должны подменять адрес сервера/группу).
 */
@Data
public class QrPayloadRequest {

    /** Конфигурация (id) — переопределение; пусто → конфигурация узла по умолчанию. */
    @Size(max = 255, message = "configurationId: не более 255 символов")
    private String configurationId;

    /** URL APK DPC (download location); пусто → из настроек сервера / каталога «Приложения». */
    @Size(max = 2048, message = "downloadLocation: не более 2048 символов")
    @Pattern(regexp = "^$|^https?://.+",
            message = "downloadLocation: должен начинаться с http:// или https://")
    private String downloadLocation;

    /** Signature checksum APK; пусто → из каталога «Приложения» / настроек сервера. */
    @Size(max = 128, message = "signatureChecksum: не более 128 символов")
    @Pattern(regexp = "^$|[A-Za-z0-9_\\-=]{16,128}",
            message = "signatureChecksum: только base64url-символы (A-Z a-z 0-9 _ - =)")
    private String signatureChecksum;

    /**
     * Как устройство выбирает <b>свой</b> идентификатор при развёртывании групповым QR
     * ({@code kz.qurity.mdm.DEVICE_ID_USE}): {@code serial} (по серийному номеру, по умолчанию)
     * или {@code imei}. Без этого ключа клиент спрашивает ID у человека (сборка
     * {@code DEVICE_ID_CHOICE = "user"}) — для многоразового кода группы это неприемлемо.
     * Пусто → сервер подставляет {@code serial}.
     */
    @Size(max = 16, message = "deviceIdUse: не более 16 символов")
    @Pattern(regexp = "^$|(?i)(imei|serial)", message = "deviceIdUse: допустимы imei или serial")
    private String deviceIdUse;

    /**
     * Wi-Fi для развёртывания — задаётся вручную, когда сети нет в конфигурации либо нужна
     * другая сеть. Пустой SSID = «взять Wi-Fi из конфигурации». <b>Пароль — учётные данные:</b>
     * в логи не попадает, в аудите не сохраняется ({@code 04-security-mdm.md} §1.2).
     */
    @Size(max = 64, message = "wifiSsid: не более 64 символов")
    private String wifiSsid;

    /** Пароль Wi-Fi (WPA/WEP/EAP). При {@code wifiSecurity = NONE} не передаётся. */
    @Size(max = 256, message = "wifiPassword: не более 256 символов")
    private String wifiPassword;

    /** Тип защиты Wi-Fi: {@code WPA} (WPA/WPA2/WPA3-PSK), {@code WEP}, {@code EAP}, {@code NONE}. */
    @Size(max = 16, message = "wifiSecurity: не более 16 символов")
    @Pattern(regexp = "^$|(?i)(WPA|WPA2|WPA3|SAE|WEP|EAP|NONE)$",
            message = "wifiSecurity: допустимы WPA, WEP, EAP, NONE")
    private String wifiSecurity;

    /**
     * Дополнительные записи {@code PROVISIONING_ADMIN_EXTRAS_BUNDLE}. Ключи, которыми управляет
     * генератор ({@code kz.qurity.mdm.BASE_URL}, {@code GROUP}, {@code CONFIG}, {@code DEVICE_ID},
     * {@code DEVICE_ID_USE}, {@code APN}, {@code SERVER_PROJECT}, {@code SECONDARY_BASE_URL},
     * {@code mdmServerUrl}), игнорируются.
     */
    @Size(max = 50, message = "extraBundle: не более 50 записей")
    private Map<String, String> extraBundle;

    /**
     * APN для применения сразу при развёртывании ({@code kz.qurity.mdm.APN}). Пусто → берём APN
     * выбранной конфигурации (если у неё включён {@code apnOverrideEnabled}).
     * Пароль — учётные данные: в ответе панели не возвращается.
     */
    @Valid
    private QrApnRequest apn;

    /**
     * Разрешить передачу данных в роуминге <b>при развёртывании</b> ({@code kz.qurity.mdm.DATA_ROAMING}).
     * Нужно, когда APN оператора работает только в роуминге: конфигурация приедет лишь по связи,
     * значит флаг обязан попасть в QR. Пусто → берём значение из выбранной конфигурации.
     */
    private Boolean allowDataRoaming;
}
