package com.qmdm.license;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Полезная нагрузка лицензии QMDM (claims).
 *
 * <p><b>Что подписывается.</b> Именно этот объект (в каноническом виде,
 * см. {@link LicenseCanonicalizer}) подписывается приватным ключом вендора на стороне
 * выпуска. Любое изменение полей здесь ломает подпись — то есть «отредактировать
 * лицензию и включить больше устройств/сдвинуть срок» невозможно
 * ({@code 04-security-mdm.md} §5).
 *
 * <p><b>Семантика.</b> «Абонент» = управляемое устройство; {@link #maxSubscribers}
 * ограничивает число устройств в состоянии {@code PENDING}/{@code ACTIVE}.
 * {@link #instanceFingerprint} привязывает лицензию к конкретной установке
 * (см. {@link LicenseInstanceIdProvider}).
 *
 * <p>Секретов здесь нет: это данные о заказчике и правах, а не ключи.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LicenseClaims {

    /** Идентификатор лицензии (выдаётся вендором; уникален). */
    private String licenseId;

    /** Наименование заказчика (для отображения в панели). */
    private String customer;

    /** Дата выпуска (ISO {@code yyyy-MM-dd}). Информационное поле. */
    private String issuedAt;

    /** Начало срока действия (ISO {@code yyyy-MM-dd}, включительно). */
    private String validFrom;

    /** Окончание срока действия (ISO {@code yyyy-MM-dd}, включительно). */
    private String validUntil;

    /** Лимит числа абонентов (устройств). Обязательное поле, {@code > 0}. */
    private Integer maxSubscribers;

    /** Задел под тарифы: список включаемых функций. В v1 не гейтится. */
    private List<String> features = new ArrayList<>();

    /** Отпечаток установки (UUID). Обязателен при включённой привязке. */
    private String instanceFingerprint;

    /** Свободная заметка вендора (не секрет). */
    private String notes;
}
