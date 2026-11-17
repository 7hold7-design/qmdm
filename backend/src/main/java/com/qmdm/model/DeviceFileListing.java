package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Снимок каталога с устройства — ответ на команду {@code LIST_FILES} (B3).
 *
 * <p>Хранится отдельно от {@link DeviceArtifact}: это не файл, а структурированный
 * ответ (много мелких записей), и ретеншен артефактов к нему не применяется — снимок
 * каталога «протухает» сам и нужен лишь для того, чтобы администратор выбрал файл.
 *
 * <p><b>Данные недоверенные</b> ({@code 04-security-mdm.md} §2): имена и пути приходят
 * с устройства, поэтому сервер их валидирует (длина, отсутствие управляющих символов) и
 * ограничивает количество записей. Флаг {@link #truncated} обязателен к показу в UI —
 * иначе администратор решит, что в каталоге больше ничего нет.
 */
@Entity
@Table(name = "device_file_listings")
@Data
@NoArgsConstructor
public class DeviceFileListing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    /** Каталог, который был запрошен (эхо запроса, не путь на сервере). */
    @Column(length = 1024)
    private String path;

    /** Записи каталога (JSONB). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<FileEntry> entries;

    /** Список обрезан по лимиту — UI обязан это показать. */
    @Column(nullable = false)
    private Boolean truncated = false;

    @Column(name = "command_id", length = 255)
    private String commandId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * Одна запись каталога.
     *
     * <p>Поля намеренно узкие: сервер не хранит то, что не показывает администратору.
     * Ни содержимое файла, ни его путь целиком наружу не уходят сверх необходимого.
     */
    @Data
    @NoArgsConstructor
    public static class FileEntry {
        /** Имя файла/каталога (без пути). */
        private String name;

        /** Полный путь на устройстве — нужен серверу для команды PULL_FILE. */
        private String path;

        /** Каталог ли это (клиент определяет по File.isDirectory()). */
        private Boolean directory;

        /** Размер в байтах (для каталогов обычно 0). */
        private Long size;

        /** Время изменения (epoch millis на устройстве). */
        private Long lastModified;

        /** Доступен ли файл для чтения приложению-клиенту. */
        private Boolean readable;
    }
}
