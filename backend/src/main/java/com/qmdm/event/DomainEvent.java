package com.qmdm.event;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * Доменное событие: «сигнал» для real-time обновления панели.
 *
 * <p><b>Принцип:</b> событие несёт только тип, идентификаторы и минимальные метаданные —
 * <b>никогда не содержит тело сущности и секреты</b> ({@code 04-security-mdm.md} §1.2, §7).
 * Фронтенд по событию инвалидирует нужный React-Query ключ и добирает данные обычным
 * REST-запросом (там же и проверка прав через {@code @PreAuthorize}).
 *
 * @param type          тип события (см. константы {@code DEVICE_UPDATED} и др.)
 * @param entityId      идентификатор сущности (может быть {@code null})
 * @param deviceId      идентификатор устройства ({@code devices.device_id}), может быть {@code null}
 * @param meta          минимальный контекст (без секретов, без персональных данных сверх нужного)
 * @param requiredRoles authority-строки, которым разрешено видеть событие.
 *                      Пустое множество — событие отдаётся всем аутентифицированным подписчикам.
 */
public record DomainEvent(
        String type,
        String entityId,
        String deviceId,
        Map<String, Object> meta,
        Set<String> requiredRoles
) {

    /** Изменение состояния устройства (enrollment, info, detailed info, lock/unlock, группа, конфигурация). */
    public static final String DEVICE_UPDATED = "device.updated";

    /** Смена статуса команды (PENDING → SENT → COMPLETED/FAILED). */
    public static final String COMMAND_STATUS = "command.status";

    /** Устройство прислало пачку логов. */
    public static final String LOG_CREATED = "log.created";

    /** Устройство прислало точки геолокации. */
    public static final String LOCATION_CREATED = "location.created";

    /** Создано push-сообщение (история push). Требует роли ADMIN/OPERATOR. */
    public static final String PUSH_CREATED = "push.created";

    /** Запись в журнале аудита. Требует роли ADMIN. */
    public static final String AUDIT_CREATED = "audit.created";

    /** Создано оповещение (геозона и т.п.) — панель обновляет журнал и бейдж неподтверждённых. */
    public static final String ALERT_CREATED = "alert.created";

    /**
     * Изменился артефакт удалённой поддержки (запрошен, получен, не удался) — панель
     * обновляет вкладку «Артефакты». Требует роли ADMIN/OPERATOR: содержимое экрана
     * рабочего места не должен видеть только читающий (VIEWER).
     */
    public static final String ARTIFACT_CREATED = "artifact.created";

    /**
     * Устройство прислало снимок каталога (ответ на {@code LIST_FILES}) — панель обновляет
     * раздел «Содержимое каталога» без ручного F5. Требует роли ADMIN/OPERATOR: список
     * файлов рабочего места относится к удалённой поддержке, а не к «только чтение».
     */
    public static final String FILE_LISTING = "file.listing";

    /**
     * Изменилось состояние сессии удалённого управления (G10): запрошена, активна, закрыта,
     * не удалась. Аудитория — ADMIN/OPERATOR: событие сообщает <b>факт</b> сессии (кто смотрит
     * экран), а не её содержимое — кадры в поток событий не попадают никогда.
     */
    public static final String REMOTE_SESSION = "remote.session";

    /** Роли, которым доступны события управления (push/аудит). */
    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_OPERATOR = "ROLE_OPERATOR";

    public DomainEvent {
        meta = meta == null ? Collections.emptyMap() : Collections.unmodifiableMap(meta);
        requiredRoles = requiredRoles == null ? Collections.emptySet() : Set.copyOf(requiredRoles);
    }

    /** Разрешено ли событие подписчику с указанными authority-строками. */
    public boolean visibleTo(Set<String> subscriberAuthorities) {
        if (requiredRoles.isEmpty()) {
            return true;
        }
        if (subscriberAuthorities == null || subscriberAuthorities.isEmpty()) {
            return false;
        }
        return requiredRoles.stream().anyMatch(subscriberAuthorities::contains);
    }
}
