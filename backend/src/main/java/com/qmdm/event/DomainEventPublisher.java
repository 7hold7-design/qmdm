package com.qmdm.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Точка публикации доменных событий панели.
 *
 * <p>Сервисы вызывают типизированные хелперы ({@link #deviceUpdated}, {@link #commandStatus}, ...)
 * вместо собственных событий — так набор типов событий и их аудитория заданы в одном месте (DRY),
 * а фронтенд-контракт не «расползается» по коду.
 *
 * <p>Публикация синхронная и дешёвая: {@code ApplicationEventPublisher} → {@code EventStreamService}
 * (fan-out в памяти). При появлении второго инстанса backend достаточно заменить транспорт
 * (Redis Pub/Sub / RabbitMQ) в одном месте — в {@code EventStreamService}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DomainEventPublisher {

    private final ApplicationEventPublisher publisher;

    /** Устройство изменилось: список устройств и карточка устройства устарели. */
    public void deviceUpdated(String deviceId) {
        publish(new DomainEvent(DomainEvent.DEVICE_UPDATED, null, deviceId, null, Set.of()));
    }

    /** Команда сменила статус ({@code commandId} может быть {@code null} для пачки команд). */
    public void commandStatus(String deviceId, String commandId) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (commandId != null) {
            meta.put("commandId", commandId);
        }
        publish(new DomainEvent(DomainEvent.COMMAND_STATUS, commandId, deviceId, meta, Set.of()));
    }

    /** Устройство прислало логи ({@code saved} — число сохранённых записей). */
    public void logCreated(String deviceId, int saved) {
        publish(new DomainEvent(DomainEvent.LOG_CREATED, null, deviceId, Map.of("saved", saved), Set.of()));
    }

    /** Устройство прислало точки геолокации. */
    public void locationCreated(String deviceId, int saved) {
        publish(new DomainEvent(DomainEvent.LOCATION_CREATED, null, deviceId, Map.of("saved", saved), Set.of()));
    }

    /** Создано push-сообщение. Событие видят только ADMIN/OPERATOR (наименьшие привилегии). */
    public void pushCreated(String deviceId, int sent) {
        publish(new DomainEvent(DomainEvent.PUSH_CREATED, null, deviceId, Map.of("sent", sent),
                Set.of(DomainEvent.ROLE_ADMIN, DomainEvent.ROLE_OPERATOR)));
    }

    /** Записано действие в журнал аудита. Видят только ADMIN. */
    public void auditCreated(String entityType, String entityId) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (entityType != null) {
            meta.put("entityType", entityType);
        }
        publish(new DomainEvent(DomainEvent.AUDIT_CREATED, entityId, null, meta,
                Set.of(DomainEvent.ROLE_ADMIN)));
    }

    /**
     * Создано оповещение (геозона).
     *
     * <p>Метаданные — только {@code type} и {@code alertId}: тело оповещения (координаты,
     * идентификатор устройства) панель добирает обычным REST, где работает
     * {@code @PreAuthorize} ({@code 04-security-mdm.md} §1.2, §7).
     */
    public void alertCreated(Long alertId, String deviceId, String type) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (alertId != null) {
            meta.put("alertId", alertId);
        }
        if (type != null) {
            meta.put("alertType", type);
        }
        publish(new DomainEvent(DomainEvent.ALERT_CREATED, null, deviceId, meta, Set.of()));
    }

    /**
     * Изменился артефакт удалённой поддержки (заявлен, получен, не удался).
     *
     * <p>Метаданные — только {@code kind} и {@code phase}: ни пути, ни содержимого файла
     * в поток событий не попадает ({@code 04-security-mdm.md} §1.2). Видят ADMIN/OPERATOR —
     * просмотр экрана рабочего места не для роли «только чтение».
     */
    public void artifactCreated(Long artifactId, String deviceId, String kind, String phase) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (kind != null) {
            meta.put("kind", kind);
        }
        if (phase != null) {
            meta.put("phase", phase);
        }
        publish(new DomainEvent(DomainEvent.ARTIFACT_CREATED,
                artifactId != null ? String.valueOf(artifactId) : null,
                deviceId, meta, Set.of(DomainEvent.ROLE_ADMIN, DomainEvent.ROLE_OPERATOR)));
    }

    /**
     * Устройство прислало снимок каталога (ответ на {@code LIST_FILES}).
     *
     * <p>Без этого события панель не узнавала о результате: раздел «Содержимое каталога»
     * обновлялся только по F5. Метаданных нет — путь и имена файлов панель добирает обычным
     * REST (`/api/devices/{id}/file-listings`), где работает {@code @PreAuthorize}.
     * Видят ADMIN/OPERATOR — список файлов относится к удалённой поддержке.
     */
    public void fileListingSaved(String deviceId) {
        publish(new DomainEvent(DomainEvent.FILE_LISTING, null, deviceId, null,
                Set.of(DomainEvent.ROLE_ADMIN, DomainEvent.ROLE_OPERATOR)));
    }

    /**
     * Изменилось состояние сессии удалённого управления (G10).
     *
     * <p>Метаданные — только {@code status}: ни кадров, ни введённого текста, ни
     * идентификатора устройства в теле события нет (панель доберёт данные обычным REST,
     * где работает {@code @PreAuthorize}). Видят ADMIN/OPERATOR: факт наблюдения за экраном
     * рабочего места не должен быть виден роли «только чтение».
     */
    public void remoteSessionUpdated(Long sessionId, String deviceId, String status) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (status != null) {
            meta.put("status", status);
        }
        publish(new DomainEvent(DomainEvent.REMOTE_SESSION,
                sessionId != null ? String.valueOf(sessionId) : null,
                deviceId, meta, Set.of(DomainEvent.ROLE_ADMIN, DomainEvent.ROLE_OPERATOR)));
    }

    private void publish(DomainEvent event) {
        // Публикуем ПОСЛЕ коммита транзакции: иначе фронт, получив сигнал, мог бы
        // перезапросить данные до фиксации изменений и увидеть старое состояние.
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            try {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        doPublish(event);
                    }
                });
            } catch (Exception ex) {
                log.warn("Failed to register after-commit publish for {}: {}", event.type(), ex.getMessage());
                doPublish(event);
            }
            return;
        }
        doPublish(event);
    }

    private void doPublish(DomainEvent event) {
        try {
            publisher.publishEvent(event);
        } catch (Exception ex) {
            // Живое обновление панели — не критичный путь: падение подписчика не должно
            // ломать бизнес-операцию (по аналогии с AuditService).
            log.warn("Failed to publish domain event {}: {}", event.type(), ex.getMessage());
        }
    }
}
