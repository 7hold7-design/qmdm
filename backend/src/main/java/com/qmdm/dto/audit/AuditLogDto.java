package com.qmdm.dto.audit;

import com.qmdm.model.AuditLog;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.Map;

/** Контракт панели: запись журнала аудита. */
@Data
public class AuditLogDto {
    private Long id;
    private String userId;
    private String username;
    private String action;
    private String entityType;
    private String entityId;
    private Map<String, Object> details;
    private String ipAddress;
    private OffsetDateTime createdAt;

    public static AuditLogDto fromEntity(AuditLog e) {
        AuditLogDto d = new AuditLogDto();
        d.setId(e.getId());
        d.setUserId(e.getUserId());
        d.setUsername(e.getUsername());
        d.setAction(e.getAction());
        d.setEntityType(e.getEntityType());
        d.setEntityId(e.getEntityId());
        d.setDetails(e.getDetails());
        d.setIpAddress(e.getIpAddress());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}
