package com.qmdm.dto.remote;

import com.qmdm.model.RemoteSession;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Сессия удалённого управления для панели (G10).
 *
 * <p><b>Секретов не содержит.</b> Токен сессии наружу не отдаётся вообще: он нужен только
 * устройству в момент подключения. Раскладка соединения и параметры транспорта панели не
 * требуются — она подключается к потоку по одноразовому тикету.
 *
 * <p>{@code injectionAllowed} отдаётся явно, чтобы UI блокировал кнопки управления
 * (а не «рисовал их и получал отказ»): результат зависит от роли, и администратор должен
 * видеть заранее, что ему доступно только наблюдение. Это <b>отражение</b> прав, а не
 * защита — серверная проверка роли обязательна в любом случае
 * ({@code 06-frontend-modern-web.md} §5.2).
 */
@Data
public class RemoteSessionDto {

    private Long id;
    private String deviceId;
    private String requestedBy;
    /** {@code PENDING | ACTIVE | CLOSED | FAILED}. */
    private String status;
    /** {@code STOP | TTL | HEARTBEAT | ERROR | USER} — заполняется при закрытии. */
    private String closeReason;
    private Integer fps;
    /** Максимальная ширина кадра (px). Legacy-поле (сохранено для обратной совместимости). */
    private Integer maxWidth;
    /** Максимальная <b>длинная сторона</b> кадра (px) — исправление техдолга №38. */
    private Integer maxLongSide;
    private Integer ttlSeconds;
    /** Агрегат числа отправленных кадров (сами кадры не сохраняются). */
    private Long framesSent;
    /** Разрешено ли управление (инъекция): только {@code ROLE_ADMIN}. */
    private boolean injectionAllowed;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime closedAt;

    /** Безопасное преобразование: токен и хеш токена наружу не попадают. */
    public static RemoteSessionDto fromEntity(RemoteSession s) {
        RemoteSessionDto dto = new RemoteSessionDto();
        dto.setId(s.getId());
        dto.setDeviceId(s.getDeviceId());
        dto.setRequestedBy(s.getRequestedBy());
        dto.setStatus(s.getStatus());
        dto.setCloseReason(s.getCloseReason());
        dto.setFps(s.getFps());
        dto.setMaxWidth(s.getMaxWidth());
        dto.setMaxLongSide(s.getMaxLongSide());
        dto.setTtlSeconds(s.getTtlSeconds());
        dto.setFramesSent(s.getFramesSent());
        dto.setInjectionAllowed(s.isInjectionAllowed());
        dto.setErrorMessage(s.getErrorMessage());
        dto.setCreatedAt(s.getCreatedAt());
        dto.setStartedAt(s.getStartedAt());
        dto.setClosedAt(s.getClosedAt());
        return dto;
    }
}
