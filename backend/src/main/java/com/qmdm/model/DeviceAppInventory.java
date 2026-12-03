package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Снимок установленных приложений устройства — ответ на команду {@code SCAN_APPS}.
 *
 * <p>Хранится отдельно от артефактов и листингов каталогов: это «навигационный кэш» для
 * выбора приложений при импорте в конфигурацию. Данные «протухают» сами, срок хранения
 * задаётся настройкой {@code deviceapps.retention.days}.
 *
 * <p><b>Данные недоверенные</b> ({@code 04-security-mdm.md} §2): имена и версии приходят
 * с устройства, поэтому сервер валидирует их (длина, отсутствие управляющих символов),
 * ограничивает количество записей и синтаксис идентификатора пакета. Флаг {@link #truncated}
 * обязателен к показу в UI.
 *
 * <p>Имена колонок заданы <b>явно</b> — неявный вывод имён уже приводил к отказу запуска
 * на проде ({@code Schema-validation: missing column}) — см. {@code ConfigurationApnSchemaTest}.
 */
@Entity
@Table(name = "device_apps")
@Data
@NoArgsConstructor
public class DeviceAppInventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    /** Записи приложений (JSONB). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "entries", columnDefinition = "jsonb")
    private List<AppEntry> entries;

    /** Список обрезан по лимиту — UI обязан это показать. */
    @Column(name = "truncated", nullable = false)
    private Boolean truncated = false;

    @Column(name = "command_id", length = 255)
    private String commandId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * Одна запись инвентаря.
     *
     * <p>Поля намеренно узкие: сервер не хранит то, что не показывает администратору и не
     * использует при импорте. Ни иконок, ни размеров APK здесь нет.
     *
     * <p>Класс чистый (без производных getter-свойств): Hibernate делает dirty-check JSONB
     * через сериализацию/десериализацию, и лишнее свойство ломало бы round-trip
     * ({@code 02-server-backend.md} §6a.2.7).
     */
    @Data
    @NoArgsConstructor
    public static class AppEntry {

        /** Идентификатор пакета (напр. {@code com.android.calculator2}). */
        private String pkg;

        /** Отображаемое имя (label). */
        private String name;

        /** Версия (versionName). */
        private String version;

        /** Системное ли приложение (FLAG_SYSTEM/FLAG_UPDATED_SYSTEM_APP). */
        private Boolean system;

        /** Включено ли приложение (ApplicationInfo.enabled). */
        private Boolean enabled;
    }
}
