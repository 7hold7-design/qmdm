package com.qmdm.service;

import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.dto.push.AdminPushRequest;
import com.qmdm.dto.push.PushHistoryDto;
import com.qmdm.model.Device;
import com.qmdm.model.PushHistory;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.PushHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import com.qmdm.dto.push.PushHistoryFilter;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.config.MdmMetrics;

import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class PushService {

    private final DeviceRepository deviceRepository;
    private final PushHistoryRepository pushHistoryRepository;
    private final MqttPublisher mqttPublisher;
    /** Событие «push создан» для панели (видят ADMIN/OPERATOR). */
    private final DomainEventPublisher eventPublisher;
    /** Бизнес-метрики (G7): push-сообщения — для дашборда Grafana. */
    private final MdmMetrics metrics;

    public Page<PushHistoryDto> getHistory(int page, int size, PushHistoryFilter filter) {
    Pageable pageable = PageRequest.of(
            Math.max(page, 0),
            Math.min(Math.max(size, 1), 100),
            Sort.by(Sort.Direction.DESC, "createdAt"));
    return pushHistoryRepository.findAll(buildSpec(filter), pageable).map(PushHistoryDto::from);
}
     private Specification<PushHistory> buildSpec(PushHistoryFilter f) {
    return (root, query, cb) -> {
        List<Predicate> ps = new ArrayList<>();
        if (notBlank(f.getDeviceId()))
            ps.add(cb.like(cb.lower(root.get("deviceId")),
                    "%" + f.getDeviceId().trim().toLowerCase() + "%"));
        if (notBlank(f.getPushType()))
            ps.add(cb.like(cb.lower(root.get("pushType")),
                    "%" + f.getPushType().trim().toLowerCase() + "%"));
        if (notBlank(f.getPayload()))
            ps.add(cb.like(cb.lower(root.get("payload")),
                    "%" + f.getPayload().trim().toLowerCase() + "%"));
        if (notBlank(f.getStatus()))
            ps.add(cb.equal(root.get("status"), f.getStatus()));
        if (f.getDateFrom() != null)
            ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.getDateFrom()));
        if (f.getDateTo() != null)
            ps.add(cb.lessThanOrEqualTo(root.get("createdAt"), f.getDateTo()));
        return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
    };
}

private boolean notBlank(String s) {
    return s != null && !s.isBlank();
}

    public int sendPush(AdminPushRequest req) {
        List<Device> targets = resolveTargets(req);
        if (targets.isEmpty()) return 0;

        int sent = 0;
        for (Device d : targets) {
            PushHistory h = new PushHistory();
            h.setDeviceId(d.getDeviceId());
            h.setPushType(req.getMessageType());
            h.setPayload(req.getPayload());
            h.setStatus("PENDING");
            h = pushHistoryRepository.save(h);

            PushMessage push = new PushMessage();
            push.setMessageType(req.getMessageType());
            push.setPayload(req.getPayload());

            if (mqttPublisher.publishPushMessage(d.getDeviceId(), push)) {
                h.setStatus("SENT");
                h.setSentAt(LocalDateTime.now());
                pushHistoryRepository.save(h);
                sent++;
                // G7: успешная доставка push — для дашборда (по типу сообщения).
                metrics.pushSent(req.getMessageType());
            }
        }
        log.info("Admin push '{}' sent to {}/{} devices", req.getMessageType(), sent, targets.size());
        eventPublisher.pushCreated(req.getDeviceId(), sent);
        return sent;
    }

    private List<Device> resolveTargets(AdminPushRequest req) {
    String target = req.getTarget();
    if ("DEVICE".equals(target)) {
        return deviceRepository.findByDeviceId(req.getDeviceId())
                .map(List::of).orElse(List.of());
    }
    if ("CONFIGURATION".equals(target)) {
        return deviceRepository.findByConfigurationId(req.getConfigurationId());
    }
    if ("GROUP".equals(target)) {
        if (req.getGroupId() == null || req.getGroupId().isBlank()) {
            return List.of();
        }
        return deviceRepository.findByGroupId(req.getGroupId());
    }
    return deviceRepository.findAll();
}

}
