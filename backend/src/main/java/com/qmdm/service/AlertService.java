package com.qmdm.service;

import com.qmdm.dto.alert.AlertDto;
import com.qmdm.dto.alert.AlertFilter;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Alert;
import com.qmdm.repository.AlertRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Журнал оповещений MDM (B2).
 *
 * <p>Оповещения создаёт {@code AlertNotificationService} при пересечении границ геозон.
 * Здесь — чтение (фильтр/пагинация), подтверждение администратором и подсчёт
 * неподтверждённых для бейджа в панели.
 *
 * <p><b>Подтверждение</b> фиксирует логин администратора из контекста безопасности
 * (пароль/токен не пишутся, {@code 04-security-mdm.md} §7) и не удаляет запись:
 * история событий безопасности должна оставаться восстановимой.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertService {

    /** Верхний предел страницы (защита от выгрузки «всего», {@code 02-server-backend.md} §2.5). */
    static final int MAX_PAGE_SIZE = 500;

    private final AlertRepository alertRepository;
    /** Событие «оповещение создано» — панель обновляет журнал и бейдж мгновенно (SSE). */
    private final DomainEventPublisher eventPublisher;
    /** Внешние каналы доставки (webhook/e-mail) — асинхронно, после коммита. */
    private final com.qmdm.service.alert.AlertChannelService alertChannelService;

    @Transactional(readOnly = true)
    public Page<AlertDto> search(AlertFilter filter) {
        AlertFilter f = filter == null ? new AlertFilter() : filter;
        Pageable pageable = PageRequest.of(Math.max(f.getPage(), 0),
                Math.min(Math.max(f.getSize(), 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return alertRepository.findAll(buildSpec(f), pageable).map(AlertService::toDto);
    }

    /** Число неподтверждённых оповещений (бейдж в навигации панели). */
    @Transactional(readOnly = true)
    public long countUnacknowledged() {
        return alertRepository.countByAcknowledgedFalse();
    }

    /**
     * Подтверждение всех неподтверждённых оповещений («подтвердить все» в журнале).
     *
     * <p>Подтверждается весь журнал — фильтр панели здесь намеренно не применяется: подпись
     * кнопки и диалог подтверждения проговаривают это администратору, иначе «подтвердить все»
     * молча означало бы «всё, что сейчас видно», и разница выяснялась бы по факту.
     *
     * <p>Идемпотентно и не разрушительно: подтверждённые записи не переписываются
     * ({@code 02-server-backend.md} §3.6), записи не удаляются — история событий безопасности
     * остаётся восстановимой ({@code 04-security-mdm.md} §7).
     *
     * @param username логин подтвердившего (берётся из контекста безопасности)
     * @return сколько оповещений фактически подтверждено
     */
    @Transactional
    public int acknowledgeAllUnacknowledged(String username) {
        int updated = alertRepository.acknowledgeAllUnacknowledged(LocalDateTime.now(), username);
        log.info("Alerts acknowledged in bulk: count={}", updated);
        return updated;
    }

    /**
     * Подтверждение оповещения администратором.
     *
     * @param id       идентификатор оповещения
     * @param username логин подтвердившего (берётся из контекста безопасности)
     * @throws ResponseStatusException 404, если оповещение не найдено
     */
    @Transactional
    public AlertDto acknowledge(Long id, String username) {
        Alert alert = alertRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Оповещение не найдено"));

        // Идемпотентность: повторное подтверждение не должно переписывать автора/время
        // (02-server-backend.md §3.6) — иначе история «кто подтвердил» искажается.
        if (!Boolean.TRUE.equals(alert.getAcknowledged())) {
            alert.setAcknowledged(true);
            alert.setAcknowledgedAt(LocalDateTime.now());
            alert.setAcknowledgedBy(username);
            alert = alertRepository.save(alert);
            log.info("Alert acknowledged: id={} type={} deviceId={}", id, alert.getType(), alert.getDeviceId());
        }
        return toDto(alert);
    }

    /** Создание оповещения (вызывается сервисом геозон при пересечении границы зоны). */
    @Transactional
    public Alert create(Alert alert) {
        Alert saved = alertRepository.save(alert);
        eventPublisher.alertCreated(saved.getId(), saved.getDeviceId(), saved.getType());
        // Внешние каналы (webhook/e-mail) — только ПОСЛЕ коммита: иначе получатель узнал бы
        // об оповещении, которое затем откатится (та же логика, что в DomainEventPublisher).
        dispatchAfterCommit(saved);
        return saved;
    }

    /** Регистрирует асинхронную отправку во внешние каналы после фиксации транзакции. */
    private void dispatchAfterCommit(Alert alert) {
        Runnable send = () -> {
            try {
                alertChannelService.dispatch(alert);
            } catch (Exception ex) {
                // Доставка оповещения — не критичный путь: приём координат не должен страдать.
                log.warn("Failed to dispatch alert {}: {}", alert.getId(), ex.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            try {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        send.run();
                    }
                });
                return;
            } catch (Exception ex) {
                log.warn("Failed to register after-commit alert dispatch: {}", ex.getMessage());
            }
        }
        send.run();
    }

    private Specification<Alert> buildSpec(AlertFilter f) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (notBlank(f.getType())) ps.add(cb.equal(root.get("type"), f.getType()));
            if (notBlank(f.getSeverity())) ps.add(cb.equal(root.get("severity"), f.getSeverity()));
            if (notBlank(f.getDeviceId())) ps.add(cb.equal(root.get("deviceId"), f.getDeviceId()));
            if (notBlank(f.getGeofenceId())) ps.add(cb.equal(root.get("geofenceId"), f.getGeofenceId()));
            if (f.getAcknowledged() != null) ps.add(cb.equal(root.get("acknowledged"), f.getAcknowledged()));
            if (f.getFrom() != null) ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.getFrom()));
            if (f.getTo() != null) ps.add(cb.lessThanOrEqualTo(root.get("createdAt"), f.getTo()));
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    /** Сущность → DTO ({@code 03-api-contracts.md} §5). */
    public static AlertDto toDto(Alert e) {
        AlertDto d = new AlertDto();
        d.setId(e.getId());
        d.setType(e.getType());
        d.setSeverity(e.getSeverity());
        d.setGeofenceId(e.getGeofenceId());
        d.setGeofenceName(e.getGeofenceName());
        d.setDeviceId(e.getDeviceId());
        d.setMessage(e.getMessage());
        d.setLat(e.getLat());
        d.setLon(e.getLon());
        d.setTs(e.getTs());
        d.setAcknowledged(e.getAcknowledged());
        d.setAcknowledgedAt(e.getAcknowledgedAt());
        d.setAcknowledgedBy(e.getAcknowledgedBy());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}
