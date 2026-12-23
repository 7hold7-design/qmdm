package com.qmdm.dto;

import lombok.Data;

import java.util.List;

/**
 * Ответ генерации provisioning-QR для цели развёртывания (панель).
 *
 * <p><b>Зачем DTO, а не сущность/</b>{@code Map}. Контракт наружу читает панель
 * ({@code pages/admin/GroupQr.tsx}); плоская форма фиксирует поля и позволяет
 * добавлять их аддитивно. Секретов в ответе нет: {@code payload} — это
 * provisioning-JSON с адресом сервера, путём группы и URL APK DPC — всё это
 * администратор и так видит в панели.
 */
@Data
public class QrPayloadDto {

    /** JSON-строка provisioning-настроек ({@code android.app.extra.PROVISIONING_*}). */
    private String payload;

    /** Тип цели: {@code GROUP} (расширяемо — например, {@code DEVICE}). */
    private String target;

    /** Идентификатор узла дерева групп. */
    private String groupId;

    /** Имя узла (для подписи в окне). */
    private String groupName;

    /** Путь от корня через «/» — именно это значение уходит устройству. */
    private String groupPath;

    /** Конфигурация, которая будет назначена (если резолвится). */
    private String configurationId;

    /** Имя конфигурации (дублирует значение ключа {@code kz.qurity.mdm.CONFIG}). */
    private String configurationName;

    /** Базовый адрес сервера (для подписи в окне). */
    private String serverUrl;

    /** Фактический URL APK DPC, попавший в QR (download location). */
    private String downloadLocation;

    /** Фактический signature checksum, попавший в QR (если определён). */
    private String signatureChecksum;

    /** Wi-Fi SSID, попавший в QR (вручную или из конфигурации); {@code null} — Wi-Fi не задан. */
    private String wifiSsid;

    /** Тип защиты Wi-Fi в QR: {@code WPA} / {@code WEP} / {@code EAP} / {@code NONE}. */
    private String wifiSecurity;

    /**
     * Как устройство выбирает свой идентификатор в групповом QR ({@code imei}/{@code serial});
     * {@code null} — идентификатор задан явно (QR конкретного устройства).
     */
    private String deviceIdUse;

    /** Ключи дополнительных записей, которые <b>попали</b> в {@code ADMIN_EXTRAS_BUNDLE}. */
    private List<String> extraKeys;

    /**
     * Ключи дополнительных записей, которые <b>отброшены</b> (зарезервированы генератором или
     * превышают лимит). Панель обязана показать их: иначе «запись не добавилась» выглядит как
     * потеря данных.
     */
    private List<String> ignoredExtraKeys;

    /** Имена точек доступа (APN), попавших в QR. <b>Пароль не возвращается.</b> */
    private List<String> apnNames;

    /** Откуда взят APN: {@code MANUAL} (задан в генераторе), {@code CONFIG} (из конфигурации), {@code NONE}. */
    private String apnSource;

    /**
     * Разрешена ли передача данных в роуминге при развёртывании ({@code kz.qurity.mdm.DATA_ROAMING}
     * в QR): нужно, когда APN оператора работает только в роуминге.
     */
    private Boolean allowDataRoaming;
}
