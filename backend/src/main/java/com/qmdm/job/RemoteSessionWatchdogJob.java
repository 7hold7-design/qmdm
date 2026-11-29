package com.qmdm.job;

import com.qmdm.model.RemoteSession;
import com.qmdm.repository.RemoteSessionRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.remote.RemoteSessionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Страховка от «вечных» сессий удалённого управления и ретеншен их записей (G10).
 *
 * <p><b>Зачем нужен этот job — это не «уборка», а требование безопасности.</b>
 * Сессия удалённого управления означает, что кто-то видит экран устройства и (при роли
 * ADMIN) может на нём нажимать кнопки. Если устройство потеряло связь, упал процесс или
 * администратор просто закрыл вкладку — сервер об этом может не узнать и <b>навсегда</b>
 * оставить запись «активна». Тогда:
 * <ul>
 *   <li>панель показывает фантомную сессию, а администратор думает, что наблюдение идёт;</li>
 *   <li>устройство нельзя подключить повторно — «уже есть активная сессия» (409);</li>
 *   <li>в журнале остаётся запись без причины закрытия — инцидент не разобрать.</li>
 * </ul>
 * Поэтому незакрытые сессии старше TTL <b>закрываются принудительно</b> с причиной
 * {@code TTL}. Это ровно тот же приём, что watchdog в клиенте, только со стороны сервера:
 * «страховка от вечной сессии» — обязательный признак интерактивной сессии
 * ({@code 01-android-client.md} §1.1.3, {@code 04-security-mdm.md} §3.1).
 *
 * <p><b>Почему проверка идёт чаще TTL.</b> Раз в минуту — чтобы фантомная сессия жила не
 * дольше минуты сверх своего срока, а не «до следующей ночи».
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteSessionWatchdogJob {

    /** Незакрытые статусы — то, что подлежит добиванию по TTL. */
    private static final Set<String> LIVE_STATUSES =
            Set.of(RemoteSession.STATUS_PENDING, RemoteSession.STATUS_ACTIVE);

    private final RemoteSessionRepository sessionRepository;
    private final RemoteSessionSettingsService settingsService;
    private final AuditService auditService;

    /**
     * Добивает сессии, которые не закрылись сами.
     *
     * <p>Запуск раз в минуту: пауза сверх TTL не должна быть заметной администратору.
     * Смещение — на 15-й секунде, чтобы не совпадать с другими задачами и не давать
     * «пачку» нагрузки в начале минуты.
     */
    @Scheduled(cron = "15 * * * * *")
    @Transactional
    public void closeExpiredSessions() {
        int ttlSeconds;
        try {
            ttlSeconds = settingsService.getTtlSeconds();
        } catch (Exception ex) {
            log.warn("Remote session watchdog skipped: failed to read settings ({})",
                    ex.getMessage());
            return;
        }

        // Порог вычисляем по НАСТОЯЩЕМУ TTL каждой сессии, а не по текущей настройке:
        // администратор мог изменить TTL, но уже запущенная сессия должна жить по своим
        // условиям (они сохранены в записи при старте).
        List<RemoteSession> live = sessionRepository.findByStatusIn(LIVE_STATUSES);
        if (live.isEmpty()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        int closed = 0;
        for (RemoteSession session : live) {
            int sessionTtl = session.getTtlSeconds() == null ? ttlSeconds : session.getTtlSeconds();
            // Считаем от старта: до подключения устройство могло «думать» долго, но бессрочно
            // ждать его нельзя — запрос без ответа тоже фантом.
            LocalDateTime base = session.getStartedAt() != null
                    ? session.getStartedAt() : session.getCreatedAt();
            if (base == null || base.plusSeconds(sessionTtl).isAfter(now)) {
                continue;
            }
            session.setStatus(RemoteSession.STATUS_CLOSED);
            session.setCloseReason(RemoteSession.REASON_TTL);
            session.setClosedAt(now);
            sessionRepository.save(session);
            closed++;
        }

        if (closed > 0) {
            log.info("Remote session watchdog: closed {} expired session(s) (TTL enforced)", closed);
            // Принудительное закрытие — это событие безопасности: фиксируем факт.
            auditService.record(AuditService.ACTION_REMOTE_SESSION, AuditService.ENTITY_DEVICE,
                    null, Map.of("phase", "ttl_expired", "closed", closed));
        }
    }

    /**
     * Ретеншен записей о сессиях.
     *
     * <p>Хранится долго (по умолчанию 30 дней) и <b>осознанно</b>: это журнал доступа к
     * экрану рабочих мест. Слишком короткий срок сделал бы разбор инцидента невозможным —
     * «кто смотрел экран» нельзя выяснить задним числом, если записи уже удалены.
     * Дефолт {@code 0} = не удалять (безопасное поведение: не удалить лучше, чем уничтожить
     * следы доступа, которые владелец не разрешал чистить).
     *
     * <p>Удаляются только <b>закрытые</b> сессии: текущая работа не должна исчезнуть
     * из-под администратора.
     */
    @Scheduled(cron = "0 45 5 * * *")
    @Transactional
    public void deleteExpiredSessions() {
        int days;
        try {
            days = settingsService.getRetentionDays();
        } catch (Exception ex) {
            log.warn("Remote session retention skipped: failed to read settings ({})",
                    ex.getMessage());
            return;
        }
        if (days <= 0) {
            log.debug("Remote session retention: disabled (retentionDays={})", days);
            return;
        }

        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        List<RemoteSession> expired = sessionRepository.findByStatusAndCreatedAtBefore(
                RemoteSession.STATUS_CLOSED, cutoff);
        if (expired.isEmpty()) {
            return;
        }
        sessionRepository.deleteAll(expired);
        log.info("Remote session retention: deleted {} record(s) older than {} ({} days)",
                expired.size(), cutoff, days);
        // Удаление журнала доступа — событие, которое обязано быть восстановимо.
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE,
                null, Map.of("scope", "remote_session_retention", "deleted", expired.size()));
    }
}
