package com.qmdm.dto;

import lombok.Data;

/**
 * Результат подсчёта signature checksum по загруженному APK
 * ({@code POST /api/qr/apk-signature}).
 *
 * <p>Файл при этом <b>не сохраняется</b> — «предзагрузка для подсчёта»: администратор
 * получает значение для поля {@code PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM} и решает,
 * заводить ли APK в каталог. Секретов нет.
 */
@Data
public class ApkSignatureDto {

    /** Base64url (без padding) SHA-256 DER-сертификата подписи — формат Android. */
    private String signatureChecksum;

    /** Имя пакета APK (best-effort; {@code null}, если разобрать не удалось). */
    private String packageName;

    /** Название приложения (best-effort). */
    private String appName;

    /** Версия (versionName, best-effort). */
    private String versionName;

    /** Размер загруженного файла в байтах. */
    private Long sizeBytes;

    /** Является ли файл контейнером split-пакета (APKS/XAPK/APKM). */
    private boolean bundle;
}
