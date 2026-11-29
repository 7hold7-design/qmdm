package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Сессия удалённого управления экрана (G10).
 *
 * <p><b>Жизненный цикл.</b> Администратор запрашивает сессию ({@code POST
 * /api/devices/{deviceId}/remote-sessions}). Сервер проверяет политику, создаёт запись в
 * статусе {@link #STATUS_PENDING} и отправляет устройству команду {@code START_REMOTE_CONTROL}.
 * Устройство поднимает foreground-сервис (с <b>видимым уведомлением-индикатором</b>),
 * подтверждает готовность и получает одноразовый токен ({@code POST /rest/remote/claim/{number}}),
 * после чего открывает соединение. Закрытие фиксируется отдельным вызовом с причиной.
 *
 * <p><b>Почему запись создаётся сразу ({@code PENDING}).</b> Администратор должен видеть, что
 * запрос ушёл и ожидает устройство, а не наблюдать тишину. Та же логика, что у артефактов B3:
 * запись есть всегда, даже если устройство не ответило.
 *
 * <p><b>Секретов не содержит.</b> {@code tokenHash} — SHA-256 одноразового токена, а не токен
 * ({@code 04-security-mdm.md} §7). {@code requestedBy} — только логин. Сохранять сам токен
 * значило бы превратить журнал в архив ключей.
 *
 * <p><b>Кадры не сохраняются.</b> {@link #framesSent} — агрегат (счётчик), а не содержимое
 * экрана: сессия live-only, чтобы таблица не стала складом снимков рабочих мест.
 *
 * <p><b>Инъекция приравнена к опасной операции</b> ({@code 04-security-mdm.md} §3.1): она
 * позволяет нажать любую кнопку в UI устройства, включая необратимые действия. Поэтому
 * признак {@link #injectionAllowed} фиксируется в записи: по журналу видно, мог ли
 * запросивший <i>управлять</i>, а не только смотреть.
 */
@Entity
@Table(name = "remote_sessions")
@Data
@NoArgsConstructor
public class RemoteSession {

    /** Запрошена, устройство ещё не подтвердило готовность. */
    public static final String STATUS_PENDING = "PENDING";

    /** Устройство подключено, кадры идут. */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /** Сессия завершена (штатно или по причине из {@link #closeReason}). */
    public static final String STATUS_CLOSED = "CLOSED";

    /** Сессия не состоялась (устройство сообщило об ошибке). */
    public static final String STATUS_FAILED = "FAILED";

    /** Администратор остановил сессию (кнопка в панели). */
    public static final String REASON_STOP = "STOP";

    /** Истёк срок жизни сессии — страховка от «вечной» сессии. */
    public static final String REASON_TTL = "TTL";

    /** Пропал отклик (нет heartbeat) — соединение считается мёртвым. */
    public static final String REASON_HEARTBEAT = "HEARTBEAT";

    /** Сбой на устройстве или в транспорте. */
    public static final String REASON_ERROR = "ERROR";

    /** Пользователь устройства остановил сессию (тап по уведомлению-индикатору). */
    public static final String REASON_USER = "USER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    /** Логин запросившего администратора (пароль/токен не пишутся). */
    @Column(name = "requested_by", length = 128)
    private String requestedBy;

    /** {@link #STATUS_PENDING} | {@link #STATUS_ACTIVE} | {@link #STATUS_CLOSED} | {@link #STATUS_FAILED}. */
    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    /** Причина закрытия (см. константы {@code REASON_*}). */
    @Column(name = "close_reason", length = 32)
    private String closeReason;

    /** SHA-256 одноразового токена сессии; сам токен не хранится. */
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    /** Частота кадров, с которой шла сессия (для разбора инцидента). */
    @Column
    private Integer fps;

    /** Максимальная ширина кадра (px). Legacy-поле: сохранено для обратной совместимости. */
    @Column(name = "max_width")
    private Integer maxWidth;

    /**
     * Максимальная <b>длинная сторона</b> кадра (px) — исправление техдолга №38.
     *
     * <p>Ограничение по ширине не ограничивало площадь: портретный экран 854×1850 давал кадр
     * ~101 КБ вместо ~26 КБ и фактическую частоту ~2 fps (замер боевого прогона, {@code adr-004}
     * §«G10.4»). Колонка nullable: существующие записи её не имеют.
     */
    @Column(name = "max_long_side")
    private Integer maxLongSide;


    /** Срок жизни сессии (секунды) на момент старта. */
    @Column(name = "ttl_seconds")
    private Integer ttlSeconds;

    /**
     * Агрегат: сколько кадров отправлено. <b>Не содержимое</b> — кадры не сохраняются.
     */
    @Column(name = "frames_sent")
    private Long framesSent;

    /**
     * Разрешено ли управление (инъекция). Только {@code ROLE_ADMIN}
     * ({@code 04-security-mdm.md} §3.1): инъекция может выполнить необратимое действие.
     */
    @Column(name = "injection_allowed", nullable = false)
    private boolean injectionAllowed = false;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Когда устройство подключилось (для контроля TTL). */
    @Column(name = "started_at")
    private LocalDateTime startedAt;

    /** Когда сессия закрыта (для ретеншена и разбора). */
    @Column(name = "closed_at")
    private LocalDateTime closedAt;
}
