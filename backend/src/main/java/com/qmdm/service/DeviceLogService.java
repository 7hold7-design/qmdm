package com.qmdm.service;

import com.qmdm.config.MdmMetrics;
import com.qmdm.dto.hmdm.RemoteLogItem;
import com.qmdm.dto.log.DeviceLogEntryDto;
import com.qmdm.dto.log.DeviceLogFilter;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.DeviceLogEntry;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceLogService {

    private final DeviceLogRepository logRepository;
    private final DeviceRepository deviceRepository;
    private final DomainEventPublisher eventPublisher;
    /** Бизнес-метрики (G7): телеметрия — для дашборда. */
    private final MdmMetrics metrics;

    /**
     * Жёсткий верхний предел строк для экспорта отчёта. Отчёт формируется вне
     * постраничного UI, поэтому кламп {@code size ≤ 500} здесь не применяется
     * (иначе «сводка логов» молча обрезалась бы до 500 строк).
     */
    public static final int MAX_EXPORT_ROWS = 20000;

    // ================= Приём от устройства =================

    @Transactional
    public int saveFromDevice(String number, List<RemoteLogItem> items) {
        if (items == null || items.isEmpty()) return 0;

        // Попытка смапить number -> deviceId (у вас path {number} используется как идентификатор)
        String resolvedDeviceId = deviceRepository.findByDeviceId(number)
                .map(d -> d.getDeviceId())
                .orElse(null);

        LocalDateTime now = LocalDateTime.now();
        List<DeviceLogEntry> entities = new ArrayList<>(items.size());
        for (RemoteLogItem it : items) {
            DeviceLogEntry e = new DeviceLogEntry();
            e.setDeviceNumber(number);
            e.setDeviceId(resolvedDeviceId);
            e.setTimestamp(it.getTimestamp());
            e.setLogLevel(it.getLogLevel());
            e.setPackageId(it.getPackageId());
            e.setMessage(it.getMessage());
            e.setReceivedAt(now);
            entities.add(e);
        }
        logRepository.saveAll(entities);
        log.debug("Saved {} log entries from device {}", entities.size(), number);
        eventPublisher.logCreated(number, entities.size());
        // G7: метрика принятой телеметрии (логи) — для дашборда.
        metrics.logsIngested(entities.size());
        return entities.size();
    }

    // ================= Поиск с фильтрами =================

    @Transactional(readOnly = true)
    public Page<DeviceLogEntryDto> search(DeviceLogFilter f) {
        Specification<DeviceLogEntry> spec = buildSpec(f);
        Pageable pageable = PageRequest.of(
                Math.max(f.getPage(), 0),
                Math.min(Math.max(f.getSize(), 1), 500),
                parseSort(f.getSort()));
        return logRepository.findAll(spec, pageable).map(DeviceLogEntryDto::from);
    }

    private Specification<DeviceLogEntry> buildSpec(DeviceLogFilter f) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (notBlank(f.getDeviceNumber())) ps.add(cb.equal(root.get("deviceNumber"), f.getDeviceNumber()));
            if (notBlank(f.getDeviceId()))     ps.add(cb.equal(root.get("deviceId"), f.getDeviceId()));
            if (notBlank(f.getPackageId()))    ps.add(cb.equal(root.get("packageId"), f.getPackageId()));
            if (f.getMinLevel() != null)       ps.add(cb.greaterThanOrEqualTo(root.get("logLevel"), f.getMinLevel()));
            if (f.getMaxLevel() != null)       ps.add(cb.lessThanOrEqualTo(root.get("logLevel"), f.getMaxLevel()));
            if (f.getFromTs()  != null)        ps.add(cb.greaterThanOrEqualTo(root.get("timestamp"), f.getFromTs()));
            if (f.getToTs()    != null)        ps.add(cb.lessThanOrEqualTo(root.get("timestamp"), f.getToTs()));
            if (notBlank(f.getSearch())) {
                String like = "%" + f.getSearch().toLowerCase() + "%";
                ps.add(cb.like(cb.lower(root.get("message")), like));
            }
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };
    }

    private Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) return Sort.by(Sort.Direction.DESC, "timestamp");
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        Sort.Direction dir = (parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim()))
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(dir, field);
    }

    private boolean notBlank(String s) { return s != null && !s.isBlank(); }

    // ================= Админ-операции =================

    @Transactional
    public int purgeOlderThan(LocalDateTime cutoff) {
        return logRepository.deleteOlderThan(cutoff);
    }

    @Transactional
    public int purgeByDevice(String deviceNumber) {
        return logRepository.deleteByDeviceNumber(deviceNumber);
    }

    @Transactional(readOnly = true)
    public DeviceLogEntryDto getById(Long id) {
        return logRepository.findById(id).map(DeviceLogEntryDto::from).orElse(null);
    }

    /**
     * Выборка для CSV-отчёта: без клампа панели ({@code size ≤ 500}), но с жёстким
     * верхним пределом {@link #MAX_EXPORT_ROWS}. Параметры фильтра те же, что в UI,
     * поэтому поведение фильтрации не расходится.
     */
    @Transactional(readOnly = true)
    public List<DeviceLogEntryDto> exportForReport(DeviceLogFilter f) {
        Specification<DeviceLogEntry> spec = buildSpec(f);
        Pageable pageable = PageRequest.of(0,
                Math.min(Math.max(f.getSize(), 1), MAX_EXPORT_ROWS),
                parseSort(f.getSort()));
        return logRepository.findAll(spec, pageable).getContent().stream()
                .map(DeviceLogEntryDto::from)
                .toList();
    }
}
