package com.qmdm.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Точка доступа (APN), задаваемая вручную в «генераторе QR-кода» и передаваемая устройству
 * в QR ({@code kz.qurity.mdm.APN}) — чтобы мобильные данные поднялись <b>до</b> первой
 * синхронизации конфигурации (закрытая APN: иначе конфигурация не приедет).
 *
 * <p>Поля повторяют подмножество {@code dto/hmdm/ApnSettings}: то, что имеет смысл задавать
 * руками при развёртывании. {@code @Size(min = 1)} вместо {@code @NotBlank} — объект
 * <b>необязателен</b> (нет APN → поля не проверяются), но если он передан, имя точки и APN
 * обязательны.
 *
 * <p><b>Секрет.</b> {@code password} — учётные данные: уходит в QR (другого пути для
 * провижининга нет) и <b>не</b> возвращается в ответе панели и не пишется в логи
 * ({@code 04-security-mdm.md} §1.2).
 */
@Data
public class QrApnRequest {

    /** Имя точки доступа (обязательно, если объект передан). */
    @Size(min = 1, max = 64, message = "apn.entryName: обязательное поле (до 64 символов)")
    private String entryName;

    /** Имя точки доступа у оператора (обязательно, если объект передан). */
    @Size(min = 1, max = 100, message = "apn.apn: обязательное поле (до 100 символов)")
    private String apn;

    @Size(max = 64, message = "apn.user: не более 64 символов")
    private String user;

    @Size(max = 64, message = "apn.password: не более 64 символов")
    private String password;

    /** MCC — 2–3 цифры. */
    @Pattern(regexp = "^$|^\\d{2,3}$", message = "apn.mcc: 2–3 цифры")
    private String mcc;

    /** MNC — 2–3 цифры. */
    @Pattern(regexp = "^$|^\\d{2,3}$", message = "apn.mnc: 2–3 цифры")
    private String mnc;

    /** 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
    @Min(value = 0, message = "apn.authType: 0–3")
    @Max(value = 3, message = "apn.authType: 0–3")
    private Integer authType;

    /** Битовая маска {@code TelephonyManager.TYPE_*} (1 = default). */
    @Min(value = 0, message = "apn.apnTypes: неотрицательная маска")
    private Integer apnTypes;

    /** 0 IP, 1 IPV6, 2 IPV4V6. */
    @Min(value = 0, message = "apn.protocol: 0–2")
    @Max(value = 2, message = "apn.protocol: 0–2")
    private Integer protocol;

    /** 0 IP, 1 IPV6, 2 IPV4V6. */
    @Min(value = 0, message = "apn.roamingProtocol: 0–2")
    @Max(value = 2, message = "apn.roamingProtocol: 0–2")
    private Integer roamingProtocol;

    private Boolean carrierEnabled;
}
