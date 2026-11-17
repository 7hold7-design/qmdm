package com.qmdm.dto.artifact;

import lombok.Data;

/**
 * Одна запись каталога устройства (B3).
 *
 * <p><b>Недоверенный ввод.</b> Имена и пути формирует устройство, поэтому сервер
 * ограничивает их длину и отбрасывает управляющие символы: значение попадает в UI панели
 * (риск XSS) и возвращается устройству в команде {@code PULL_FILE}
 * ({@code 04-security-mdm.md} §2.4, §2.6).
 *
 * <p>Этот же DTO используется и в ответе устройства ({@code POST .../devicefiles/list}),
 * и в ответе панели ({@code GET /api/devices/{deviceId}/file-listings}) — чтобы TS-тип
 * на фронтенде оставался один и совпадал с Java-контрактом
 * ({@code .clinerules/03-api-contracts.md} §5).
 */
@Data
public class FileEntryDto {

    /** Имя файла/каталога без пути. */
    private String name;

    /** Полный путь на устройстве (нужен для команды PULL_FILE). */
    private String path;

    /** Каталог ли это. */
    private Boolean directory;

    /** Размер в байтах. */
    private Long size;

    /** Время изменения (epoch millis на устройстве). */
    private Long lastModified;

    /** Доступен ли файл приложению-клиенту на чтение. */
    private Boolean readable;
}
